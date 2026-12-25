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
import fr.b0x.appletRunner.html.AppletDescriptor;
import fr.b0x.appletRunner.html.HtmlAppletParser;
import fr.b0x.appletRunner.html.PageLoader;
import fr.b0x.appletRunner.security.SecurityGate;
import fr.b0x.appletRunner.security.SecurityMode;
import fr.b0x.appletRunner.security.SecurityPolicy;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests verifying both JAR-based and exploded {@code .class} applets
 * loaded over local filesystem AND over HTTP via our custom network ClassLoader.
 */
class NetworkAndLocalClassLoaderTest {

    private HttpServer server;

    @AfterEach
    void cleanup() {
        SecurityGate.setActivePolicy(null);
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void loadsExplodedClassAndResourceOverHttp(@TempDir Path tempDir) throws Exception {
        String source = """
                package netdemo;
                import java.applet.Applet;
                import java.io.InputStream;
                import java.nio.charset.StandardCharsets;

                public class ExplodedHttpApplet extends Applet {
                    public String loadedResource;

                    @Override
                    public void init() {
                        try (InputStream is = getClass().getClassLoader().getResourceAsStream("data/message.txt")) {
                            loadedResource = is != null ? new String(is.readAllBytes(), StandardCharsets.UTF_8).trim() : null;
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    }
                }
                """;

        Path classesDir = TestAppletCompiler.compile(tempDir, Map.of("netdemo.ExplodedHttpApplet", source));
        Path dataFile = classesDir.resolve("data/message.txt");
        Files.createDirectories(dataFile.getParent());
        Files.writeString(dataFile, "Exploded HTTP Resource OK", StandardCharsets.UTF_8);

        String html = """
                <html><body>
                <applet code="netdemo.ExplodedHttpApplet.class" width="400" height="300"></applet>
                </body></html>
                """;
        Files.writeString(classesDir.resolve("index.html"), html, StandardCharsets.UTF_8);

        int port = startStaticServer(classesDir);
        SecurityGate.setActivePolicy(new SecurityPolicy(SecurityMode.TRUST, "127.0.0.1", null, null));

        PageLoader.LoadedPage page = new PageLoader().load("http://127.0.0.1:" + port + "/index.html");
        List<AppletDescriptor> applets = new HtmlAppletParser().parse(page.htmlContent(), page.documentBase());
        assertEquals(1, applets.size());
        AppletDescriptor desc = applets.get(0);
        assertTrue(desc.archives().isEmpty());

        try (AppletClassLoader loader = new AppletClassLoader(desc.codeBase(), List.of())) {
            Class<?> cls = loader.loadClass(desc.code());
            CompatApplet applet = (CompatApplet) cls.getDeclaredConstructor().newInstance();
            applet.init();
            assertEquals("Exploded HTTP Resource OK", cls.getField("loadedResource").get(applet));
        }
    }

    @Test
    void loadsJarAppletOverHttp(@TempDir Path tempDir) throws Exception {
        String source = """
                package jardemo;
                import java.applet.Applet;
                import java.io.InputStream;
                import java.nio.charset.StandardCharsets;

                public class JarHttpApplet extends Applet {
                    public String banner;

                    @Override
                    public void init() {
                        try (InputStream is = getClass().getResourceAsStream("/banner.txt")) {
                            banner = is != null ? new String(is.readAllBytes(), StandardCharsets.UTF_8).trim() : null;
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    }
                }
                """;

        Path classesDir = TestAppletCompiler.compile(tempDir, Map.of("jardemo.JarHttpApplet", source));
        Files.writeString(classesDir.resolve("banner.txt"), "JAR Over HTTP Works", StandardCharsets.UTF_8);

        Path webRoot = tempDir.resolve("web");
        Files.createDirectories(webRoot);
        TestAppletCompiler.packageJar(classesDir, webRoot.resolve("demo.jar"));
        Files.writeString(webRoot.resolve("page.html"),
                "<applet code='jardemo.JarHttpApplet' archive='demo.jar' width='640' height='480'></applet>",
                StandardCharsets.UTF_8);

        int port = startStaticServer(webRoot);
        SecurityGate.setActivePolicy(new SecurityPolicy(SecurityMode.TRUST, "127.0.0.1", null, null));

        PageLoader.LoadedPage page = new PageLoader().load("http://127.0.0.1:" + port + "/page.html");
        AppletDescriptor desc = new HtmlAppletParser().parse(page.htmlContent(), page.documentBase()).get(0);

        try (JarArchiveManager jarManager = new JarArchiveManager()) {
            List<Path> localJars = jarManager.resolveJars(desc.archives());
            assertEquals(1, localJars.size());
            try (AppletClassLoader loader = new AppletClassLoader(desc.codeBase(), localJars)) {
                Class<?> cls = loader.loadClass(desc.code());
                CompatApplet applet = (CompatApplet) cls.getDeclaredConstructor().newInstance();
                applet.init();
                assertEquals("JAR Over HTTP Works", cls.getField("banner").get(applet));
                try (InputStream is = loader.getResourceAsStream("banner.txt")) {
                    assertNotNull(is);
                }
            }
        }
    }

    private int startStaticServer(Path root) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String rel = exchange.getRequestURI().getPath();
            if (rel.startsWith("/")) {
                rel = rel.substring(1);
            }
            Path file = root.resolve(rel).normalize();
            if (!file.startsWith(root) || !Files.isRegularFile(file)) {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }
            byte[] bytes = Files.readAllBytes(file);
            if ("HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(200, -1);
            } else {
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.start();
        return server.getAddress().getPort();
    }
}
