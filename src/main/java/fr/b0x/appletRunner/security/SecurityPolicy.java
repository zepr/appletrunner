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
package fr.b0x.appletRunner.security;

import fr.b0x.appletRunner.i18n.I18n;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Enforces applet security decisions across {@link SecurityMode#TRUST},
 * {@link SecurityMode#INTERACTIVE}, and {@link SecurityMode#NO_TRUST}.
 */
public final class SecurityPolicy {

    private static final Logger LOG = LoggerFactory.getLogger(SecurityPolicy.class);

    private static final Set<String> SAFE_SYSTEM_PROPERTIES = Set.of(
            "java.version",
            "java.vendor",
            "java.vendor.url",
            "java.class.version",
            "os.name",
            "os.version",
            "os.arch",
            "file.separator",
            "path.separator",
            "line.separator",
            "java.specification.version",
            "java.specification.vendor",
            "java.specification.name",
            "java.vm.specification.version",
            "java.vm.specification.vendor",
            "java.vm.specification.name",
            "java.vm.version",
            "java.vm.vendor",
            "java.vm.name",
            "awt.toolkit",
            "sun.awt.enableExtraMouseButtons"
    );

    private final SecurityMode initialMode;
    private final String originHost;
    private final SecurityPromptHandler promptHandler;
    private final Consumer<SecurityRequest> abortHandler;
    private final Set<SecurityCategory> allowedCategories = ConcurrentHashMap.newKeySet();
    private final List<SecurityRequest.AuditEntry> auditLog = new CopyOnWriteArrayList<>();
    private final List<Runnable> stateListeners = new CopyOnWriteArrayList<>();
    private volatile boolean sessionTrusted;

    public SecurityPolicy(
            SecurityMode mode,
            String originHost,
            SecurityPromptHandler promptHandler,
            Consumer<SecurityRequest> abortHandler) {
        this.initialMode = mode != null ? mode : SecurityMode.INTERACTIVE;
        this.sessionTrusted = (this.initialMode == SecurityMode.TRUST);
        this.originHost = (originHost != null && !originHost.isBlank()) ? originHost.trim() : null;
        this.promptHandler = promptHandler;
        this.abortHandler = abortHandler != null ? abortHandler : SecurityPolicy::defaultAbortHandler;
    }

    public static void defaultAbortHandler(SecurityRequest request) {
        String msg = formatBlockedMessage(request);
        LOG.error(msg);
        System.err.println(msg);
        System.exit(2);
    }

    public static String formatBlockedMessage(SecurityRequest request) {
        return I18n.format(
                "security.notrust.blocked",
                request.category().displayName(),
                request.action(),
                request.target(),
                request.caller()
        );
    }

    public void grantSessionTrust() {
        this.sessionTrusted = true;
        notifyListeners();
    }

    public SecurityMode effectiveMode() {
        if (initialMode == SecurityMode.NO_TRUST) {
            return SecurityMode.NO_TRUST;
        }
        return sessionTrusted ? SecurityMode.TRUST : SecurityMode.INTERACTIVE;
    }

    public void addStateListener(Runnable listener) {
        if (listener != null) {
            stateListeners.add(listener);
        }
    }

    private void notifyListeners() {
        for (Runnable r : stateListeners) {
            try {
                r.run();
            } catch (Exception ignored) {
            }
        }
    }

    public boolean isSafeSystemProperty(String key) {
        return key != null && SAFE_SYSTEM_PROPERTIES.contains(key);
    }

    public boolean isOriginAllowed(String host) {
        return originHost != null && host != null && originHost.equalsIgnoreCase(host.trim());
    }

    public List<SecurityRequest.AuditEntry> getAuditLog() {
        return Collections.unmodifiableList(auditLog);
    }

    public void check(SecurityRequest request) {
        if (initialMode == SecurityMode.TRUST || sessionTrusted) {
            record(request, "TRUSTED", true);
            LOG.debug("Allowed (trusted): [{}] {} -> {} (caller={})",
                    request.category(), request.action(), request.target(), request.caller());
            return;
        }

        if (initialMode == SecurityMode.NO_TRUST) {
            record(request, "BLOCKED (--notrust)", false);
            String msg = formatBlockedMessage(request);
            abortHandler.accept(request);
            throw new SecurityViolationAbortException(request, msg);
        }

        if (allowedCategories.contains(request.category())) {
            record(request, "ALLOWED (category)", true);
            LOG.debug("Allowed (category {}): {} -> {}", request.category(), request.action(), request.target());
            return;
        }

        SecurityDecision decision;
        if (promptHandler == null) {
            decision = SecurityDecision.DENY;
        } else {
            decision = promptHandler.prompt(request);
            if (decision == null) {
                decision = SecurityDecision.DENY;
            }
        }

        switch (decision) {
            case ALLOW_ONCE -> {
                record(request, "ALLOW_ONCE", true);
                LOG.info("User allowed once: [{}] {} -> {}", request.category(), request.action(), request.target());
            }
            case ALLOW_CATEGORY -> {
                allowedCategories.add(request.category());
                record(request, "ALLOW_CATEGORY", true);
                LOG.info("User allowed category {}: {} -> {}", request.category(), request.action(), request.target());
            }
            case ALLOW_ALL -> {
                this.sessionTrusted = true;
                record(request, "ALLOW_ALL", true);
                LOG.info("User granted full session trust on: [{}] {} -> {}",
                        request.category(), request.action(), request.target());
                notifyListeners();
            }
            case ABORT_APPLET -> {
                record(request, "ABORT_APPLET", false);
                LOG.warn("User aborted applet on security prompt: [{}] {} -> {}",
                        request.category(), request.action(), request.target());
                abortHandler.accept(request);
                throw new SecurityViolationAbortException(request, formatBlockedMessage(request));
            }
            case DENY -> {
                record(request, "DENY", false);
                LOG.warn("User denied sensitive operation: [{}] {} -> {} (caller={})",
                        request.category(), request.action(), request.target(), request.caller());
                throw new SecurityException(I18n.format(
                        "security.denied.message",
                        request.category().displayName(),
                        request.action(),
                        request.target()
                ));
            }
        }
    }

    private void record(SecurityRequest request, String decision, boolean allowed) {
        auditLog.add(new SecurityRequest.AuditEntry(Instant.now(), request, decision, allowed));
    }
}
