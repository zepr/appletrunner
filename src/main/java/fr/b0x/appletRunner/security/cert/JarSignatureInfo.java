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

import java.util.List;

/**
 * Aggregated signature inspection result across all JAR archives of an applet.
 */
public record JarSignatureInfo(
        Status status,
        CertificateDetails primaryCertificate,
        List<CertificateDetails> certificateChain,
        List<String> analyzedJars,
        String errorMessage
) {

    public enum Status {
        UNSIGNED,
        SIGNED_VALID,
        SIGNED_EXPIRED,
        SIGNED_NOT_YET_VALID,
        INVALID_SIGNATURE
    }

    public JarSignatureInfo {
        certificateChain = certificateChain != null ? List.copyOf(certificateChain) : List.of();
        analyzedJars = analyzedJars != null ? List.copyOf(analyzedJars) : List.of();
    }

    public boolean isSigned() {
        return status != Status.UNSIGNED;
    }

    public static JarSignatureInfo unsigned(List<String> jars) {
        return new JarSignatureInfo(Status.UNSIGNED, null, List.of(), jars, null);
    }

    public static JarSignatureInfo invalid(List<String> jars, String errorMessage) {
        return new JarSignatureInfo(Status.INVALID_SIGNATURE, null, List.of(), jars, errorMessage);
    }
}
