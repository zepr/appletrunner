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

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.FileAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.layout.PatternLayout;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Applies runtime CLI logging overrides ({@code --log-config}, {@code --log-level}, {@code --log-file})
 * on top of Log4j 2's default console configuration.
 */
public final class LoggingConfigurator {

    private LoggingConfigurator() {
    }

    public static void configure(CliOptions options) {
        if (options == null) {
            return;
        }
        if (!(LogManager.getContext(false) instanceof LoggerContext context)) {
            return;
        }

        if (options.logConfig() != null && !options.logConfig().isBlank()) {
            Path configPath = Path.of(options.logConfig()).toAbsolutePath().normalize();
            if (!Files.isRegularFile(configPath)) {
                throw new IllegalArgumentException("Log4j 2 configuration file not found: " + configPath);
            }
            try {
                Configurator.reconfigure(configPath.toUri());
            } catch (Exception e) {
                throw new IllegalArgumentException("Failed to load Log4j 2 config " + configPath + ": " + e.getMessage(), e);
            }
        }

        Configuration config = context.getConfiguration();
        LoggerConfig root = config.getRootLogger();

        if (options.logLevel() != null && !options.logLevel().isBlank()) {
            Level level = Level.toLevel(options.logLevel(), Level.INFO);
            Configurator.setRootLevel(level);
            root = config.getRootLogger();
        }

        if (options.logFile() != null && !options.logFile().isBlank()) {
            Path logPath = Path.of(options.logFile()).toAbsolutePath().normalize();
            PatternLayout layout = PatternLayout.newBuilder()
                    .withConfiguration(config)
                    .withCharset(StandardCharsets.UTF_8)
                    .withPattern("%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level [%t] %c{1.} - %msg%n")
                    .build();

            Appender fileAppender = FileAppender.newBuilder()
                    .setConfiguration(config)
                    .setName("CLI_FILE")
                    .withFileName(logPath.toString())
                    .withAppend(true)
                    .withImmediateFlush(true)
                    .setLayout(layout)
                    .build();
            fileAppender.start();

            config.addAppender(fileAppender);
            root.addAppender(fileAppender, Level.ALL, null);
            context.updateLoggers();
        }
    }
}
