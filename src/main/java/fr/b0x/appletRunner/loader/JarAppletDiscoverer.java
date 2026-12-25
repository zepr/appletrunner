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

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

/**
 * Discovers concrete applet classes (extending {@code java.applet.Applet} or {@code javax.swing.JApplet},
 * directly or indirectly) inside a JAR archive using ASM without loading or executing any class.
 */
public final class JarAppletDiscoverer {

    private static final Logger LOG = LoggerFactory.getLogger(JarAppletDiscoverer.class);

    private static final Set<String> APPLET_ROOT_SUPERCLASSES = Set.of(
            "java/applet/Applet",
            "javax/swing/JApplet",
            "fr/b0x/appletRunner/compat/applet/CompatApplet",
            "fr/b0x/appletRunner/compat/swing/CompatJApplet"
    );

    private JarAppletDiscoverer() {
    }

    /**
     * Returns {@code true} if the given local path or URL clearly targets a {@code .jar} file
     * (ignoring query string or fragment).
     */
    public static boolean isDirectJarLocation(String location) {
        if (location == null || location.isBlank()) {
            return false;
        }
        String s = location.trim();
        int q = s.indexOf('?');
        if (q >= 0) {
            s = s.substring(0, q);
        }
        int h = s.indexOf('#');
        if (h >= 0) {
            s = s.substring(0, h);
        }
        return s.toLowerCase(Locale.ROOT).endsWith(".jar");
    }

    /**
     * Returns {@code true} if the given raw bytes begin with the ZIP/JAR magic header ({@code PK\x03\x04}).
     */
    public static boolean hasZipMagic(byte[] bytes) {
        return bytes != null
                && bytes.length >= 4
                && bytes[0] == 0x50
                && bytes[1] == 0x4B
                && bytes[2] == 0x03
                && bytes[3] == 0x04;
    }

    /**
     * Scans all {@code .class} entries in the given JAR and returns binary names of concrete
     * classes whose superclass hierarchy reaches {@code Applet} or {@code JApplet}.
     */
    public static List<String> discoverAppletClasses(Path jarPath) throws IOException {
        Map<String, String> superMap = new HashMap<>();
        Set<String> concreteCandidates = new LinkedHashSet<>();
        Set<String> manifestHints = new LinkedHashSet<>();

        try (JarFile jarFile = new JarFile(jarPath.toFile(), false)) {
            Manifest manifest = jarFile.getManifest();
            if (manifest != null) {
                Attributes main = manifest.getMainAttributes();
                addManifestHint(manifestHints, main.getValue("Applet-Class"));
                addManifestHint(manifestHints, main.getValue(Attributes.Name.MAIN_CLASS));
            }

            Enumeration<JarEntry> entries = jarFile.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || !name.endsWith(".class")
                        || name.endsWith("module-info.class")
                        || name.endsWith("package-info.class")
                        || name.startsWith("META-INF/")) {
                    continue;
                }
                try (InputStream is = jarFile.getInputStream(entry)) {
                    byte[] bytecode = is.readAllBytes();
                    inspectClassHeader(bytecode, superMap, concreteCandidates);
                } catch (Exception e) {
                    LOG.debug("Skipping unreadable class entry {} in {}: {}", name, jarPath.getFileName(), e.getMessage());
                }
            }
        }

        List<String> discovered = new ArrayList<>();
        for (String internalName : concreteCandidates) {
            if (extendsApplet(internalName, superMap)) {
                discovered.add(internalName.replace('/', '.'));
            }
        }

        // Deterministic ordering: manifest hints first, then alphabetical
        discovered.sort(Comparator
                .<String, Integer>comparing(cls -> manifestHints.contains(cls) ? 0 : 1)
                .thenComparing(Comparator.naturalOrder()));

        LOG.info("Discovered {} applet class(es) in {}: {}", discovered.size(), jarPath.getFileName(), discovered);
        return discovered;
    }

    private static void addManifestHint(Set<String> hints, String raw) {
        if (raw != null && !raw.isBlank()) {
            hints.add(raw.trim().replace('/', '.'));
        }
    }

    private static void inspectClassHeader(
            byte[] bytecode,
            Map<String, String> superMap,
            Set<String> concreteCandidates) {
        ClassReader reader = new ClassReader(bytecode);
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                if (superName != null) {
                    superMap.put(name, superName);
                }
                boolean isAbstract = (access & Opcodes.ACC_ABSTRACT) != 0;
                boolean isInterface = (access & Opcodes.ACC_INTERFACE) != 0;
                boolean isSynthetic = (access & Opcodes.ACC_SYNTHETIC) != 0;
                boolean isEnum = (access & Opcodes.ACC_ENUM) != 0;
                boolean isAnnotation = (access & Opcodes.ACC_ANNOTATION) != 0;
                boolean isAnonymous = isAnonymousClassName(name);
                if (!isAbstract && !isInterface && !isSynthetic && !isEnum && !isAnnotation && !isAnonymous) {
                    concreteCandidates.add(name);
                }
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }

    private static boolean isAnonymousClassName(String internalName) {
        int dollar = internalName.lastIndexOf('$');
        if (dollar < 0 || dollar == internalName.length() - 1) {
            return false;
        }
        return Character.isDigit(internalName.charAt(dollar + 1));
    }

    private static boolean extendsApplet(String internalName, Map<String, String> superMap) {
        Set<String> visited = new HashSet<>();
        String current = superMap.get(internalName);
        while (current != null && visited.add(current)) {
            if (APPLET_ROOT_SUPERCLASSES.contains(current)) {
                return true;
            }
            if ("java/lang/Object".equals(current)) {
                return false;
            }
            current = superMap.get(current);
        }
        return false;
    }
}
