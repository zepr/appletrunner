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
package fr.b0x.appletRunner;

import fr.b0x.appletRunner.cli.CliOptions;
import fr.b0x.appletRunner.cli.CliParser;
import fr.b0x.appletRunner.cli.LoggingConfigurator;
import fr.b0x.appletRunner.compat.applet.CompatApplet;
import fr.b0x.appletRunner.html.AppletDescriptor;
import fr.b0x.appletRunner.html.HtmlAppletParser;
import fr.b0x.appletRunner.html.PageLoader;
import fr.b0x.appletRunner.i18n.I18n;
import fr.b0x.appletRunner.loader.AppletClassLoader;
import fr.b0x.appletRunner.loader.JarAppletDiscoverer;
import fr.b0x.appletRunner.loader.JarArchiveManager;
import fr.b0x.appletRunner.security.SecurityGate;
import fr.b0x.appletRunner.security.SecurityMode;
import fr.b0x.appletRunner.security.SecurityPolicy;
import fr.b0x.appletRunner.security.SecurityViolationAbortException;
import fr.b0x.appletRunner.security.cert.JarSignatureInfo;
import fr.b0x.appletRunner.security.cert.JarSignatureInspector;
import fr.b0x.appletRunner.ui.AppletChooserDialog;
import fr.b0x.appletRunner.ui.AppletHostFrame;
import fr.b0x.appletRunner.ui.CertificateTrustDialog;
import fr.b0x.appletRunner.ui.DimensionDialog;
import fr.b0x.appletRunner.ui.SecurityPromptDialog;
import fr.b0x.appletRunner.ui.UiTheme;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * CLI entry point for AppletRunner ({@code java -jar appletRunner.jar ...}).
 */
public final class AppletRunnerMain {

    public static final String VERSION = "1.0.0";
    private static final Logger LOG = LoggerFactory.getLogger(AppletRunnerMain.class);

    private AppletRunnerMain() {
    }

    public static void main(String[] args) {
        int exitCode = run(args);
        if (exitCode >= 0) {
            System.exit(exitCode);
        }
    }

    /**
     * Executes the CLI flow. Returns a non-negative exit code when finished immediately,
     * or {@code -1} when the Swing UI frame has taken over the process lifecycle.
     */
    public static int run(String[] args) {
        CliOptions options;
        try {
            options = new CliParser().parse(args);
        } catch (CliParser.CliParseException e) {
            System.err.println(e.getMessage());
            System.err.println();
            System.err.println(I18n.get("cli.usage"));
            return 1;
        }

        if (options.help()) {
            System.out.println(I18n.get("cli.usage"));
            return 0;
        }
        if (options.version()) {
            System.out.println(I18n.format("app.version.line", VERSION, System.getProperty("java.version")));
            return 0;
        }

        try {
            LoggingConfigurator.configure(options);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            return 1;
        }

        LOG.info("Starting AppletRunner {} on Java {} (securityMode={})",
                VERSION, System.getProperty("java.version"), options.securityMode());

        JarArchiveManager archiveManager = new JarArchiveManager();
        boolean ownershipTransferred = false;
        try {
            ResolvedLaunch launch = resolveLaunch(options, archiveManager);
            if (launch == null) {
                return 3; // User cancelled applet selection
            }
            AppletDescriptor descriptor = launch.descriptor();
            List<Path> localJars = launch.localJars();

            // Apply CLI dimension overrides if provided
            Integer finalW = options.width() != null ? options.width() : descriptor.width();
            Integer finalH = options.height() != null ? options.height() : descriptor.height();
            if (finalW != null && finalH != null && finalW > 0 && finalH > 0) {
                descriptor = descriptor.withDimensions(finalW, finalH);
            } else {
                Optional<Dimension> chosen = promptForDimensions(descriptor.displayName(), finalW, finalH);
                if (chosen.isEmpty()) {
                    LOG.info("Launch cancelled at dimension dialog.");
                    return 3;
                }
                descriptor = descriptor.withDimensions(chosen.get().width, chosen.get().height);
            }

            LOG.info("Applet resolved: code={}, codeBase={}, archives={}, size={}x{}",
                    descriptor.code(), descriptor.codeBase(), descriptor.archives(),
                    descriptor.width(), descriptor.height());

            JarSignatureInfo sigInfo = new JarSignatureInspector().inspect(localJars);

            SecurityMode effectiveMode = options.securityMode();
            if (sigInfo.isSigned()) {
                logCertificateSummary(sigInfo);
                if (effectiveMode == SecurityMode.INTERACTIVE) {
                    CertificateTrustDialog.TrustChoice choice = promptForCertificateTrust(descriptor.displayName(), sigInfo);
                    if (choice == CertificateTrustDialog.TrustChoice.REJECT) {
                        LOG.info("User rejected signed applet certificate; exiting.");
                        return 3;
                    }
                    if (choice == CertificateTrustDialog.TrustChoice.TRUST_SENSITIVE) {
                        LOG.info("User granted session trust based on applet certificate.");
                        effectiveMode = SecurityMode.TRUST;
                    }
                }
            }

            AtomicReference<JFrame> hostFrameRef = new AtomicReference<>();
            String originHost = descriptor.codeBase() != null ? descriptor.codeBase().getHost() : null;
            String appletLabel = descriptor.displayName();
            SecurityPolicy policy = new SecurityPolicy(
                    effectiveMode,
                    originHost,
                    req -> SecurityPromptDialog.prompt(hostFrameRef.get(), appletLabel, req),
                    null
            );
            SecurityGate.setActivePolicy(policy);

            AppletClassLoader classLoader = new AppletClassLoader(descriptor.codeBase(), localJars);
            Thread.currentThread().setContextClassLoader(classLoader);

            Class<?> appletClass = classLoader.loadClass(descriptor.code());
            if (!CompatApplet.class.isAssignableFrom(appletClass)) {
                classLoader.close();
                throw new IllegalArgumentException(
                        "Class '" + descriptor.code() + "' does not extend java.applet.Applet or javax.swing.JApplet.");
            }

            CompatApplet appletInstance = (CompatApplet) appletClass.getDeclaredConstructor().newInstance();

            if (GraphicsEnvironment.isHeadless()) {
                // In headless execution (e.g. CLI verification with --trust / --notrust), run lifecycle directly
                LOG.warn("Running in headless mode: Swing window skipped, executing init()/start() directly.");
                int w = descriptor.width() != null ? descriptor.width() : 800;
                int h = descriptor.height() != null ? descriptor.height() : 600;
                var ctx = new fr.b0x.appletRunner.compat.runtime.DefaultAppletContext(
                        null, null, classLoader, descriptor.codeBase());
                ctx.registerApplet(descriptor.name(), appletInstance);
                var stub = new fr.b0x.appletRunner.compat.runtime.DefaultAppletStub(
                        descriptor.documentBase(), descriptor.codeBase(), descriptor.parameters(), ctx, null);
                stub.setActive(true);
                appletInstance.setStub(stub);
                appletInstance.setPreferredSize(new Dimension(w, h));
                appletInstance.setSize(w, h);
                appletInstance.init();
                appletInstance.start();
                appletInstance.stop();
                stub.setActive(false);
                appletInstance.destroy();
                classLoader.close();
                return 0;
            }

            AppletDescriptor finalDescriptor = descriptor;
            ownershipTransferred = true;
            SwingUtilities.invokeLater(() -> {
                UiTheme.installLookAndFeel();
                AppletHostFrame frame = new AppletHostFrame(
                        finalDescriptor,
                        appletInstance,
                        policy,
                        sigInfo,
                        () -> {
                            classLoader.close();
                            archiveManager.close();
                        }
                );
                hostFrameRef.set(frame);
                // startApplet() initializes the applet before showing the frame to avoid paint-before-init races
                frame.startApplet();
            });
            return -1; // Swing EDT owns process lifetime
        } catch (SecurityViolationAbortException e) {
            LOG.error("Execution aborted by security policy: {}", e.getMessage());
            return 2;
        } catch (Exception e) {
            LOG.error("Failed to launch applet", e);
            System.err.println(I18n.format("cli.error.load.failed", e.getMessage()));
            return 1;
        } finally {
            if (!ownershipTransferred) {
                archiveManager.close();
            }
        }
    }

    private record ResolvedLaunch(AppletDescriptor descriptor, List<Path> localJars) {
    }

    private static ResolvedLaunch resolveLaunch(CliOptions options, JarArchiveManager archiveManager)
            throws IOException, InterruptedException {
        if (options.source() != null && JarAppletDiscoverer.isDirectJarLocation(options.source())) {
            URL jarUrl = toSourceUrl(options.source());
            URL codeBase = options.codeBase() != null && !options.codeBase().isBlank()
                    ? toDirectoryUrl(options.codeBase())
                    : HtmlAppletParser.toDirectoryUrl(jarUrl);
            List<URL> archiveUrls = buildArchiveList(jarUrl, codeBase, options.archive());
            List<Path> localJars = archiveManager.resolveJars(archiveUrls);
            return resolveFromDirectJar(options, jarUrl, codeBase, archiveUrls, localJars);
        }

        if (options.isDirectMode()) {
            AppletDescriptor direct = buildDirectDescriptor(options);
            List<Path> localJars = archiveManager.resolveJars(direct.archives());
            return new ResolvedLaunch(direct, localJars);
        }

        PageLoader loader = new PageLoader();
        PageLoader.LoadedPage page = loader.load(options.source());
        if (page.jarContent()) {
            URL jarUrl = page.documentBase();
            URL codeBase = options.codeBase() != null && !options.codeBase().isBlank()
                    ? toDirectoryUrl(options.codeBase())
                    : HtmlAppletParser.toDirectoryUrl(jarUrl);
            Path primaryJar = archiveManager.storeBytesAsJar(page.rawBytes(), jarUrl);
            List<URL> extraArchiveUrls = HtmlAppletParser.resolveArchives(codeBase, options.archive());
            List<URL> allArchiveUrls = new java.util.ArrayList<>();
            allArchiveUrls.add(jarUrl);
            allArchiveUrls.addAll(extraArchiveUrls);

            List<Path> localJars = new java.util.ArrayList<>();
            localJars.add(primaryJar);
            localJars.addAll(archiveManager.resolveJars(extraArchiveUrls));
            return resolveFromDirectJar(options, jarUrl, codeBase, allArchiveUrls, localJars);
        }

        List<AppletDescriptor> found = new HtmlAppletParser().parse(page.htmlContent(), page.documentBase());
        if (found.isEmpty()) {
            throw new IllegalArgumentException(I18n.format("cli.error.no.applet.found", options.source()));
        }
        AppletDescriptor selected = selectApplet(found, options);
        if (selected == null) {
            return null;
        }
        selected = selected.withMergedParameters(options.parameters());
        List<Path> localJars = archiveManager.resolveJars(selected.archives());
        return new ResolvedLaunch(selected, localJars);
    }

    private static ResolvedLaunch resolveFromDirectJar(
            CliOptions options,
            URL jarUrl,
            URL codeBase,
            List<URL> archiveUrls,
            List<Path> localJars) throws IOException {
        if (options.code() != null && !options.code().isBlank()) {
            String code = AppletDescriptor.normalizeClassName(options.code());
            AppletDescriptor descriptor = new AppletDescriptor(
                    code, archiveUrls, codeBase, jarUrl,
                    options.width(), options.height(),
                    null, null, options.parameters()
            );
            return new ResolvedLaunch(descriptor, localJars);
        }

        List<String> discoveredClasses = JarAppletDiscoverer.discoverAppletClasses(localJars.get(0));
        if (discoveredClasses.isEmpty()) {
            throw new IllegalArgumentException(I18n.format("cli.error.no.applet.found", jarUrl));
        }

        List<AppletDescriptor> candidates = discoveredClasses.stream()
                .map(cls -> new AppletDescriptor(
                        cls, archiveUrls, codeBase, jarUrl,
                        options.width(), options.height(),
                        null, null, options.parameters()
                ))
                .toList();

        AppletDescriptor selected = selectApplet(candidates, options);
        return selected != null ? new ResolvedLaunch(selected, localJars) : null;
    }

    private static AppletDescriptor selectApplet(List<AppletDescriptor> found, CliOptions options) {
        if (options.appletIndex() != null) {
            int idx = options.appletIndex();
            if (idx < 0 || idx >= found.size()) {
                throw new IllegalArgumentException(I18n.format("cli.error.applet.index.outofrange", idx, found.size()));
            }
            return found.get(idx);
        }
        if (options.appletName() != null) {
            return found.stream()
                    .filter(a -> options.appletName().equalsIgnoreCase(a.name())
                            || options.appletName().equalsIgnoreCase(a.code()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            I18n.format("cli.error.applet.name.notfound", options.appletName())));
        }
        if (found.size() == 1) {
            return found.get(0);
        }
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException(I18n.format("cli.error.headless.required", "AppletChooserDialog"));
        }
        return runOnEdt(() -> AppletChooserDialog.choose(null, found)).orElse(null);
    }

    private static List<URL> buildArchiveList(URL primaryJar, URL codeBase, String extraArchives) {
        List<URL> list = new java.util.ArrayList<>();
        list.add(primaryJar);
        list.addAll(HtmlAppletParser.resolveArchives(codeBase, extraArchives));
        return list;
    }

    private static URL toSourceUrl(String raw) throws IOException {
        String trimmed = raw.trim();
        if (PageLoader.isHttpUrl(trimmed) || trimmed.toLowerCase(java.util.Locale.ROOT).startsWith("file:")) {
            return URI.create(trimmed).toURL();
        }
        return Path.of(trimmed).toAbsolutePath().normalize().toUri().toURL();
    }

    private static AppletDescriptor buildDirectDescriptor(CliOptions options) throws IOException {
        String code = AppletDescriptor.normalizeClassName(options.code());
        URL codeBase;
        if (options.codeBase() != null && !options.codeBase().isBlank()) {
            codeBase = toDirectoryUrl(options.codeBase());
        } else if (options.archive() != null && !options.archive().isBlank()) {
            String firstArchive = options.archive().split("[,\\s]+")[0].trim();
            if (PageLoader.isHttpUrl(firstArchive)) {
                codeBase = HtmlAppletParser.toDirectoryUrl(URI.create(firstArchive).toURL());
            } else {
                Path p = Path.of(firstArchive).toAbsolutePath().normalize();
                Path parent = p.getParent() != null ? p.getParent() : Path.of("").toAbsolutePath();
                codeBase = parent.toUri().toURL();
            }
        } else {
            codeBase = Path.of("").toAbsolutePath().normalize().toUri().toURL();
        }

        List<URL> archives = HtmlAppletParser.resolveArchives(codeBase, options.archive());
        return new AppletDescriptor(
                code, archives, codeBase, codeBase,
                options.width(), options.height(),
                null, null, options.parameters()
        );
    }

    private static URL toDirectoryUrl(String raw) throws IOException {
        String trimmed = raw.trim();
        if (PageLoader.isHttpUrl(trimmed) || trimmed.startsWith("file:")) {
            String withSlash = trimmed.endsWith("/") ? trimmed : trimmed + "/";
            return URI.create(withSlash).toURL();
        }
        Path path = Path.of(trimmed).toAbsolutePath().normalize();
        if (Files.isRegularFile(path)) {
            path = path.getParent();
        }
        String uriStr = path.toUri().toString();
        if (!uriStr.endsWith("/")) {
            uriStr += "/";
        }
        return URI.create(uriStr).toURL();
    }

    private static Optional<Dimension> promptForDimensions(String appletName, Integer w, Integer h) {
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException(I18n.format("cli.error.headless.required", "DimensionDialog"));
        }
        return runOnEdt(() -> DimensionDialog.prompt(null, appletName, w, h));
    }

    private static CertificateTrustDialog.TrustChoice promptForCertificateTrust(String appletName, JarSignatureInfo sigInfo) {
        if (GraphicsEnvironment.isHeadless()) {
            LOG.warn("Headless mode: skipping certificate trust dialog, running in restricted mode.");
            return CertificateTrustDialog.TrustChoice.RUN_RESTRICTED;
        }
        return runOnEdt(() -> CertificateTrustDialog.prompt(null, appletName, sigInfo));
    }

    private static <T> T runOnEdt(java.util.function.Supplier<T> task) {
        if (SwingUtilities.isEventDispatchThread()) {
            return task.get();
        }
        AtomicReference<T> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> result.set(task.get()));
        } catch (Exception e) {
            throw new RuntimeException("UI dialog execution failed", e);
        }
        return result.get();
    }

    private static void logCertificateSummary(JarSignatureInfo sigInfo) {
        if (sigInfo.primaryCertificate() != null) {
            var c = sigInfo.primaryCertificate();
            LOG.info("Signed JAR certificate — status={}, subject='{}', issuer='{}', valid=[{} .. {}], sha256={}",
                    sigInfo.status(), c.subjectSummary(), c.issuerSummary(),
                    c.notBefore(), c.notAfter(), c.sha256Fingerprint());
        } else {
            LOG.warn("Signed JAR status={}, error={}", sigInfo.status(), sigInfo.errorMessage());
        }
    }
}
