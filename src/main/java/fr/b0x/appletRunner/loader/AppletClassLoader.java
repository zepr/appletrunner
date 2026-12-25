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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.Permissions;
import java.security.ProtectionDomain;
import java.security.cert.Certificate;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Custom local and network {@link ClassLoader} capable of loading applets packaged as JAR archives
 * or as exploded {@code .class} files over local disk or HTTP/HTTPS, applying ASM bytecode
 * remapping (JRE 26+ compatibility) and security instrumentation on every loaded applet class.
 */
public class AppletClassLoader extends ClassLoader implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(AppletClassLoader.class);

    private final URL codeBase;
    private final List<Path> jarPaths;
    private final List<JarFile> openJars = new ArrayList<>();
    private final AppletBytecodeTransformer transformer;
    private final HttpClient httpClient;
    private final ProtectionDomain protectionDomain;

    public AppletClassLoader(URL codeBase, List<Path> jarPaths, ClassLoader parent) throws IOException {
        super(parent);
        this.codeBase = codeBase;
        this.jarPaths = jarPaths != null ? List.copyOf(jarPaths) : List.of();
        this.transformer = new AppletBytecodeTransformer(parent);
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        this.protectionDomain = new ProtectionDomain(
                new CodeSource(codeBase, (Certificate[]) null),
                new Permissions()
        );

        for (Path p : this.jarPaths) {
            openJars.add(new JarFile(p.toFile(), false));
        }
    }

    public AppletClassLoader(URL codeBase, List<Path> jarPaths) throws IOException {
        this(codeBase, jarPaths, AppletClassLoader.class.getClassLoader());
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            // Redirect dynamic lookups (e.g. loadClass("java.applet.Applet") or "sun.audio.AudioStream") to compat layer
            String redirected = AppletBytecodeTransformer.remapBinaryClassName(name);
            if (!name.equals(redirected)) {
                return super.loadClass(redirected, resolve);
            }

            Class<?> loaded = findLoadedClass(name);
            if (loaded != null) {
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }

            if (isParentDelegated(name)) {
                return super.loadClass(name, resolve);
            }

            // Try loading from applet JARs or exploded codebase first (so every applet class is instrumented!)
            try {
                Class<?> appletClass = findClass(name);
                if (resolve) {
                    resolveClass(appletClass);
                }
                return appletClass;
            } catch (ClassNotFoundException ignored) {
                return super.loadClass(name, resolve);
            }
        }
    }

    private static boolean isParentDelegated(String name) {
        return name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("jdk.")
                || name.startsWith("sun.")
                || name.startsWith("com.sun.")
                || name.startsWith("org.w3c.")
                || name.startsWith("org.xml.")
                || name.startsWith("org.ietf.")
                || name.startsWith("org.jcp.")
                || name.startsWith("fr.b0x.appletRunner.compat.")
                || name.equals("fr.b0x.appletRunner.security.SecurityInterceptor");
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        String resourcePath = name.replace('.', '/') + ".class";
        byte[] rawBytes = loadRawBytes(resourcePath);
        if (rawBytes == null) {
            throw new ClassNotFoundException(name);
        }

        byte[] transformed = transformer.transform(rawBytes);
        definePackageIfNeeded(name);
        LOG.debug("Loaded & transformed applet class: {} ({} -> {} bytes)", name, rawBytes.length, transformed.length);
        return defineClass(name, transformed, 0, transformed.length, protectionDomain);
    }

    private void definePackageIfNeeded(String className) {
        int lastDot = className.lastIndexOf('.');
        if (lastDot > 0) {
            String pkgName = className.substring(0, lastDot);
            if (getDefinedPackage(pkgName) == null) {
                try {
                    definePackage(pkgName, null, null, null, null, null, null, codeBase);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    private byte[] loadRawBytes(String resourcePath) {
        // 1. Search JAR archives
        for (JarFile jar : openJars) {
            JarEntry entry = jar.getJarEntry(resourcePath);
            if (entry != null && !entry.isDirectory()) {
                try (InputStream is = jar.getInputStream(entry)) {
                    return is.readAllBytes();
                } catch (IOException e) {
                    LOG.warn("Failed reading {} from {}: {}", resourcePath, jar.getName(), e.getMessage());
                }
            }
        }

        // 2. Search exploded files on codeBase (local directory or HTTP/HTTPS)
        if (codeBase != null) {
            return loadFromCodeBase(resourcePath);
        }
        return null;
    }

    private byte[] loadFromCodeBase(String resourcePath) {
        String protocol = codeBase.getProtocol().toLowerCase(Locale.ROOT);
        try {
            if ("file".equals(protocol)) {
                Path baseDir = Path.of(codeBase.toURI());
                Path file = baseDir.resolve(resourcePath).normalize();
                if (Files.isRegularFile(file)) {
                    LOG.debug("Loading exploded file from local codeBase: {}", file);
                    return Files.readAllBytes(file);
                }
            } else if ("http".equals(protocol) || "https".equals(protocol)) {
                URI target = codeBase.toURI().resolve(resourcePath);
                LOG.debug("Fetching exploded class/resource over network: {}", target);
                HttpRequest req = HttpRequest.newBuilder(target)
                        .timeout(Duration.ofSeconds(20))
                        .header("User-Agent", "AppletRunner/1.0")
                        .GET()
                        .build();
                HttpResponse<byte[]> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    return resp.body();
                }
            }
        } catch (Exception e) {
            LOG.debug("Could not load '{}' from codeBase {}: {}", resourcePath, codeBase, e.getMessage());
        }
        return null;
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        if (name == null) {
            return null;
        }
        String clean = name.startsWith("/") ? name.substring(1) : name;
        byte[] bytes = loadRawBytes(clean);
        if (bytes != null) {
            // Returning a ByteArrayInputStream ensures legacy idioms like `new byte[is.available()]`
            // always see the exact full resource length (both for JAR and HTTP codeBase resources).
            return new ByteArrayInputStream(bytes);
        }
        return super.getResourceAsStream(name);
    }

    @Override
    protected URL findResource(String name) {
        String clean = name.startsWith("/") ? name.substring(1) : name;

        // 1. Search JAR archives
        for (int i = 0; i < openJars.size(); i++) {
            JarFile jar = openJars.get(i);
            if (jar.getJarEntry(clean) != null) {
                try {
                    String jarUrl = jarPaths.get(i).toUri().toURL().toExternalForm();
                    return URI.create("jar:" + jarUrl + "!/" + clean.replace(" ", "%20")).toURL();
                } catch (Exception e) {
                    LOG.debug("Unable to build jar resource URL for {}: {}", clean, e.getMessage());
                }
            }
        }

        // 2. Search codeBase (local or HTTP/HTTPS)
        if (codeBase != null) {
            try {
                String protocol = codeBase.getProtocol().toLowerCase(Locale.ROOT);
                if ("file".equals(protocol)) {
                    Path baseDir = Path.of(codeBase.toURI());
                    Path file = baseDir.resolve(clean).normalize();
                    if (Files.isRegularFile(file)) {
                        return file.toUri().toURL();
                    }
                } else if ("http".equals(protocol) || "https".equals(protocol)) {
                    URI target = codeBase.toURI().resolve(clean.replace(" ", "%20"));
                    HttpRequest req = HttpRequest.newBuilder(target)
                            .timeout(Duration.ofSeconds(10))
                            .method("HEAD", HttpRequest.BodyPublishers.noBody())
                            .build();
                    HttpResponse<Void> resp = httpClient.send(req, HttpResponse.BodyHandlers.discarding());
                    if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                        return target.toURL();
                    }
                }
            } catch (Exception e) {
                LOG.debug("Resource lookup failed on codeBase for {}: {}", clean, e.getMessage());
            }
        }
        return null;
    }

    @Override
    protected Enumeration<URL> findResources(String name) {
        List<URL> found = new ArrayList<>();
        URL single = findResource(name);
        if (single != null) {
            found.add(single);
        }
        return Collections.enumeration(found);
    }

    @Override
    public void close() {
        for (JarFile jar : openJars) {
            try {
                jar.close();
            } catch (IOException ignored) {
            }
        }
        openJars.clear();
    }
}
