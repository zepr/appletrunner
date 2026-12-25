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
package fr.b0x.appletRunner.compat.lang;

import fr.b0x.appletRunner.compat.applet.CompatApplet;
import fr.b0x.appletRunner.security.SecurityCategory;
import fr.b0x.appletRunner.security.SecurityGate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Safe runtime bridge for removed or throwing legacy JDK 1.0–1.4 methods on core JDK classes
 * ({@code Thread.stop/suspend/resume/destroy/countStackFrames}, {@code runFinalizersOnExit},
 * {@code System.setSecurityManager}).
 */
public final class LegacyApiBridge {

    private static final Logger LOG = LoggerFactory.getLogger(LegacyApiBridge.class);

    private LegacyApiBridge() {
    }

    public static void thread_stop(Thread thread) {
        if (thread != null) {
            LOG.debug("Remapped deprecated Thread.stop() on '{}' to Thread.interrupt()", thread.getName());
            thread.interrupt();
        }
    }

    public static void thread_stop(Thread thread, Throwable obj) {
        if (thread != null) {
            LOG.debug("Remapped deprecated Thread.stop(Throwable) on '{}' to Thread.interrupt()", thread.getName());
            thread.interrupt();
        }
    }

    public static void thread_suspend(Thread thread) {
        if (thread != null) {
            LOG.debug("Ignored deprecated Thread.suspend() on '{}' (unsupported on modern JDK)", thread.getName());
        }
    }

    public static void thread_resume(Thread thread) {
        if (thread != null) {
            LOG.debug("Ignored deprecated Thread.resume() on '{}' (unsupported on modern JDK)", thread.getName());
        }
    }

    public static void thread_destroy(Thread thread) {
        if (thread != null) {
            LOG.debug("Remapped removed Thread.destroy() on '{}' to Thread.interrupt()", thread.getName());
            thread.interrupt();
        }
    }

    public static int thread_countStackFrames(Thread thread) {
        return thread != null ? thread.getStackTrace().length : 0;
    }

    public static void runtime_runFinalizersOnExit(boolean value) {
        LOG.debug("Ignored removed Runtime.runFinalizersOnExit({})", value);
    }

    public static void system_runFinalizersOnExit(boolean value) {
        LOG.debug("Ignored removed System.runFinalizersOnExit({})", value);
    }

    @SuppressWarnings("removal")
    public static void system_setSecurityManager(SecurityManager sm) {
        SecurityGate.check(SecurityCategory.JVM_CONTROL, "System.setSecurityManager", String.valueOf(sm));
        LOG.warn("Ignored System.setSecurityManager(...) (disabled since JDK 24, JEP 486)");
    }

    /**
     * Guard injected at the start of overridden {@code paint(Graphics)} and {@code update(Graphics)}
     * methods so synchronous native peer repaints (e.g. X11 {@code XPanelPeer.setBackground} inside
     * {@code init()}) cannot execute before {@code init()} finishes.
     */
    public static boolean shouldSkipPaint(Object component) {
        return component instanceof CompatApplet applet && !applet.isReadyForPaint();
    }
}
