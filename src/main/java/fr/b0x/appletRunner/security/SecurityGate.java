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

import java.util.Optional;

/**
 * Central entry point consulted by {@link SecurityInterceptor} for all instrumented applet operations.
 */
public final class SecurityGate {

    private static volatile SecurityPolicy activePolicy;
    private static final ThreadLocal<Boolean> IN_CHECK = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final StackWalker STACK_WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

    private SecurityGate() {
    }

    public static void setActivePolicy(SecurityPolicy policy) {
        activePolicy = policy;
    }

    public static SecurityPolicy getActivePolicy() {
        return activePolicy;
    }

    public static void check(SecurityCategory category, String action, String target) {
        SecurityPolicy policy = activePolicy;
        if (policy == null) {
            return;
        }
        if (Boolean.TRUE.equals(IN_CHECK.get())) {
            return;
        }
        IN_CHECK.set(Boolean.TRUE);
        try {
            String caller = resolveCaller();
            policy.check(new SecurityRequest(category, action, target != null ? target : "<none>", caller));
        } finally {
            IN_CHECK.set(Boolean.FALSE);
        }
    }

    public static boolean isOriginAllowed(String host) {
        SecurityPolicy policy = activePolicy;
        return policy != null && policy.isOriginAllowed(host);
    }

    public static boolean isSafeSystemProperty(String key) {
        SecurityPolicy policy = activePolicy;
        return policy != null && policy.isSafeSystemProperty(key);
    }

    private static String resolveCaller() {
        Optional<StackWalker.StackFrame> frame = STACK_WALKER.walk(stream -> stream
                .filter(f -> {
                    String cn = f.getClassName();
                    return !cn.startsWith("fr.b0x.appletRunner.security.")
                            && !cn.startsWith("java.")
                            && !cn.startsWith("jdk.")
                            && !cn.startsWith("sun.");
                })
                .findFirst());
        return frame.map(f -> f.getClassName() + "." + f.getMethodName() + ":" + f.getLineNumber())
                .orElse("unknown");
    }
}
