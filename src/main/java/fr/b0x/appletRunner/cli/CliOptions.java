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
package fr.b0x.appletRunner.cli;

import fr.b0x.appletRunner.security.SecurityMode;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Parsed command-line options for AppletRunner.
 */
public record CliOptions(
        String source,
        boolean trust,
        boolean noTrust,
        Integer width,
        Integer height,
        String code,
        String archive,
        String codeBase,
        Map<String, String> parameters,
        Integer appletIndex,
        String appletName,
        String logLevel,
        String logFile,
        String logConfig,
        String lang,
        boolean help,
        boolean version
) {
    public CliOptions {
        parameters = parameters != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(parameters))
                : Map.of();
    }

    public boolean isDirectMode() {
        return code != null && !code.isBlank();
    }

    public SecurityMode securityMode() {
        if (trust) {
            return SecurityMode.TRUST;
        }
        if (noTrust) {
            return SecurityMode.NO_TRUST;
        }
        return SecurityMode.INTERACTIVE;
    }
}
