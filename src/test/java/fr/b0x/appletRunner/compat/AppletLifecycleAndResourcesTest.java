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
package fr.b0x.appletRunner.compat;

import com.sun.net.httpserver.HttpServer;
import fr.b0x.appletRunner.TestAppletCompiler;
import fr.b0x.appletRunner.compat.applet.CompatApplet;
import fr.b0x.appletRunner.compat.runtime.DefaultAppletContext;
import fr.b0x.appletRunner.compat.runtime.DefaultAppletStub;
import fr.b0x.appletRunner.loader.AppletClassLoader;
import fr.b0x.appletRunner.security.SecurityGate;
import fr.b0x.appletRunner.security.SecurityMode;
import fr.b0x.appletRunner.security.SecurityPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.event.PaintEvent;
import java.awt.image.BufferedImage;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies classic AWT applet lifecycle & resource safeguards:
 * - {@code createImage(w, h)} fallback never returns {@code null} (even before peer realization or headless);
 * - {@code PaintEvent} suppression prior to {@code init()} completion;
 * - {@code InputStream.available()} returning exact total length for HTTP/JAR resources;
 * - {@code DefaultAppletContext.getImage(codeBase, name)} JAR fallback.
 */
class AppletLifecycleAndResourcesTest {

    private HttpServer server;

    @AfterEach
    void cleanup() {
        SecurityGate.setActivePolicy(null);
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void doubleBufferedAppletNeverGetsNullCreateImageOrPrematurePaint(@TempDir Path tempDir) throws Exception {
        String source = """
                package buf;
                import java.applet.Applet;
                import java.awt.Color;
                import java.awt.Graphics;
                import java.awt.Image;

                public class DoubleBufferedApplet extends Applet {
                    public Image idb;
                    public Graphics gdb;
                    public int paintCount;

                    @Override
                    public void init() {
                        idb = createImage(getSize().width, getSize().height);
                        gdb = idb.getGraphics();
                        gdb.setColor(Color.BLACK);
                        gdb.fillRect(0, 0, getSize().width, getSize().height);
                    }

                    @Override
                    public void paint(Graphics g) {
                        // Intentionally unguarded like legacy applets (e.g. ShadGame)
                        gdb.drawImage(idb, 0, 0, this);
                        if (g != null) {
                            g.drawImage(idb, 0, 0, this);
                        }
                        paintCount++;
                    }
                }
                """;

        Path classesDir = TestAppletCompiler.compile(tempDir, Map.of("buf.DoubleBufferedApplet", source));
        SecurityGate.setActivePolicy(new SecurityPolicy(SecurityMode.TRUST, null, null, null));

        try (AppletClassLoader loader = new AppletClassLoader(classesDir.toUri().toURL(), List.of())) {
            Class<?> cls = loader.loadClass("buf.DoubleBufferedApplet");
            CompatApplet applet = (CompatApplet) cls.getDeclaredConstructor().newInstance();

            // Simulate host frame setup before init()
            applet.setReadyForPaint(false);
            applet.setPreferredSize(new Dimension(640, 480));
            applet.setSize(640, 480);

            // Premature PaintEvent AND synchronous direct paint(g) (like X11 XPanelPeer.setBackground
            // calling target.paint(g) synchronously inside init()) must be skipped cleanly while !readyForPaint!
            applet.dispatchEvent(new PaintEvent(applet, PaintEvent.PAINT, new Rectangle(0, 0, 640, 480)));
            BufferedImage prematureCanvas = new BufferedImage(640, 480, BufferedImage.TYPE_INT_ARGB);
            Graphics prematureG = prematureCanvas.createGraphics();
            try {
                applet.paint(prematureG);
                applet.update(prematureG);
            } finally {
                prematureG.dispose();
            }
            assertEquals(0, cls.getField("paintCount").get(applet));

            // createImage(0, 0) must also fall back safely rather than returning null
            Image zeroFallback = applet.createImage(0, 0);
            assertNotNull(zeroFallback);
            assertNotNull(zeroFallback.getGraphics());

            // Run init(), enable paint, and verify paint(Graphics) works without NPE
            applet.init();
            assertNotNull(cls.getField("idb").get(applet));
            assertNotNull(cls.getField("gdb").get(applet));

            applet.setReadyForPaint(true);
            BufferedImage canvas = new BufferedImage(640, 480, BufferedImage.TYPE_INT_ARGB);
            Graphics g = canvas.createGraphics();
            try {
                applet.paint(g);
            } finally {
                g.dispose();
            }
            assertEquals(1, cls.getField("paintCount").get(applet));
        }
    }

    @Test
    void getResourceAsStreamAvailableReturnsExactLengthOverHttp(@TempDir Path tempDir) throws Exception {
        String source = """
                package avail;
                import java.applet.Applet;
                import java.io.InputStream;
                import java.nio.charset.StandardCharsets;

                public class LegacyAvailableApplet extends Applet {
                    public String loadedText;

                    @Override
                    public void init() {
                        try {
                            InputStream is = getClass().getResourceAsStream("levels.xml");
                            byte[] buf = new byte[is.available()];
                            for (int i = 0; i < buf.length; i++) {
                                buf[i] = (byte) is.read();
                            }
                            loadedText = new String(buf, StandardCharsets.UTF_8);
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    }
                }
                """;

        Path classesDir = TestAppletCompiler.compile(tempDir, Map.of("avail.LegacyAvailableApplet", source));
        String expectedXml = "<levels><level id=\"1\">" + "X".repeat(2048) + "</level></levels>";
        Path xmlPath = classesDir.resolve("avail/levels.xml");
        Files.writeString(xmlPath, expectedXml, StandardCharsets.UTF_8);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            String rel = ex.getRequestURI().getPath().substring(1);
            Path f = classesDir.resolve(rel).normalize();
            if (!f.startsWith(classesDir) || !Files.isRegularFile(f)) {
                ex.sendResponseHeaders(404, -1);
                ex.close();
                return;
            }
            byte[] data = Files.readAllBytes(f);
            ex.sendResponseHeaders(200, data.length);
            ex.getResponseBody().write(data);
            ex.close();
        });
        server.start();

        URL codeBase = new URL("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        SecurityGate.setActivePolicy(new SecurityPolicy(SecurityMode.TRUST, "127.0.0.1", null, null));

        try (AppletClassLoader loader = new AppletClassLoader(codeBase, List.of())) {
            Class<?> cls = loader.loadClass("avail.LegacyAvailableApplet");
            CompatApplet applet = (CompatApplet) cls.getDeclaredConstructor().newInstance();
            applet.init();
            assertEquals(expectedXml, cls.getField("loadedText").get(applet));
        }
    }

    @Test
    void defaultAppletContextResolvesJarImageViaClassLoaderFallback(@TempDir Path tempDir) throws Exception {
        Path classesDir = TestAppletCompiler.compile(tempDir, Map.of(
                "imgdemo.ImgApplet", "package imgdemo; public class ImgApplet extends java.applet.Applet {}"
        ));
        BufferedImage img = new BufferedImage(16, 12, BufferedImage.TYPE_INT_RGB);
        ImageIO.write(img, "png", classesDir.resolve("sprite.png").toFile());

        Path webDir = tempDir.resolve("web");
        Files.createDirectories(webDir);
        Path jar = TestAppletCompiler.packageJar(classesDir, webDir.resolve("game.jar"));
        URL codeBase = webDir.toUri().toURL();

        SecurityGate.setActivePolicy(new SecurityPolicy(SecurityMode.TRUST, null, null, null));
        try (AppletClassLoader loader = new AppletClassLoader(codeBase, List.of(jar))) {
            Class<?> cls = loader.loadClass("imgdemo.ImgApplet");
            CompatApplet applet = (CompatApplet) cls.getDeclaredConstructor().newInstance();
            DefaultAppletContext ctx = new DefaultAppletContext(null, null, loader, codeBase);
            DefaultAppletStub stub = new DefaultAppletStub(codeBase, codeBase, Map.of(), ctx, null);
            applet.setStub(stub);

            // sprite.png does NOT exist loose in webDir, only inside game.jar
            Image loaded = applet.getImage(applet.getCodeBase(), "sprite.png");
            assertNotNull(loaded);
            assertEquals(16, loaded.getWidth(null));
            assertEquals(12, loaded.getHeight(null));
        }
    }

    @Test
    void oneArgClassForNameResolvesAppletClassesFromAppletClassLoader(@TempDir Path tempDir) throws Exception {
        String entitySrc = """
                package dyn;
                public class GameEntity {
                    public String label() { return "entity-ok"; }
                }
                """;
        String appletSrc = """
                package dyn;
                import java.applet.Applet;
                public class DynamicLoaderApplet extends Applet {
                    public String loadedLabel;

                    @Override
                    public void init() {
                        try {
                            Class<?> cls = Class.forName("dyn.GameEntity");
                            Object obj = cls.getDeclaredConstructor().newInstance();
                            loadedLabel = (String) cls.getMethod("label").invoke(obj);
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    }
                }
                """;

        Path classesDir = TestAppletCompiler.compile(tempDir, Map.of(
                "dyn.GameEntity", entitySrc,
                "dyn.DynamicLoaderApplet", appletSrc
        ));
        SecurityGate.setActivePolicy(new SecurityPolicy(SecurityMode.TRUST, null, null, null));

        try (AppletClassLoader loader = new AppletClassLoader(classesDir.toUri().toURL(), List.of())) {
            Class<?> cls = loader.loadClass("dyn.DynamicLoaderApplet");
            CompatApplet applet = (CompatApplet) cls.getDeclaredConstructor().newInstance();
            applet.init();
            assertEquals("entity-ok", cls.getField("loadedLabel").get(applet));
        }
    }
}
