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
package fr.b0x.appletRunner;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;

/**
 * Helper compiling real legacy {@code java.applet.Applet} / {@code javax.swing.JApplet}
 * test fixtures on the fly into exploded {@code .class} directories or (signed/unsigned) JARs.
 */
public final class TestAppletCompiler {

    private TestAppletCompiler() {
    }

    public static Path compile(Path workDir, Map<String, String> classNameToSource) throws IOException {
        Path srcDir = workDir.resolve("src");
        Path outDir = workDir.resolve("classes");
        Files.createDirectories(srcDir);
        Files.createDirectories(outDir);

        List<Path> sourceFiles = new ArrayList<>();
        for (Map.Entry<String, String> e : classNameToSource.entrySet()) {
            Path javaFile = srcDir.resolve(e.getKey().replace('.', '/') + ".java");
            Files.createDirectories(javaFile.getParent());
            Files.writeString(javaFile, e.getValue(), StandardCharsets.UTF_8);
            sourceFiles.add(javaFile);
        }

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("System JavaCompiler not available");
        }
        try (StandardJavaFileManager fm = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            var units = fm.getJavaFileObjectsFromPaths(sourceFiles);
            List<String> options = List.of("-d", outDir.toString(), "-Xlint:-removal");
            Boolean ok = compiler.getTask(null, fm, null, options, null, units).call();
            if (!Boolean.TRUE.equals(ok)) {
                throw new IllegalStateException("Compilation failed for test applet sources");
            }
        }
        return outDir;
    }

    public static Path packageJar(Path classesDir, Path jarFile) throws IOException {
        Files.createDirectories(jarFile.getParent());
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(jarFile), manifest);
             Stream<Path> walk = Files.walk(classesDir)) {
            for (Path p : walk.filter(Files::isRegularFile).toList()) {
                String entryName = classesDir.relativize(p).toString().replace('\\', '/');
                jos.putNextEntry(new JarEntry(entryName));
                jos.write(Files.readAllBytes(p));
                jos.closeEntry();
            }
        }
        return jarFile;
    }

    public static void generateKeystoreAndSignJar(
            Path workDir,
            Path jarFile,
            String alias,
            String dname,
            String startDate,
            int validityDays) throws Exception {
        Path keystore = workDir.resolve(alias + ".p12");
        String password = "changeit";

        String javaHome = System.getProperty("java.home");
        String keytool = Path.of(javaHome, "bin", "keytool").toString();
        String jarsigner = Path.of(javaHome, "bin", "jarsigner").toString();

        List<String> ktCmd = new ArrayList<>(List.of(
                keytool, "-genkeypair",
                "-alias", alias,
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-sigalg", "SHA256withRSA",
                "-dname", dname,
                "-validity", String.valueOf(validityDays),
                "-keystore", keystore.toString(),
                "-storetype", "PKCS12",
                "-storepass", password,
                "-keypass", password
        ));
        if (startDate != null && !startDate.isBlank()) {
            ktCmd.add("-startdate");
            ktCmd.add(startDate);
        }
        runTool(ktCmd);

        List<String> jsCmd = List.of(
                jarsigner,
                "-keystore", keystore.toString(),
                "-storepass", password,
                "-keypass", password,
                jarFile.toString(),
                alias
        );
        runTool(jsCmd);
    }

    private static void runTool(List<String> cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int code = p.waitFor();
        if (code != 0) {
            throw new IllegalStateException("Tool failed (" + code + "): " + cmd + "\n" + output);
        }
    }
}
