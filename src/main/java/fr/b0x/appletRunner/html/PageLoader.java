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
package fr.b0x.appletRunner.html;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads an HTML page from either a local filesystem path ({@code /path/to/page.html}, {@code file://...})
 * or a network URL ({@code http://...}, {@code https://...}).
 */
public final class PageLoader {

    private static final Logger LOG = LoggerFactory.getLogger(PageLoader.class);
    private static final Pattern CHARSET_PATTERN = Pattern.compile("charset\\s*=\\s*\"?([A-Za-z0-9._-]+)\"?", Pattern.CASE_INSENSITIVE);

    private final HttpClient httpClient;

    public PageLoader() {
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public record LoadedPage(URL documentBase, String htmlContent, boolean jarContent, byte[] rawBytes) {
        public LoadedPage(URL documentBase, String htmlContent) {
            this(documentBase, htmlContent, false, null);
        }
    }

    public LoadedPage load(String location) throws IOException, InterruptedException {
        String trimmed = location.trim();
        if (isHttpUrl(trimmed)) {
            return loadHttp(URI.create(trimmed));
        }
        if (trimmed.toLowerCase(Locale.ROOT).startsWith("file:")) {
            URI uri = URI.create(trimmed);
            Path path = Path.of(uri);
            return loadLocalFile(path);
        }
        Path path = Path.of(trimmed).toAbsolutePath().normalize();
        return loadLocalFile(path);
    }

    private LoadedPage loadLocalFile(Path path) throws IOException {
        if (!Files.isRegularFile(path)) {
            throw new IOException("HTML file not found: " + path);
        }
        byte[] bytes = Files.readAllBytes(path);
        URL docBase = path.toUri().toURL();
        if (fr.b0x.appletRunner.loader.JarAppletDiscoverer.hasZipMagic(bytes)) {
            LOG.info("Detected JAR binary content at local path: {} ({} bytes)", docBase, bytes.length);
            return new LoadedPage(docBase, "", true, bytes);
        }
        Charset cs = detectCharsetFromHtml(bytes).orElse(StandardCharsets.UTF_8);
        LOG.info("Loaded local HTML page: {} ({} bytes, charset={})", docBase, bytes.length, cs.name());
        return new LoadedPage(docBase, new String(bytes, cs));
    }

    private LoadedPage loadHttp(URI uri) throws IOException, InterruptedException {
        LOG.info("Fetching remote HTML page: {}", uri);
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", "AppletRunner/1.0 (Java/" + System.getProperty("java.version") + ")")
                .GET()
                .build();
        HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("HTTP " + response.statusCode() + " while loading " + uri);
        }
        String contentType = response.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
        URL finalUrl = response.uri().toURL();
        boolean isJarResponse = contentType.contains("java-archive")
                || contentType.contains("application/jar")
                || fr.b0x.appletRunner.loader.JarAppletDiscoverer.hasZipMagic(response.body());
        if (isJarResponse) {
            LOG.info("Detected remote JAR archive at {} ({} bytes, contentType={})",
                    finalUrl, response.body().length, contentType);
            return new LoadedPage(finalUrl, "", true, response.body());
        }
        Charset cs = response.headers().firstValue("Content-Type")
                .flatMap(PageLoader::parseCharsetHeader)
                .or(() -> detectCharsetFromHtml(response.body()))
                .orElse(StandardCharsets.UTF_8);
        LOG.info("Fetched remote HTML page: {} ({} bytes, charset={})", finalUrl, response.body().length, cs.name());
        return new LoadedPage(finalUrl, new String(response.body(), cs));
    }

    public static boolean isHttpUrl(String value) {
        if (value == null) {
            return false;
        }
        String lower = value.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    private static Optional<Charset> parseCharsetHeader(String header) {
        Matcher m = CHARSET_PATTERN.matcher(header);
        if (m.find()) {
            try {
                return Optional.of(Charset.forName(m.group(1)));
            } catch (Exception ignored) {
            }
        }
        return Optional.empty();
    }

    private static Optional<Charset> detectCharsetFromHtml(byte[] bytes) {
        int probeLen = Math.min(bytes.length, 4096);
        String head = new String(bytes, 0, probeLen, StandardCharsets.ISO_8859_1);
        Matcher m = CHARSET_PATTERN.matcher(head);
        if (m.find()) {
            try {
                return Optional.of(Charset.forName(m.group(1)));
            } catch (Exception ignored) {
            }
        }
        return Optional.empty();
    }
}
