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

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dependency-free HTML parser extracting Java applets declared via {@code <applet>},
 * {@code <object>}, or standalone {@code <embed>} tags along with their {@code <param>} entries.
 */
public final class HtmlAppletParser {

    private static final Logger LOG = LoggerFactory.getLogger(HtmlAppletParser.class);

    private static final Pattern HTML_COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern ATTR_PATTERN = Pattern.compile(
            "([a-zA-Z_:][a-zA-Z0-9_.:-]*)\\s*(?:=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`/]+)))?",
            Pattern.DOTALL);
    private static final Pattern NUMERIC_ENTITY = Pattern.compile("&#(x?[0-9a-fA-F]+);");

    private record HtmlTag(boolean closing, String name, String attrChunk, boolean selfClosing) {
    }

    private static List<HtmlTag> scanTags(String html) {
        List<HtmlTag> tags = new ArrayList<>();
        int len = html.length();
        int i = 0;
        while (i < len) {
            int lt = html.indexOf('<', i);
            if (lt < 0 || lt + 1 >= len) {
                break;
            }
            int p = lt + 1;
            boolean closing = false;
            if (html.charAt(p) == '/') {
                closing = true;
                p++;
            }
            if (p >= len || !Character.isLetter(html.charAt(p))) {
                i = lt + 1;
                continue;
            }
            int nameStart = p;
            while (p < len && isTagNameChar(html.charAt(p))) {
                p++;
            }
            String tagName = html.substring(nameStart, p).toLowerCase(Locale.ROOT);
            int attrStart = p;

            char quote = 0;
            while (p < len) {
                char c = html.charAt(p);
                if (quote != 0) {
                    if (c == quote) {
                        quote = 0;
                    }
                } else {
                    if (c == '"' || c == '\'') {
                        quote = c;
                    } else if (c == '>') {
                        break;
                    }
                }
                p++;
            }
            if (p >= len) {
                break;
            }
            String rawAttrs = html.substring(attrStart, p).trim();
            boolean selfClosing = false;
            if (!closing && rawAttrs.endsWith("/")) {
                selfClosing = true;
                rawAttrs = rawAttrs.substring(0, rawAttrs.length() - 1).trim();
            }
            tags.add(new HtmlTag(closing, tagName, rawAttrs, selfClosing));
            i = p + 1;
        }
        return tags;
    }

    private static boolean isTagNameChar(char c) {
        return Character.isLetterOrDigit(c) || c == '-' || c == ':' || c == '_';
    }

    private static final Set<String> RESERVED_EMBED_ATTRS = Set.of(
            "type", "code", "java_code", "codebase", "java_codebase",
            "archive", "java_archive", "width", "height", "name", "id",
            "alt", "align", "vspace", "hspace", "pluginspage", "mayscript", "scriptable"
    );

    public List<AppletDescriptor> parse(String html, URL documentBase) {
        if (html == null || html.isBlank()) {
            return List.of();
        }
        String cleaned = HTML_COMMENT.matcher(html).replaceAll("");
        URL baseDir = toDirectoryUrl(documentBase);

        List<AppletDescriptor> result = new ArrayList<>();

        // Parser state for nested <applet> or <object>
        String activeContainerTag = null;
        Map<String, String> containerAttrs = null;
        Map<String, String> containerParams = null;
        int containerDepth = 0;

        for (HtmlTag tag : scanTags(cleaned)) {
            boolean closing = tag.closing();
            String tagName = tag.name();
            String attrChunk = tag.attrChunk();
            boolean selfClosing = tag.selfClosing();

            if (!closing) {
                Map<String, String> attrs = parseAttributes(attrChunk);

                if (activeContainerTag == null) {
                    if ("applet".equals(tagName)) {
                        if (selfClosing) {
                            addIfValid(result, buildFromAppletTag(attrs, Map.of(), documentBase, baseDir));
                        } else {
                            activeContainerTag = "applet";
                            containerAttrs = attrs;
                            containerParams = new LinkedHashMap<>();
                            containerDepth = 1;
                        }
                    } else if ("object".equals(tagName)) {
                        if (selfClosing) {
                            addIfValid(result, buildFromObjectTag(attrs, Map.of(), documentBase, baseDir));
                        } else {
                            activeContainerTag = "object";
                            containerAttrs = attrs;
                            containerParams = new LinkedHashMap<>();
                            containerDepth = 1;
                        }
                    } else if ("embed".equals(tagName)) {
                        addIfValid(result, buildFromEmbedTag(attrs, documentBase, baseDir));
                    }
                } else {
                    if (tagName.equals(activeContainerTag) && !selfClosing) {
                        containerDepth++;
                    } else if ("param".equals(tagName)) {
                        String pName = attrs.get("name");
                        String pVal = attrs.get("value");
                        if (pName != null && !pName.isBlank()) {
                            containerParams.put(pName.trim(), pVal != null ? pVal : "");
                        }
                    } else if ("embed".equals(tagName) && "object".equals(activeContainerTag)) {
                        // Classic Sun HTML Converter nests <embed> inside <object> as fallback;
                        // merge missing attributes instead of emitting a duplicate applet.
                        mergeFallbackEmbedAttrs(containerAttrs, containerParams, attrs);
                    }
                }
            } else if (activeContainerTag != null && tagName.equals(activeContainerTag)) {
                containerDepth--;
                if (containerDepth <= 0) {
                    if ("applet".equals(activeContainerTag)) {
                        addIfValid(result, buildFromAppletTag(containerAttrs, containerParams, documentBase, baseDir));
                    } else if ("object".equals(activeContainerTag)) {
                        addIfValid(result, buildFromObjectTag(containerAttrs, containerParams, documentBase, baseDir));
                    }
                    activeContainerTag = null;
                    containerAttrs = null;
                    containerParams = null;
                    containerDepth = 0;
                }
            }
        }

        // Flush unclosed <applet> / <object> in malformed legacy HTML
        if (activeContainerTag != null) {
            if ("applet".equals(activeContainerTag)) {
                addIfValid(result, buildFromAppletTag(containerAttrs, containerParams, documentBase, baseDir));
            } else if ("object".equals(activeContainerTag)) {
                addIfValid(result, buildFromObjectTag(containerAttrs, containerParams, documentBase, baseDir));
            }
        }

        return result;
    }

    private void addIfValid(List<AppletDescriptor> list, AppletDescriptor descriptor) {
        if (descriptor != null) {
            list.add(descriptor);
        }
    }

    private AppletDescriptor buildFromAppletTag(
            Map<String, String> attrs,
            Map<String, String> params,
            URL documentBase,
            URL baseDir) {
        String rawCode = firstNonBlank(attrs.get("code"), getParamIgnoreCase(params, "code"), getParamIgnoreCase(params, "java_code"));
        String code = AppletDescriptor.normalizeClassName(rawCode);
        if (code == null || code.isBlank()) {
            LOG.warn("Skipping <applet> tag without a 'code' attribute");
            return null;
        }
        String rawCodeBase = firstNonBlank(attrs.get("codebase"), getParamIgnoreCase(params, "codebase"), getParamIgnoreCase(params, "java_codebase"));
        URL codeBase = resolveCodeBase(baseDir, rawCodeBase);
        String rawArchive = firstNonBlank(attrs.get("archive"), getParamIgnoreCase(params, "archive"), getParamIgnoreCase(params, "java_archive"));
        List<URL> archives = resolveArchives(codeBase, rawArchive);
        Integer width = parseDimension(attrs.get("width"));
        Integer height = parseDimension(attrs.get("height"));
        String name = firstNonBlank(attrs.get("name"), attrs.get("id"));
        String alt = attrs.get("alt");
        return new AppletDescriptor(code, archives, codeBase, documentBase, width, height, name, alt, params);
    }

    private AppletDescriptor buildFromObjectTag(
            Map<String, String> attrs,
            Map<String, String> params,
            URL documentBase,
            URL baseDir) {
        String classId = attrs.get("classid");
        String type = attrs.get("type");

        boolean isJavaObject = false;
        String codeFromClassId = null;

        if (classId != null) {
            String lower = classId.toLowerCase(Locale.ROOT).trim();
            if (lower.startsWith("java:")) {
                isJavaObject = true;
                codeFromClassId = classId.trim().substring(5);
            } else if (lower.contains("8ad9c840-044e-11d1-b3e9-00805f499d93") || lower.contains("cafeefac-")) {
                isJavaObject = true;
            }
        }
        if (type != null) {
            String lowerType = type.toLowerCase(Locale.ROOT);
            if (lowerType.startsWith("application/x-java-applet") || lowerType.startsWith("application/x-java-vm")) {
                isJavaObject = true;
            }
        }

        String rawCode = firstNonBlank(
                codeFromClassId,
                getParamIgnoreCase(params, "java_code"),
                getParamIgnoreCase(params, "code"),
                attrs.get("code"));

        if (!isJavaObject && (rawCode == null || rawCode.isBlank())) {
            return null;
        }

        String code = AppletDescriptor.normalizeClassName(rawCode);
        if (code == null || code.isBlank()) {
            LOG.warn("Skipping Java <object> tag without a 'code' parameter");
            return null;
        }

        // Note: on IE <object>, HTML 'codebase' often points to JRE cab installer, whereas param 'codebase'/'java_codebase' points to classes.
        String paramCodeBase = firstNonBlank(getParamIgnoreCase(params, "java_codebase"), getParamIgnoreCase(params, "codebase"));
        String attrCodeBase = attrs.get("codebase");
        String chosenCodeBase = paramCodeBase;
        if (chosenCodeBase == null && attrCodeBase != null && !attrCodeBase.toLowerCase(Locale.ROOT).contains(".cab")) {
            chosenCodeBase = attrCodeBase;
        }

        URL codeBase = resolveCodeBase(baseDir, chosenCodeBase);
        String rawArchive = firstNonBlank(
                getParamIgnoreCase(params, "java_archive"),
                getParamIgnoreCase(params, "archive"),
                attrs.get("archive"));
        List<URL> archives = resolveArchives(codeBase, rawArchive);
        Integer width = parseDimension(attrs.get("width"));
        Integer height = parseDimension(attrs.get("height"));
        String name = firstNonBlank(attrs.get("name"), attrs.get("id"));
        String alt = attrs.get("alt");
        return new AppletDescriptor(code, archives, codeBase, documentBase, width, height, name, alt, params);
    }

    private AppletDescriptor buildFromEmbedTag(
            Map<String, String> attrs,
            URL documentBase,
            URL baseDir) {
        String type = attrs.get("type");
        if (type == null || (!type.toLowerCase(Locale.ROOT).startsWith("application/x-java-applet")
                && !type.toLowerCase(Locale.ROOT).startsWith("application/x-java-vm"))) {
            return null;
        }
        String rawCode = firstNonBlank(attrs.get("java_code"), attrs.get("code"));
        String code = AppletDescriptor.normalizeClassName(rawCode);
        if (code == null || code.isBlank()) {
            return null;
        }
        URL codeBase = resolveCodeBase(baseDir, firstNonBlank(attrs.get("java_codebase"), attrs.get("codebase")));
        List<URL> archives = resolveArchives(codeBase, firstNonBlank(attrs.get("java_archive"), attrs.get("archive")));
        Integer width = parseDimension(attrs.get("width"));
        Integer height = parseDimension(attrs.get("height"));
        String name = firstNonBlank(attrs.get("name"), attrs.get("id"));
        String alt = attrs.get("alt");

        Map<String, String> params = new LinkedHashMap<>();
        attrs.forEach((k, v) -> {
            if (!RESERVED_EMBED_ATTRS.contains(k.toLowerCase(Locale.ROOT))) {
                params.put(k, v);
            }
        });
        return new AppletDescriptor(code, archives, codeBase, documentBase, width, height, name, alt, params);
    }

    private void mergeFallbackEmbedAttrs(
            Map<String, String> objectAttrs,
            Map<String, String> objectParams,
            Map<String, String> embedAttrs) {
        String embedCode = firstNonBlank(embedAttrs.get("java_code"), embedAttrs.get("code"));
        if (embedCode != null && getParamIgnoreCase(objectParams, "code") == null && objectAttrs.get("code") == null) {
            objectParams.put("code", embedCode);
        }
        String embedArchive = firstNonBlank(embedAttrs.get("java_archive"), embedAttrs.get("archive"));
        if (embedArchive != null && getParamIgnoreCase(objectParams, "archive") == null && objectAttrs.get("archive") == null) {
            objectParams.put("archive", embedArchive);
        }
        String embedCodeBase = firstNonBlank(embedAttrs.get("java_codebase"), embedAttrs.get("codebase"));
        if (embedCodeBase != null && getParamIgnoreCase(objectParams, "codebase") == null) {
            objectParams.put("codebase", embedCodeBase);
        }
    }

    private static Map<String, String> parseAttributes(String attrChunk) {
        Map<String, String> attrs = new LinkedHashMap<>();
        if (attrChunk == null || attrChunk.isBlank()) {
            return attrs;
        }
        Matcher m = ATTR_PATTERN.matcher(attrChunk);
        while (m.find()) {
            String key = m.group(1).toLowerCase(Locale.ROOT);
            String value = m.group(2);
            if (value == null) {
                value = m.group(3);
            }
            if (value == null) {
                value = m.group(4);
            }
            attrs.put(key, value != null ? decodeHtmlEntities(value) : "");
        }
        return attrs;
    }

    private static String getParamIgnoreCase(Map<String, String> params, String key) {
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (e.getKey().equalsIgnoreCase(key)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    public static Integer parseDimension(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.endsWith("%")) {
            return null;
        }
        if (s.endsWith("px")) {
            s = s.substring(0, s.length() - 2).trim();
        }
        try {
            int val = Integer.parseInt(s);
            return val > 0 ? val : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static URL toDirectoryUrl(URL documentBase) {
        if (documentBase == null) {
            return null;
        }
        String external = documentBase.toExternalForm();
        int queryIdx = external.indexOf('?');
        if (queryIdx >= 0) {
            external = external.substring(0, queryIdx);
        }
        int hashIdx = external.indexOf('#');
        if (hashIdx >= 0) {
            external = external.substring(0, hashIdx);
        }
        if (external.endsWith("/")) {
            return documentBase;
        }
        int lastSlash = external.lastIndexOf('/');
        String dir = lastSlash >= 0 ? external.substring(0, lastSlash + 1) : external + "/";
        try {
            return URI.create(dir).toURL();
        } catch (Exception e) {
            return documentBase;
        }
    }

    public static URL resolveCodeBase(URL baseDir, String rawCodeBase) {
        if (rawCodeBase == null || rawCodeBase.isBlank()) {
            return baseDir;
        }
        String normalized = rawCodeBase.trim();
        if (!normalized.endsWith("/")) {
            normalized = normalized + "/";
        }
        try {
            URL resolved = resolveRelative(baseDir, normalized);
            String ext = resolved.toExternalForm();
            if (!ext.endsWith("/")) {
                resolved = URI.create(ext + "/").toURL();
            }
            return resolved;
        } catch (Exception e) {
            LOG.warn("Invalid codebase '{}', falling back to document directory: {}", rawCodeBase, e.getMessage());
            return baseDir;
        }
    }

    public static List<URL> resolveArchives(URL codeBase, String rawArchive) {
        if (rawArchive == null || rawArchive.isBlank()) {
            return List.of();
        }
        List<URL> archives = new ArrayList<>();
        String[] parts = rawArchive.split("[,\\s]+");
        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                archives.add(resolveRelative(codeBase, trimmed));
            } catch (Exception e) {
                LOG.warn("Skipping invalid archive entry '{}': {}", trimmed, e.getMessage());
            }
        }
        return archives;
    }

    public static URL resolveRelative(URL base, String spec) throws MalformedURLException {
        if (base == null) {
            return URI.create(spec).toURL();
        }
        try {
            URI baseUri = base.toURI();
            URI resolved = baseUri.resolve(spec.replace(" ", "%20"));
            return resolved.toURL();
        } catch (Exception e) {
            @SuppressWarnings("deprecation")
            URL fallback = new URL(base, spec);
            return fallback;
        }
    }

    public static String decodeHtmlEntities(String input) {
        if (input == null || !input.contains("&")) {
            return input;
        }
        String s = input
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&#39;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&");
        Matcher m = NUMERIC_ENTITY.matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String code = m.group(1);
            try {
                int cp = code.startsWith("x") || code.startsWith("X")
                        ? Integer.parseInt(code.substring(1), 16)
                        : Integer.parseInt(code, 10);
                m.appendReplacement(sb, Matcher.quoteReplacement(new String(Character.toChars(cp))));
            } catch (Exception ignored) {
                m.appendReplacement(sb, Matcher.quoteReplacement(m.group(0)));
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
