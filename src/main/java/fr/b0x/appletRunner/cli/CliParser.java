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

import fr.b0x.appletRunner.i18n.I18n;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Dependency-free command-line argument parser.
 */
public final class CliParser {

    private static final Set<String> VALID_LOG_LEVELS = Set.of("TRACE", "DEBUG", "INFO", "WARN", "ERROR");

    public static final class CliParseException extends IllegalArgumentException {
        public CliParseException(String message) {
            super(message);
        }
    }

    public CliOptions parse(String[] args) {
        if (args == null) {
            args = new String[0];
        }

        // Pre-scan --lang so any parse error or help text is localized accordingly
        for (int i = 0; i < args.length - 1; i++) {
            if ("--lang".equals(args[i])) {
                applyLangIfValid(args[i + 1]);
            }
        }

        String source = null;
        boolean trust = false;
        boolean noTrust = false;
        Integer width = null;
        Integer height = null;
        String code = null;
        String archive = null;
        String codeBase = null;
        Map<String, String> parameters = new LinkedHashMap<>();
        Integer appletIndex = null;
        String appletName = null;
        String logLevel = null;
        String logFile = null;
        String logConfig = null;
        String lang = null;
        boolean help = false;
        boolean version = false;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "-h", "--help" -> help = true;
                case "-V", "--version" -> version = true;
                case "--trust" -> trust = true;
                case "--notrust" -> noTrust = true;
                case "--width" -> width = parsePositiveInt(arg, nextValue(args, ++i, arg));
                case "--height" -> height = parsePositiveInt(arg, nextValue(args, ++i, arg));
                case "--code" -> code = nextValue(args, ++i, arg);
                case "--archive" -> archive = nextValue(args, ++i, arg);
                case "--codebase" -> codeBase = nextValue(args, ++i, arg);
                case "--param" -> {
                    String kv = nextValue(args, ++i, arg);
                    int eq = kv.indexOf('=');
                    if (eq <= 0) {
                        throw new CliParseException(I18n.format("cli.error.invalid.param", kv));
                    }
                    parameters.put(kv.substring(0, eq).trim(), kv.substring(eq + 1));
                }
                case "--applet-index" -> {
                    int idx = parseInt(arg, nextValue(args, ++i, arg));
                    if (idx < 0) {
                        throw new CliParseException(I18n.format("cli.error.invalid.positive", arg, idx));
                    }
                    appletIndex = idx;
                }
                case "--applet-name" -> appletName = nextValue(args, ++i, arg);
                case "--log-level" -> {
                    String lvl = nextValue(args, ++i, arg).toUpperCase(Locale.ROOT);
                    if (!VALID_LOG_LEVELS.contains(lvl)) {
                        throw new CliParseException(I18n.format("cli.error.invalid.loglevel", lvl));
                    }
                    logLevel = lvl;
                }
                case "--log-file" -> logFile = nextValue(args, ++i, arg);
                case "--log-config" -> logConfig = nextValue(args, ++i, arg);
                case "--lang" -> {
                    lang = nextValue(args, ++i, arg);
                    applyLangIfValid(lang);
                }
                default -> {
                    if (arg.startsWith("-")) {
                        throw new CliParseException(I18n.format("cli.error.unknown.option", arg));
                    }
                    if (source != null) {
                        throw new CliParseException(I18n.format("cli.error.too.many.args", arg));
                    }
                    source = arg;
                }
            }
        }

        if (trust && noTrust) {
            throw new CliParseException(I18n.get("cli.error.conflict.trust"));
        }

        if (!help && !version && source == null && (code == null || code.isBlank())) {
            throw new CliParseException(I18n.get("cli.error.missing.source"));
        }

        return new CliOptions(
                source, trust, noTrust, width, height, code, archive, codeBase,
                parameters, appletIndex, appletName, logLevel, logFile, logConfig,
                lang, help, version
        );
    }

    private static String nextValue(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new CliParseException(I18n.format("cli.error.missing.value", option));
        }
        return args[index];
    }

    private static int parseInt(String option, String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new CliParseException(I18n.format("cli.error.invalid.int", option, raw));
        }
    }

    private static int parsePositiveInt(String option, String raw) {
        int value = parseInt(option, raw);
        if (value <= 0) {
            throw new CliParseException(I18n.format("cli.error.invalid.positive", option, raw));
        }
        return value;
    }

    private static void applyLangIfValid(String lang) {
        if ("fr".equalsIgnoreCase(lang) || "en".equalsIgnoreCase(lang)) {
            I18n.setLanguage(lang);
        }
    }
}
