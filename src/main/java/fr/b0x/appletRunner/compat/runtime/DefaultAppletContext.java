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
package fr.b0x.appletRunner.compat.runtime;

import fr.b0x.appletRunner.compat.applet.CompatApplet;
import fr.b0x.appletRunner.compat.applet.CompatAppletContext;
import fr.b0x.appletRunner.compat.applet.CompatAudioClip;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.Image;
import java.awt.Toolkit;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Default {@link CompatAppletContext} implementation backing the runner host frame.
 */
public class DefaultAppletContext implements CompatAppletContext {

    private static final Logger LOG = LoggerFactory.getLogger(DefaultAppletContext.class);

    private final Map<String, CompatApplet> applets = new ConcurrentHashMap<>();
    private final Map<String, InputStream> streams = new ConcurrentHashMap<>();
    private final Map<URL, Image> imageCache = new ConcurrentHashMap<>();
    private final Consumer<String> statusConsumer;
    private final BiConsumer<URL, String> showDocumentHandler;
    private final ClassLoader resourceLoader;
    private final URL codeBase;

    public DefaultAppletContext(Consumer<String> statusConsumer, BiConsumer<URL, String> showDocumentHandler) {
        this(statusConsumer, showDocumentHandler, null, null);
    }

    public DefaultAppletContext(
            Consumer<String> statusConsumer,
            BiConsumer<URL, String> showDocumentHandler,
            ClassLoader resourceLoader,
            URL codeBase) {
        this.statusConsumer = statusConsumer != null ? statusConsumer : msg -> LOG.info("[Applet status] {}", msg);
        this.showDocumentHandler = showDocumentHandler != null ? showDocumentHandler
                : (url, target) -> LOG.info("Applet requested showDocument({}, target={})", url, target);
        this.resourceLoader = resourceLoader;
        this.codeBase = codeBase;
    }

    public void registerApplet(String name, CompatApplet applet) {
        String key = (name != null && !name.isBlank()) ? name : applet.getClass().getName();
        applets.put(key, applet);
    }

    @Override
    public CompatAudioClip getAudioClip(URL url) {
        return new SampledAudioClip(resolveWithJarFallback(url));
    }

    @Override
    public Image getImage(URL url) {
        if (url == null) {
            return null;
        }
        return imageCache.computeIfAbsent(url, u -> {
            URL resolved = resolveWithJarFallback(u);
            try {
                Image img = ImageIO.read(resolved);
                if (img != null) {
                    return img;
                }
            } catch (Exception e) {
                LOG.debug("ImageIO fallback to Toolkit for {}: {}", resolved, e.getMessage());
            }
            return Toolkit.getDefaultToolkit().createImage(resolved);
        });
    }

    private URL resolveWithJarFallback(URL url) {
        if (url == null || resourceLoader == null || codeBase == null) {
            return url;
        }
        try {
            try (InputStream probe = url.openStream()) {
                return url;
            }
        } catch (IOException ignored) {
            String baseStr = codeBase.toExternalForm();
            String urlStr = url.toExternalForm();
            if (urlStr.startsWith(baseStr)) {
                String relative = urlStr.substring(baseStr.length());
                URL jarUrl = resourceLoader.getResource(relative);
                if (jarUrl != null) {
                    LOG.debug("Resolved resource {} via applet ClassLoader -> {}", url, jarUrl);
                    return jarUrl;
                }
            }
        }
        return url;
    }

    @Override
    public CompatApplet getApplet(String name) {
        return name != null ? applets.get(name) : null;
    }

    @Override
    public Enumeration<CompatApplet> getApplets() {
        return Collections.enumeration(applets.values());
    }

    @Override
    public void showDocument(URL url) {
        showDocument(url, "_self");
    }

    @Override
    public void showDocument(URL url, String target) {
        showDocumentHandler.accept(url, target);
    }

    @Override
    public void showStatus(String status) {
        statusConsumer.accept(status != null ? status : "");
    }

    @Override
    public void setStream(String key, InputStream stream) throws IOException {
        if (key == null) {
            return;
        }
        if (stream == null) {
            streams.remove(key);
        } else {
            streams.put(key, stream);
        }
    }

    @Override
    public InputStream getStream(String key) {
        return key != null ? streams.get(key) : null;
    }

    @Override
    public Iterator<String> getStreamKeys() {
        return Collections.unmodifiableSet(streams.keySet()).iterator();
    }
}
