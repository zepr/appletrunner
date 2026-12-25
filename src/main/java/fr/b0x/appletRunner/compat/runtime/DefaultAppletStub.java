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
package fr.b0x.appletRunner.compat.runtime;

import fr.b0x.appletRunner.compat.applet.CompatAppletContext;
import fr.b0x.appletRunner.compat.applet.CompatAppletStub;

import java.net.URL;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Default {@link CompatAppletStub} implementation providing documentBase, codeBase,
 * case-insensitive parameters, active state, and resize callbacks.
 */
public class DefaultAppletStub implements CompatAppletStub {

    private final URL documentBase;
    private final URL codeBase;
    private final Map<String, String> parameters = new ConcurrentHashMap<>();
    private final CompatAppletContext context;
    private final BiConsumer<Integer, Integer> resizeHandler;
    private volatile boolean active;

    public DefaultAppletStub(
            URL documentBase,
            URL codeBase,
            Map<String, String> parameters,
            CompatAppletContext context,
            BiConsumer<Integer, Integer> resizeHandler) {
        this.documentBase = documentBase;
        this.codeBase = codeBase;
        if (parameters != null) {
            parameters.forEach((k, v) -> {
                if (k != null && v != null) {
                    this.parameters.put(k.toLowerCase(Locale.ROOT), v);
                }
            });
        }
        this.context = context;
        this.resizeHandler = resizeHandler;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    @Override
    public boolean isActive() {
        return active;
    }

    @Override
    public URL getDocumentBase() {
        return documentBase;
    }

    @Override
    public URL getCodeBase() {
        return codeBase;
    }

    @Override
    public String getParameter(String name) {
        if (name == null) {
            return null;
        }
        return parameters.get(name.toLowerCase(Locale.ROOT));
    }

    @Override
    public CompatAppletContext getAppletContext() {
        return context;
    }

    @Override
    public void appletResize(int width, int height) {
        if (resizeHandler != null) {
            resizeHandler.accept(width, height);
        }
    }
}
