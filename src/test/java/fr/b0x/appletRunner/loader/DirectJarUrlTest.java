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
import fr.b0x.appletRunner.html.PageLoader;
import fr.b0x.appletRunner.security.SecurityGate;
import fr.b0x.appletRunner.security.SecurityMode;
import fr.b0x.appletRunner.security.SecurityPolicy;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests direct JAR URL / file support including ASM-based applet class discovery
 * (direct and indirect inheritance) and extension-less HTTP JAR responses.
 */
class DirectJarUrlTest {

    private HttpServer server;

    @AfterEach
    void cleanup() {
        SecurityGate.setActivePolicy(null);
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void recognizesDirectJarLocations() {
        assertTrue(JarAppletDiscoverer.isDirectJarLocation("https://example.org/applets/demo.jar"));
        assertTrue(JarAppletDiscoverer.isDirectJarLocation("http://localhost:8080/app.JAR?v=2#section"));
        assertTrue(JarAppletDiscoverer.isDirectJarLocation("/tmp/local-applet.jar"));
        assertTrue(JarAppletDiscoverer.isDirectJarLocation("file:///tmp/local-applet.jar"));
        assertFalse(JarAppletDiscoverer.isDirectJarLocation("https://example.org/index.html"));
        assertFalse(JarAppletDiscoverer.isDirectJarLocation("https://example.org/jar-page.htm"));
    }

    @Test
    void discoversDirectAndIndirectConcreteAppletClassesInJar(@TempDir Path tempDir) throws Exception {
        String helperSrc = """
                package pkg;
                public class Helper {
                    public static String greet() { return "hi"; }
                }
                """;
        String baseSrc = """
                package pkg;
                import javax.swing.JApplet;
                public abstract class AbstractBaseApplet extends JApplet {
                }
                """;
        String childSrc = """
                package pkg;
                public class ChildSwingApplet extends AbstractBaseApplet {
                    public String status = "ok";
                }
                """;
        String plainSrc = """
                package pkg;
                import java.applet.Applet;
                public class PlainAwtApplet extends Applet {
                }
                """;

        Path classesDir = TestAppletCompiler.compile(tempDir, Map.of(
                "pkg.Helper", helperSrc,
                "pkg.AbstractBaseApplet", baseSrc,
                "pkg.ChildSwingApplet", childSrc,
                "pkg.PlainAwtApplet", plainSrc
        ));
        Path jar = TestAppletCompiler.packageJar(classesDir, tempDir.resolve("multi.jar"));

        List<String> discovered = JarAppletDiscoverer.discoverAppletClasses(jar);
        assertEquals(List.of("pkg.ChildSwingApplet", "pkg.PlainAwtApplet"), discovered);
    }

    @Test
    void loadsAndExecutesDirectHttpJarUrlAndExtensionlessJarEndpoint(@TempDir Path tempDir) throws Exception {
        String appletSrc = """
                package direct;
                import java.applet.Applet;
                public class DirectRemoteApplet extends Applet {
                    public boolean initialized;
                    @Override
                    public void init() {
                        initialized = true;
                    }
                }
                """;
        Path classesDir = TestAppletCompiler.compile(tempDir, Map.of("direct.DirectRemoteApplet", appletSrc));
        Path jar = TestAppletCompiler.packageJar(classesDir, tempDir.resolve("remote-direct.jar"));
        byte[] jarBytes = Files.readAllBytes(jar);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/applets/remote-direct.jar", ex -> {
            ex.getResponseHeaders().add("Content-Type", "application/java-archive");
            ex.sendResponseHeaders(200, jarBytes.length);
            ex.getResponseBody().write(jarBytes);
            ex.close();
        });
        server.createContext("/download", ex -> {
            ex.getResponseHeaders().add("Content-Type", "application/java-archive");
            ex.sendResponseHeaders(200, jarBytes.length);
            ex.getResponseBody().write(jarBytes);
            ex.close();
        });
        server.start();
        int port = server.getAddress().getPort();

        SecurityGate.setActivePolicy(new SecurityPolicy(SecurityMode.TRUST, "127.0.0.1", null, null));

        // 1. Direct .jar URL
        URL jarUrl = URI.create("http://127.0.0.1:" + port + "/applets/remote-direct.jar").toURL();
        assertTrue(JarAppletDiscoverer.isDirectJarLocation(jarUrl.toExternalForm()));

        try (JarArchiveManager archiveManager = new JarArchiveManager()) {
            List<Path> localJars = archiveManager.resolveJars(List.of(jarUrl));
            List<String> discovered = JarAppletDiscoverer.discoverAppletClasses(localJars.get(0));
            assertEquals(List.of("direct.DirectRemoteApplet"), discovered);

            try (AppletClassLoader loader = new AppletClassLoader(
                    URI.create("http://127.0.0.1:" + port + "/applets/").toURL(), localJars)) {
                Class<?> cls = loader.loadClass(discovered.get(0));
                CompatApplet applet = (CompatApplet) cls.getDeclaredConstructor().newInstance();
                applet.init();
                assertEquals(Boolean.TRUE, cls.getField("initialized").get(applet));
            }
        }

        // 2. Extension-less URL returning application/java-archive
        PageLoader.LoadedPage loaded = new PageLoader().load("http://127.0.0.1:" + port + "/download?id=42");
        assertTrue(loaded.jarContent());
        assertNotNull(loaded.rawBytes());
        try (JarArchiveManager archiveManager = new JarArchiveManager()) {
            Path cached = archiveManager.storeBytesAsJar(loaded.rawBytes(), loaded.documentBase());
            assertEquals(List.of("direct.DirectRemoteApplet"), JarAppletDiscoverer.discoverAppletClasses(cached));
        }
    }
}
