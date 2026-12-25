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

import java.net.URL;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable description of an applet discovered in an HTML document or built via direct CLI mode.
 */
public record AppletDescriptor(
        String code,
        List<URL> archives,
        URL codeBase,
        URL documentBase,
        Integer width,
        Integer height,
        String name,
        String alt,
        Map<String, String> parameters
) {

    public AppletDescriptor {
        archives = archives != null ? List.copyOf(archives) : List.of();
        parameters = parameters != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(parameters))
                : Map.of();
    }

    public boolean hasValidDimensions() {
        return width != null && width > 0 && height != null && height > 0;
    }

    public String displayName() {
        if (name != null && !name.isBlank()) {
            return name + " (" + code + ")";
        }
        return code;
    }

    public AppletDescriptor withDimensions(int newWidth, int newHeight) {
        return new AppletDescriptor(code, archives, codeBase, documentBase, newWidth, newHeight, name, alt, parameters);
    }

    public AppletDescriptor withMergedParameters(Map<String, String> overrides) {
        if (overrides == null || overrides.isEmpty()) {
            return this;
        }
        Map<String, String> merged = new LinkedHashMap<>(parameters);
        merged.putAll(overrides);
        return new AppletDescriptor(code, archives, codeBase, documentBase, width, height, name, alt, merged);
    }

    /**
     * Normalizes an HTML {@code code} attribute (e.g. {@code com/foo/Bar.class} or {@code Bar.class})
     * into a standard binary Java class name ({@code com.foo.Bar}).
     */
    public static String normalizeClassName(String rawCode) {
        if (rawCode == null) {
            return null;
        }
        String s = rawCode.trim();
        if (s.endsWith(".class") || s.endsWith(".CLASS")) {
            s = s.substring(0, s.length() - 6);
        }
        while (s.startsWith("/") || s.startsWith(".")) {
            s = s.substring(1);
        }
        return s.replace('/', '.');
    }
}
