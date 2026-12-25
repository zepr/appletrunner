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
import fr.b0x.appletRunner.security.SecurityMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CliAndI18nTest {

    private final CliParser parser = new CliParser();

    @Test
    void parsesHtmlAndOptions() {
        CliOptions opts = parser.parse(new String[]{
                "--trust", "--width", "900", "--height", "650",
                "--param", "a=1", "--param", "b=two=2",
                "--log-level", "debug", "--lang", "fr",
                "https://example.org/demo.html"
        });
        assertEquals("https://example.org/demo.html", opts.source());
        assertEquals(SecurityMode.TRUST, opts.securityMode());
        assertEquals(900, opts.width());
        assertEquals(650, opts.height());
        assertEquals("1", opts.parameters().get("a"));
        assertEquals("two=2", opts.parameters().get("b"));
        assertEquals("DEBUG", opts.logLevel());
        assertFalse(opts.isDirectMode());
    }

    @Test
    void parsesDirectMode() {
        CliOptions opts = parser.parse(new String[]{
                "--notrust", "--code", "com.demo.App", "--archive", "a.jar,b.jar", "--codebase", "/tmp"
        });
        assertTrue(opts.isDirectMode());
        assertEquals(SecurityMode.NO_TRUST, opts.securityMode());
        assertEquals("com.demo.App", opts.code());
        assertEquals("a.jar,b.jar", opts.archive());
        assertEquals("/tmp", opts.codeBase());
    }

    @Test
    void rejectsConflictingTrustFlags() {
        assertThrows(CliParser.CliParseException.class,
                () -> parser.parse(new String[]{"--trust", "--notrust", "index.html"}));
    }

    @Test
    void rejectsMissingSource() {
        assertThrows(CliParser.CliParseException.class,
                () -> parser.parse(new String[]{"--width", "800"}));
    }

    @Test
    void frenchAndEnglishBundlesHaveExactKeyParity() {
        ResourceBundle fr = ResourceBundle.getBundle("i18n.messages", Locale.FRENCH,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
        ResourceBundle en = ResourceBundle.getBundle("i18n.messages", Locale.ENGLISH,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));

        Set<String> frKeys = fr.keySet();
        Set<String> enKeys = en.keySet();
        assertEquals(frKeys, enKeys, "FR and EN i18n bundles must define the exact same keys");

        I18n.setLanguage("fr");
        assertTrue(I18n.get("cli.usage").contains("Utilisation"));
        I18n.setLanguage("en");
        assertTrue(I18n.get("cli.usage").contains("Usage"));
    }

    @Test
    void logFileOverrideCreatesLogFile(@TempDir Path tempDir) throws Exception {
        Path logFile = tempDir.resolve("custom.log");
        CliOptions opts = parser.parse(new String[]{
                "--log-level", "DEBUG", "--log-file", logFile.toString(), "index.html"
        });
        LoggingConfigurator.configure(opts);
        org.slf4j.LoggerFactory.getLogger(CliAndI18nTest.class).info("Test log file entry");
        assertTrue(Files.exists(logFile));
        assertTrue(Files.readString(logFile).contains("Test log file entry"));
    }
}
