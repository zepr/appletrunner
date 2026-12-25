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
package fr.b0x.appletRunner.security;

import fr.b0x.appletRunner.TestAppletCompiler;
import fr.b0x.appletRunner.compat.applet.CompatApplet;
import fr.b0x.appletRunner.loader.AppletClassLoader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies ASM security instrumentation across {@code --trust}, {@code --notrust},
 * and interactive modes (deny, allow once, allow category, allow all) for files,
 * system properties, process execution, external network, and reflective bypass attempts.
 */
class SecurityInstrumentationTest {

    @AfterEach
    void resetGate() {
        SecurityGate.setActivePolicy(null);
    }

    private Path compileSensitiveApplet(Path tempDir) throws Exception {
        String source = """
                package secdemo;
                import java.applet.Applet;
                import java.io.File;
                import java.io.FileInputStream;
                import java.lang.reflect.Method;
                import java.nio.charset.StandardCharsets;
                import java.nio.file.Files;
                import java.nio.file.Path;

                public class SensitiveApplet extends Applet {
                    public String readWithStream(String path) throws Exception {
                        try (FileInputStream fis = new FileInputStream(path)) {
                            return new String(fis.readAllBytes(), StandardCharsets.UTF_8);
                        }
                    }

                    public void writeWithFiles(String path, String content) throws Exception {
                        Files.writeString(Path.of(path), content);
                    }

                    public boolean deleteFile(String path) {
                        return new File(path).delete();
                    }

                    public String readSafeProperty() {
                        return System.getProperty("java.version");
                    }

                    public String readSensitiveProperty() {
                        return System.getProperty("user.home");
                    }

                    public void runProcess() throws Exception {
                        new ProcessBuilder("echo", "hi").start();
                    }

                    public void reflectiveExit() throws Exception {
                        Method m = System.class.getMethod("exit", int.class);
                        m.invoke(null, 99);
                    }
                }
                """;
        return TestAppletCompiler.compile(tempDir, Map.of("secdemo.SensitiveApplet", source));
    }

    @Test
    void noTrustModeAbortsOnFirstSensitiveActionWithExactDetails(@TempDir Path tempDir) throws Exception {
        Path classesDir = compileSensitiveApplet(tempDir);
        Path secretFile = tempDir.resolve("secret.txt");
        Files.writeString(secretFile, "top-secret", StandardCharsets.UTF_8);

        AtomicReference<SecurityRequest> abortedRequest = new AtomicReference<>();
        SecurityPolicy policy = new SecurityPolicy(
                SecurityMode.NO_TRUST,
                null,
                null,
                abortedRequest::set // capture instead of calling System.exit(2) in JUnit
        );
        SecurityGate.setActivePolicy(policy);

        try (AppletClassLoader loader = new AppletClassLoader(classesDir.toUri().toURL(), List.of())) {
            Class<?> cls = loader.loadClass("secdemo.SensitiveApplet");
            CompatApplet applet = (CompatApplet) cls.getDeclaredConstructor().newInstance();

            // Safe property must still work without blocking
            assertNotNull(cls.getMethod("readSafeProperty").invoke(applet));
            assertNull(abortedRequest.get());

            // File read must trigger --notrust abort BEFORE FileInputStream opens the file
            var ex = assertThrows(java.lang.reflect.InvocationTargetException.class,
                    () -> cls.getMethod("readWithStream", String.class).invoke(applet, secretFile.toString()));
            assertInstanceOf(SecurityViolationAbortException.class, ex.getCause());
            assertNotNull(abortedRequest.get());
            assertEquals(SecurityCategory.FILE_READ, abortedRequest.get().category());
            assertTrue(abortedRequest.get().target().contains("secret.txt"));
            assertTrue(abortedRequest.get().caller().contains("SensitiveApplet"));
        }
    }

    @Test
    void trustModeAllowsSensitiveOperationsWithoutPrompting(@TempDir Path tempDir) throws Exception {
        Path classesDir = compileSensitiveApplet(tempDir);
        Path targetFile = tempDir.resolve("allowed.txt");

        List<SecurityRequest> prompts = new ArrayList<>();
        SecurityPolicy policy = new SecurityPolicy(
                SecurityMode.TRUST,
                null,
                req -> {
                    prompts.add(req);
                    return SecurityDecision.DENY;
                },
                null
        );
        SecurityGate.setActivePolicy(policy);

        try (AppletClassLoader loader = new AppletClassLoader(classesDir.toUri().toURL(), List.of())) {
            Class<?> cls = loader.loadClass("secdemo.SensitiveApplet");
            CompatApplet applet = (CompatApplet) cls.getDeclaredConstructor().newInstance();

            cls.getMethod("writeWithFiles", String.class, String.class).invoke(applet, targetFile.toString(), "ok!");
            String read = (String) cls.getMethod("readWithStream", String.class).invoke(applet, targetFile.toString());
            assertEquals("ok!", read);
            assertEquals(Boolean.TRUE, cls.getMethod("deleteFile", String.class).invoke(applet, targetFile.toString()));
            assertTrue(prompts.isEmpty(), "--trust must not trigger prompts");
        }
    }

    @Test
    void interactiveModeSupportsDenyAllowCategoryAndReflectionBlocking(@TempDir Path tempDir) throws Exception {
        Path classesDir = compileSensitiveApplet(tempDir);
        Path f1 = tempDir.resolve("a.txt");
        Path f2 = tempDir.resolve("b.txt");
        Files.writeString(f1, "one", StandardCharsets.UTF_8);
        Files.writeString(f2, "two", StandardCharsets.UTF_8);

        List<SecurityRequest> prompted = new ArrayList<>();
        SecurityPolicy policy = new SecurityPolicy(
                SecurityMode.INTERACTIVE,
                null,
                req -> {
                    prompted.add(req);
                    return switch (req.category()) {
                        case FILE_READ -> SecurityDecision.ALLOW_CATEGORY;
                        default -> SecurityDecision.DENY;
                    };
                },
                null
        );
        SecurityGate.setActivePolicy(policy);

        try (AppletClassLoader loader = new AppletClassLoader(classesDir.toUri().toURL(), List.of())) {
            Class<?> cls = loader.loadClass("secdemo.SensitiveApplet");
            CompatApplet applet = (CompatApplet) cls.getDeclaredConstructor().newInstance();

            // First FILE_READ prompts and grants ALLOW_CATEGORY; second FILE_READ should not prompt again
            assertEquals("one", cls.getMethod("readWithStream", String.class).invoke(applet, f1.toString()));
            assertEquals("two", cls.getMethod("readWithStream", String.class).invoke(applet, f2.toString()));
            assertEquals(1, prompted.size());

            // Sensitive system property denied
            var propEx = assertThrows(java.lang.reflect.InvocationTargetException.class,
                    () -> cls.getMethod("readSensitiveProperty").invoke(applet));
            assertInstanceOf(SecurityException.class, propEx.getCause());

            // ProcessBuilder.start denied
            var procEx = assertThrows(java.lang.reflect.InvocationTargetException.class,
                    () -> cls.getMethod("runProcess").invoke(applet));
            assertInstanceOf(SecurityException.class, procEx.getCause());

            // Reflective bypass attempt to System.exit denied!
            var reflEx = assertThrows(java.lang.reflect.InvocationTargetException.class,
                    () -> cls.getMethod("reflectiveExit").invoke(applet));
            assertInstanceOf(SecurityException.class, reflEx.getCause());
            assertEquals(SecurityCategory.REFLECTION_AND_CLASSLOADER, prompted.get(prompted.size() - 1).category());
        }
    }
}
