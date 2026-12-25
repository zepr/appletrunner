/*
 * Copyright 2026 Glenn Sanson
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package fr.b0x.appletRunner.security.cert;

import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.cert.X509Certificate;
import java.security.interfaces.DSAPublicKey;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Detailed, human-readable view of an X.509 code-signing certificate.
 */
public record CertificateDetails(
        String subjectDn,
        String subjectSummary,
        String issuerDn,
        String issuerSummary,
        String serialNumberHex,
        Instant notBefore,
        Instant notAfter,
        boolean expired,
        boolean notYetValid,
        boolean selfSigned,
        boolean trustedByJvmCa,
        String signatureAlgorithm,
        String publicKeyInfo,
        String sha256Fingerprint,
        String sha1Fingerprint
) {

    public static CertificateDetails from(X509Certificate cert, boolean trustedByJvmCa) {
        Instant now = Instant.now();
        Instant notBefore = cert.getNotBefore().toInstant();
        Instant notAfter = cert.getNotAfter().toInstant();
        boolean expired = now.isAfter(notAfter);
        boolean notYetValid = now.isBefore(notBefore);

        String subjectDn = cert.getSubjectX500Principal().getName();
        String issuerDn = cert.getIssuerX500Principal().getName();
        boolean selfSigned = cert.getSubjectX500Principal().equals(cert.getIssuerX500Principal());

        String subjectSummary = summarizeDn(subjectDn);
        String issuerSummary = summarizeDn(issuerDn);
        String serialHex = formatSerial(cert.getSerialNumber());
        String pubKeyInfo = formatPublicKey(cert.getPublicKey());
        String sha256 = fingerprint(cert, "SHA-256");
        String sha1 = fingerprint(cert, "SHA-1");

        return new CertificateDetails(
                subjectDn,
                subjectSummary,
                issuerDn,
                issuerSummary,
                serialHex,
                notBefore,
                notAfter,
                expired,
                notYetValid,
                selfSigned,
                trustedByJvmCa,
                cert.getSigAlgName(),
                pubKeyInfo,
                sha256,
                sha1
        );
    }

    private static String summarizeDn(String dn) {
        try {
            LdapName ldap = new LdapName(dn);
            Map<String, String> attrs = new LinkedHashMap<>();
            for (Rdn rdn : ldap.getRdns()) {
                attrs.put(rdn.getType().toUpperCase(Locale.ROOT), String.valueOf(rdn.getValue()));
            }
            StringBuilder sb = new StringBuilder();
            appendIfPresent(sb, attrs.get("CN"));
            appendIfPresent(sb, attrs.get("O"));
            appendIfPresent(sb, attrs.get("OU"));
            appendIfPresent(sb, attrs.get("C"));
            if (!sb.isEmpty()) {
                return sb.toString();
            }
        } catch (Exception ignored) {
        }
        return dn;
    }

    private static void appendIfPresent(StringBuilder sb, String value) {
        if (value != null && !value.isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(" — ");
            }
            sb.append(value.trim());
        }
    }

    private static String formatSerial(BigInteger serial) {
        byte[] bytes = serial.toByteArray();
        return toColonHex(bytes);
    }

    private static String formatPublicKey(PublicKey key) {
        if (key == null) {
            return "Unknown";
        }
        String alg = key.getAlgorithm();
        if (key instanceof RSAPublicKey rsa) {
            return alg + " (" + rsa.getModulus().bitLength() + " bits)";
        }
        if (key instanceof ECPublicKey ec) {
            return alg + " (" + ec.getParams().getOrder().bitLength() + " bits)";
        }
        if (key instanceof DSAPublicKey dsa) {
            return alg + " (" + dsa.getParams().getP().bitLength() + " bits)";
        }
        return alg;
    }

    private static String fingerprint(X509Certificate cert, String algorithm) {
        try {
            MessageDigest md = MessageDigest.getInstance(algorithm);
            byte[] digest = md.digest(cert.getEncoded());
            return toColonHex(digest);
        } catch (Exception e) {
            return "N/A";
        }
    }

    private static String toColonHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 3);
        for (int i = 0; i < bytes.length; i++) {
            if (i > 0) {
                sb.append(':');
            }
            sb.append(String.format("%02X", bytes[i]));
        }
        return sb.toString();
    }
}
