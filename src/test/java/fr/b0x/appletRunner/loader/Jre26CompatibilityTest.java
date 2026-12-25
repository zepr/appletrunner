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
package fr.b0x.appletRunner.loader;

import fr.b0x.appletRunner.TestAppletCompiler;
import fr.b0x.appletRunner.compat.applet.CompatApplet;
import fr.b0x.appletRunner.compat.runtime.DefaultAppletContext;
import fr.b0x.appletRunner.compat.runtime.DefaultAppletStub;
import fr.b0x.appletRunner.compat.swing.CompatJApplet;
import fr.b0x.appletRunner.security.SecurityGate;
import fr.b0x.appletRunner.security.SecurityMode;
import fr.b0x.appletRunner.security.SecurityPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies full JRE 26+ compatibility (JEP 504):
 * <ol>
 *     <li>Statically scans all compiled AppletRunner classes to guarantee zero direct references
 *     to {@code java.applet.*} or {@code javax.swing.JApplet}.</li>
 *     <li>Compiles real legacy {@code java.applet.Applet} and {@code javax.swing.JApplet} applets
 *     and runs them under a simulated JRE 26+ parent ClassLoader that throws {@link ClassNotFoundException}
 *     for any {@code java.applet.*} or {@code javax.swing.JApplet} lookup.</li>
 * </ol>
 */
class Jre26CompatibilityTest {

    @AfterEach
    void resetGate() {
        SecurityGate.setActivePolicy(null);
    }

    /**
     * Parent ClassLoader simulating JRE 26+ where {@code java.applet.*}, {@code javax.swing.JApplet},
     * and {@code java.beans.AppletInitializer} have been removed from the JDK.
     */
    private static final class SimulatedJre26ParentClassLoader extends ClassLoader {
        SimulatedJre26ParentClassLoader(ClassLoader delegate) {
            super(delegate);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("java.applet.")
                    || name.equals("javax.swing.JApplet")
                    || name.startsWith("javax.swing.JApplet$")
                    || name.equals("java.beans.AppletInitializer")) {
                throw new ClassNotFoundException("Simulated JRE 26+ removal: " + name);
            }
            return super.loadClass(name, resolve);
        }
    }

    @Test
    void runnerCompiledClassesHaveZeroReferencesToRemovedAppletApi() throws Exception {
        Path classesRoot = Path.of("target/classes");
        assertTrue(Files.isDirectory(classesRoot), "target/classes must exist");

        List<String> violations = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(classesRoot)) {
            for (Path classFile : walk.filter(p -> p.toString().endsWith(".class")).toList()) {
                byte[] bytes = Files.readAllBytes(classFile);
                ClassReader reader = new ClassReader(bytes);
                String className = reader.getClassName();
                reader.accept(new ClassVisitor(Opcodes.ASM9) {
                    private void checkRef(String ref, String where) {
                        if (ref == null) return;
                        if (ref.contains("java/applet/")
                                || ref.contains("javax/swing/JApplet")
                                || ref.contains("java/beans/AppletInitializer")) {
                            violations.add(className + " (" + where + "): " + ref);
                        }
                    }

                    @Override
                    public void visit(int version, int access, String name, String sig, String superName, String[] interfaces) {
                        checkRef(superName, "super");
                        if (interfaces != null) {
                            for (String i : interfaces) checkRef(i, "interface");
                        }
                    }

                    @Override
                    public FieldVisitor visitField(int access, String name, String desc, String sig, Object value) {
                        checkRef(desc, "field:" + name);
                        return null;
                    }

                    @Override
                    public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                        checkRef(desc, "method:" + name);
                        return new MethodVisitor(Opcodes.ASM9) {
                            @Override
                            public void visitMethodInsn(int op, String owner, String mName, String mDesc, boolean isIface) {
                                checkRef(owner, "call-owner:" + mName);
                                checkRef(mDesc, "call-desc:" + mName);
                            }

                            @Override
                            public void visitTypeInsn(int op, String type) {
                                checkRef(type, "type");
                            }
                        };
                    }
                }, 0);
            }
        }

        assertTrue(violations.isEmpty(), "Found forbidden references to removed JRE 26+ API: " + violations);
    }

    @Test
    void runsRealAwtAppletAndSwingJAppletUnderSimulatedJre26(@TempDir Path tempDir) throws Exception {
        String awtSource = """
                package demo;
                import java.applet.Applet;
                import java.applet.AppletContext;
                import java.applet.AudioClip;
                import java.net.URL;

                public class LegacyAwtApplet extends Applet {
                    public String observedGreeting;
                    public boolean started;
                    public boolean dynamicLookupOk;

                    @Override
                    public void init() {
                        observedGreeting = getParameter("greeting");
                        showStatus("AWT initialized: " + observedGreeting);
                        AppletContext ctx = getAppletContext();
                        AudioClip clip = Applet.newAudioClip(null);
                        clip.stop();
                        try {
                            Class<?> cls = Class.forName("java.applet.Applet", true, getClass().getClassLoader());
                            dynamicLookupOk = cls.isInstance(this);
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    }

                    @Override
                    public void start() {
                        started = isActive();
                    }
                }
                """;

        String swingSource = """
                package demo;
                import javax.swing.JApplet;
                import javax.swing.JLabel;
                import java.awt.BorderLayout;

                public class LegacySwingApplet extends JApplet {
                    public String labelText;

                    @Override
                    public void init() {
                        setLayout(new BorderLayout());
                        String msg = getParameter("title");
                        JLabel lbl = new JLabel(msg);
                        add(lbl, BorderLayout.CENTER);
                        labelText = lbl.getText();
                        showStatus("Swing ready");
                    }
                }
                """;

        Path classesDir = TestAppletCompiler.compile(tempDir, Map.of(
                "demo.LegacyAwtApplet", awtSource,
                "demo.LegacySwingApplet", swingSource
        ));
        URL codeBase = classesDir.toUri().toURL();

        SecurityGate.setActivePolicy(new SecurityPolicy(SecurityMode.TRUST, null, null, null));

        ClassLoader simulatedJre26 = new SimulatedJre26ParentClassLoader(getClass().getClassLoader());
        try (AppletClassLoader loader = new AppletClassLoader(codeBase, List.of(), simulatedJre26)) {
            // 1. AWT Applet
            Class<?> awtCls = loader.loadClass("demo.LegacyAwtApplet");
            assertTrue(CompatApplet.class.isAssignableFrom(awtCls));
            CompatApplet awtInstance = (CompatApplet) awtCls.getDeclaredConstructor().newInstance();

            AtomicReference<String> lastStatus = new AtomicReference<>();
            DefaultAppletContext ctx = new DefaultAppletContext(lastStatus::set, null);
            DefaultAppletStub stub = new DefaultAppletStub(codeBase, codeBase, Map.of("greeting", "Bonjour JRE 26"), ctx, null);
            stub.setActive(true);
            awtInstance.setStub(stub);
            awtInstance.init();
            awtInstance.start();

            assertEquals("Bonjour JRE 26", awtCls.getField("observedGreeting").get(awtInstance));
            assertEquals(Boolean.TRUE, awtCls.getField("started").get(awtInstance));
            assertEquals(Boolean.TRUE, awtCls.getField("dynamicLookupOk").get(awtInstance));
            assertEquals("AWT initialized: Bonjour JRE 26", lastStatus.get());

            // 2. Swing JApplet
            Class<?> swingCls = loader.loadClass("demo.LegacySwingApplet");
            assertTrue(CompatJApplet.class.isAssignableFrom(swingCls));
            CompatJApplet swingInstance = (CompatJApplet) swingCls.getDeclaredConstructor().newInstance();
            DefaultAppletStub swingStub = new DefaultAppletStub(codeBase, codeBase, Map.of("title", "Swing OK"), ctx, null);
            swingInstance.setStub(swingStub);
            swingInstance.init();

            assertEquals("Swing OK", swingCls.getField("labelText").get(swingInstance));
            assertEquals("Swing ready", lastStatus.get());
            assertEquals(1, swingInstance.getContentPane().getComponentCount());
        }
    }
}
