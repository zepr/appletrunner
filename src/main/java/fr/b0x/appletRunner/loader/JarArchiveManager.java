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

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Resolves local JAR URLs and downloads remote HTTP/HTTPS JAR archives into a managed
 * temporary directory so both signature verification and classloading share the exact same files.
 */
public final class JarArchiveManager implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(JarArchiveManager.class);

    private final HttpClient httpClient;
    private Path tempDir;

    public JarArchiveManager() {
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public List<Path> resolveJars(List<URL> archiveUrls) throws IOException, InterruptedException {
        if (archiveUrls == null || archiveUrls.isEmpty()) {
            return List.of();
        }
        List<Path> localPaths = new ArrayList<>();
        int index = 0;
        for (URL url : archiveUrls) {
            String protocol = url.getProtocol().toLowerCase(Locale.ROOT);
            if ("file".equals(protocol)) {
                Path p = Path.of(toUri(url)).toAbsolutePath().normalize();
                if (!Files.isRegularFile(p)) {
                    throw new IOException("Local JAR archive not found: " + p);
                }
                LOG.info("Using local JAR archive: {}", p);
                localPaths.add(p);
            } else if ("http".equals(protocol) || "https".equals(protocol)) {
                Path cached = downloadJar(url, index++);
                localPaths.add(cached);
            } else {
                throw new IOException("Unsupported archive protocol: " + url);
            }
        }
        return localPaths;
    }

    public Path storeBytesAsJar(byte[] bytes, URL sourceUrl) throws IOException {
        if (tempDir == null) {
            tempDir = Files.createTempDirectory("appletrunner-jars-");
        }
        String fileName = extractFileName(sourceUrl, 0);
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            fileName = fileName + ".jar";
        }
        Path target = tempDir.resolve("0_" + fileName);
        Files.write(target, bytes);
        LOG.info("Cached JAR payload ({} bytes) from {} -> {}", bytes.length, sourceUrl, target.getFileName());
        return target;
    }

    private Path downloadJar(URL url, int index) throws IOException, InterruptedException {
        if (tempDir == null) {
            tempDir = Files.createTempDirectory("appletrunner-jars-");
        }
        String fileName = extractFileName(url, index);
        Path target = tempDir.resolve(index + "_" + fileName);
        LOG.info("Downloading remote JAR archive: {}", url);
        HttpRequest request = HttpRequest.newBuilder(toUri(url))
                .timeout(Duration.ofSeconds(60))
                .header("User-Agent", "AppletRunner/1.0")
                .GET()
                .build();
        HttpResponse<Path> response = httpClient.send(request, HttpResponse.BodyHandlers.ofFile(target));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            Files.deleteIfExists(target);
            throw new IOException("HTTP " + response.statusCode() + " while downloading JAR: " + url);
        }
        LOG.info("Downloaded JAR ({} bytes): {} -> {}", Files.size(target), url, target.getFileName());
        return target;
    }

    private static String extractFileName(URL url, int index) {
        String path = url.getPath();
        if (path != null) {
            int slash = path.lastIndexOf('/');
            String candidate = slash >= 0 ? path.substring(slash + 1) : path;
            if (!candidate.isBlank()) {
                return candidate.replaceAll("[^A-Za-z0-9._-]", "_");
            }
        }
        return "archive_" + index + ".jar";
    }

    private static URI toUri(URL url) throws IOException {
        try {
            return url.toURI();
        } catch (Exception e) {
            throw new IOException("Invalid archive URL: " + url, e);
        }
    }

    @Override
    public void close() {
        if (tempDir != null && Files.exists(tempDir)) {
            try (Stream<Path> walk = Files.walk(tempDir)) {
                walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {
                    }
                });
            } catch (IOException e) {
                LOG.debug("Failed to clean up temp JAR directory {}: {}", tempDir, e.getMessage());
            }
        }
    }
}
