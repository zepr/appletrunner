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

import fr.b0x.appletRunner.TestAppletCompiler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies JAR signature inspection across unsigned, valid signed, EXPIRED signed,
 * and tampered JAR archives using real JDK {@code keytool} + {@code jarsigner}.
 */
class JarSignatureInspectorTest {

    private final JarSignatureInspector inspector = new JarSignatureInspector();

    private Path buildBaseJar(Path tempDir, String name) throws Exception {
        Path classesDir = TestAppletCompiler.compile(
                tempDir.resolve("build-" + name),
                Map.of("sig.SampleApplet", "package sig; public class SampleApplet extends java.applet.Applet {}")
        );
        return TestAppletCompiler.packageJar(classesDir, tempDir.resolve(name + ".jar"));
    }

    @Test
    void detectsUnsignedJar(@TempDir Path tempDir) throws Exception {
        Path jar = buildBaseJar(tempDir, "unsigned");
        JarSignatureInfo info = inspector.inspect(List.of(jar));

        assertEquals(JarSignatureInfo.Status.UNSIGNED, info.status());
        assertFalse(info.isSigned());
        assertNull(info.primaryCertificate());
    }

    @Test
    void detectsValidSignedJarAndExtractsCertificateDetails(@TempDir Path tempDir) throws Exception {
        Path jar = buildBaseJar(tempDir, "valid");
        TestAppletCompiler.generateKeystoreAndSignJar(
                tempDir, jar, "validkey",
                "CN=Acme Applet Signer, OU=Engineering, O=Acme Corp, C=FR",
                null, 365
        );

        JarSignatureInfo info = inspector.inspect(List.of(jar));
        assertEquals(JarSignatureInfo.Status.SIGNED_VALID, info.status());
        assertTrue(info.isSigned());
        assertNotNull(info.primaryCertificate());
        CertificateDetails cert = info.primaryCertificate();
        assertTrue(cert.subjectSummary().contains("Acme Applet Signer"));
        assertTrue(cert.subjectDn().contains("Acme Corp"));
        assertFalse(cert.expired());
        assertTrue(cert.selfSigned());
        assertTrue(cert.publicKeyInfo().contains("RSA"));
        assertTrue(cert.publicKeyInfo().contains("2048"));
        assertEquals(95, cert.sha256Fingerprint().length()); // 32 bytes * 3 - 1
    }

    @Test
    void detectsExpiredSignedJarAndStillProvidesFullCertificateDetails(@TempDir Path tempDir) throws Exception {
        Path jar = buildBaseJar(tempDir, "expired");
        // Certificate started 200 days ago, valid for only 5 days -> definitively expired
        TestAppletCompiler.generateKeystoreAndSignJar(
                tempDir, jar, "expiredkey",
                "CN=Legacy Expired Publisher, O=OldCorp, C=FR",
                "-200d", 5
        );

        JarSignatureInfo info = inspector.inspect(List.of(jar));
        assertEquals(JarSignatureInfo.Status.SIGNED_EXPIRED, info.status());
        assertTrue(info.isSigned());
        assertNotNull(info.primaryCertificate());
        CertificateDetails cert = info.primaryCertificate();
        assertTrue(cert.expired());
        assertTrue(cert.subjectSummary().contains("Legacy Expired Publisher"));
        assertFalse(cert.sha256Fingerprint().isBlank());
        assertFalse(cert.serialNumberHex().isBlank());
    }

    @Test
    void detectsTamperedSignedJarAsInvalidSignature(@TempDir Path tempDir) throws Exception {
        Path signedJar = buildBaseJar(tempDir, "tampered-orig");
        TestAppletCompiler.generateKeystoreAndSignJar(
                tempDir, signedJar, "tamperkey",
                "CN=Tamper Test, O=Test, C=FR",
                null, 365
        );

        // Tamper with the class entry inside the signed JAR
        Path tamperedJar = tempDir.resolve("tampered.jar");
        try (JarFile orig = new JarFile(signedJar.toFile(), false);
             JarOutputStream out = new JarOutputStream(Files.newOutputStream(tamperedJar))) {
            var entries = orig.entries();
            while (entries.hasMoreElements()) {
                JarEntry e = entries.nextElement();
                out.putNextEntry(new JarEntry(e.getName()));
                byte[] data = orig.getInputStream(e).readAllBytes();
                if (e.getName().endsWith("SampleApplet.class")) {
                    // Corrupt bytecode payload while preserving META-INF signature files
                    data = "CORRUPTED_CLASS_BYTES".getBytes(StandardCharsets.UTF_8);
                }
                out.write(data);
                out.closeEntry();
            }
        }

        JarSignatureInfo info = inspector.inspect(List.of(tamperedJar));
        assertEquals(JarSignatureInfo.Status.INVALID_SIGNATURE, info.status());
        assertNotNull(info.errorMessage());
    }
}
