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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.security.CodeSigner;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Cryptographically verifies JAR archives and extracts X.509 certificate chains,
 * explicitly supporting expired certificates so the user can review details and decide trust.
 */
public final class JarSignatureInspector {

    private static final Logger LOG = LoggerFactory.getLogger(JarSignatureInspector.class);

    public JarSignatureInfo inspect(List<Path> jarPaths) {
        if (jarPaths == null || jarPaths.isEmpty()) {
            return JarSignatureInfo.unsigned(List.of());
        }

        List<String> jarNames = jarPaths.stream().map(p -> p.getFileName().toString()).toList();
        Set<X509Certificate> trustedIssuers = loadJvmTrustedIssuers();
        List<X509Certificate> discoveredChain = new ArrayList<>();
        boolean anySigned = false;

        for (Path jarPath : jarPaths) {
            try (JarFile jarFile = new JarFile(jarPath.toFile(), true)) {
                byte[] buffer = new byte[8192];
                Enumeration<JarEntry> entries = jarFile.entries();
                List<JarEntry> verifiedEntries = new ArrayList<>();

                while (entries.hasMoreElements()) {
                    JarEntry entry = entries.nextElement();
                    if (entry.isDirectory()) {
                        continue;
                    }
                    // Fully draining each entry triggers JarFile's cryptographic digest & signature verification.
                    try (InputStream is = jarFile.getInputStream(entry)) {
                        while (is.read(buffer) != -1) {
                            // consume
                        }
                    }
                    if (!isMetaInfEntry(entry.getName())) {
                        verifiedEntries.add(entry);
                    }
                }

                for (JarEntry entry : verifiedEntries) {
                    CodeSigner[] signers = entry.getCodeSigners();
                    if (signers != null && signers.length > 0) {
                        anySigned = true;
                        if (discoveredChain.isEmpty()) {
                            for (Certificate cert : signers[0].getSignerCertPath().getCertificates()) {
                                if (cert instanceof X509Certificate x509) {
                                    discoveredChain.add(x509);
                                }
                            }
                        }
                    } else {
                        Certificate[] certs = entry.getCertificates();
                        if (certs != null && certs.length > 0) {
                            anySigned = true;
                            if (discoveredChain.isEmpty()) {
                                for (Certificate cert : certs) {
                                    if (cert instanceof X509Certificate x509) {
                                        discoveredChain.add(x509);
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (SecurityException e) {
                LOG.warn("JAR signature integrity check FAILED for {}: {}", jarPath.getFileName(), e.getMessage());
                return JarSignatureInfo.invalid(jarNames, e.getMessage());
            } catch (IOException e) {
                LOG.warn("Unable to read JAR {} for signature inspection: {}", jarPath.getFileName(), e.getMessage());
                return JarSignatureInfo.invalid(jarNames, e.getMessage());
            }
        }

        if (!anySigned || discoveredChain.isEmpty()) {
            LOG.info("Applet JARs are unsigned: {}", jarNames);
            return JarSignatureInfo.unsigned(jarNames);
        }

        boolean chainTrustedByCa = isChainTrustedByJvmCa(discoveredChain, trustedIssuers);
        List<CertificateDetails> detailsChain = discoveredChain.stream()
                .map(cert -> CertificateDetails.from(cert, chainTrustedByCa))
                .toList();

        CertificateDetails primary = detailsChain.get(0);
        JarSignatureInfo.Status status;
        if (primary.expired()) {
            status = JarSignatureInfo.Status.SIGNED_EXPIRED;
            LOG.warn("Applet is signed with an EXPIRED certificate: subject='{}', expiredAt={}",
                    primary.subjectSummary(), primary.notAfter());
        } else if (primary.notYetValid()) {
            status = JarSignatureInfo.Status.SIGNED_NOT_YET_VALID;
            LOG.warn("Applet is signed with a NOT-YET-VALID certificate: subject='{}', notBefore={}",
                    primary.subjectSummary(), primary.notBefore());
        } else {
            status = JarSignatureInfo.Status.SIGNED_VALID;
            LOG.info("Applet is signed with a valid certificate: subject='{}', issuer='{}'",
                    primary.subjectSummary(), primary.issuerSummary());
        }

        return new JarSignatureInfo(status, primary, detailsChain, jarNames, null);
    }

    private static boolean isMetaInfEntry(String name) {
        return name.toUpperCase(Locale.ROOT).startsWith("META-INF/");
    }

    private static Set<X509Certificate> loadJvmTrustedIssuers() {
        Set<X509Certificate> issuers = new LinkedHashSet<>();
        try {
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init((KeyStore) null);
            for (TrustManager tm : tmf.getTrustManagers()) {
                if (tm instanceof X509TrustManager x509Tm) {
                    for (X509Certificate issuer : x509Tm.getAcceptedIssuers()) {
                        issuers.add(issuer);
                    }
                }
            }
        } catch (Exception e) {
            LOG.debug("Could not load JVM default trust anchors: {}", e.getMessage());
        }
        return issuers;
    }

    private static boolean isChainTrustedByJvmCa(List<X509Certificate> chain, Set<X509Certificate> trustedIssuers) {
        if (chain.isEmpty() || trustedIssuers.isEmpty()) {
            return false;
        }
        for (X509Certificate cert : chain) {
            for (X509Certificate anchor : trustedIssuers) {
                if (cert.equals(anchor)) {
                    return true;
                }
                if (cert.getIssuerX500Principal().equals(anchor.getSubjectX500Principal())) {
                    try {
                        cert.verify(anchor.getPublicKey());
                        return true;
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        return false;
    }
}
