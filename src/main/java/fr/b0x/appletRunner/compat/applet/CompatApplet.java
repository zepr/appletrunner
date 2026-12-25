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
package fr.b0x.appletRunner.compat.applet;

import fr.b0x.appletRunner.compat.runtime.SampledAudioClip;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.accessibility.AccessibleState;
import javax.accessibility.AccessibleStateSet;
import java.awt.AWTEvent;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.HeadlessException;
import java.awt.Image;
import java.awt.Panel;
import java.awt.event.PaintEvent;
import java.awt.image.BufferedImage;
import java.awt.image.VolatileImage;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.Locale;

/**
 * Compatibility replacement for {@code java.applet.Applet} (removed in JDK 26, JEP 504).
 * Bytecode referencing {@code java/applet/Applet} is transparently remapped to this class
 * by {@code AppletBytecodeTransformer}.
 */
public class CompatApplet extends Panel {

    private static final long serialVersionUID = -5836846270535785031L;

    private transient CompatAppletStub stub;
    private AccessibleContext accessibleContext;
    private transient volatile boolean readyForPaint = true;

    public CompatApplet() throws HeadlessException {
        super();
    }

    /**
     * Controls whether AWT {@link PaintEvent}s are delivered to this applet.
     * {@code AppletHostFrame} disables painting until {@link #init()} completes so legacy
     * applets initializing offscreen buffers in {@code init()} cannot crash in {@code paint()}.
     */
    public void setReadyForPaint(boolean ready) {
        this.readyForPaint = ready;
    }

    public boolean isReadyForPaint() {
        return readyForPaint;
    }

    @Override
    protected void processEvent(AWTEvent e) {
        if (!readyForPaint && e instanceof PaintEvent) {
            return;
        }
        super.processEvent(e);
    }

    @Override
    public Graphics getGraphics() {
        Graphics g = super.getGraphics();
        if (g != null) {
            return g;
        }
        // Classic AWT applets often loop `paint(getGraphics())` in a background thread without null checks
        // (e.g. while minimized or headless). Keep Swing JApplet semantics untouched.
        if (!(this instanceof fr.b0x.appletRunner.compat.swing.CompatJApplet)) {
            int w = fallbackSize(true);
            int h = fallbackSize(false);
            return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB).createGraphics();
        }
        return null;
    }

    @Override
    public Image createImage(int width, int height) {
        int w = width > 0 ? width : fallbackSize(true);
        int h = height > 0 ? height : fallbackSize(false);
        Image img = super.createImage(w, h);
        if (img != null) {
            return img;
        }
        return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    }

    @Override
    public VolatileImage createVolatileImage(int width, int height) {
        int w = width > 0 ? width : fallbackSize(true);
        int h = height > 0 ? height : fallbackSize(false);
        return super.createVolatileImage(w, h);
    }

    private int fallbackSize(boolean horizontal) {
        Dimension size = getSize();
        int candidate = horizontal ? size.width : size.height;
        if (candidate > 0) {
            return candidate;
        }
        Dimension pref = getPreferredSize();
        if (pref != null) {
            candidate = horizontal ? pref.width : pref.height;
            if (candidate > 0) {
                return candidate;
            }
        }
        return 1;
    }

    public final void setStub(CompatAppletStub stub) {
        this.stub = stub;
    }

    public boolean isActive() {
        return stub != null && stub.isActive();
    }

    public URL getDocumentBase() {
        return stub != null ? stub.getDocumentBase() : null;
    }

    public URL getCodeBase() {
        return stub != null ? stub.getCodeBase() : null;
    }

    public String getParameter(String name) {
        return stub != null ? stub.getParameter(name) : null;
    }

    public CompatAppletContext getAppletContext() {
        return stub != null ? stub.getAppletContext() : null;
    }

    @SuppressWarnings("deprecation")
    @Override
    public void resize(int width, int height) {
        Dimension d = getSize();
        if (d.width != width || d.height != height) {
            super.resize(width, height);
            if (stub != null) {
                stub.appletResize(width, height);
            }
        }
    }

    @Override
    public void resize(Dimension d) {
        resize(d.width, d.height);
    }

    @Override
    public boolean isValidateRoot() {
        return true;
    }

    public void showStatus(String msg) {
        CompatAppletContext ctx = getAppletContext();
        if (ctx != null) {
            ctx.showStatus(msg);
        }
    }

    public Image getImage(URL url) {
        CompatAppletContext ctx = getAppletContext();
        return ctx != null ? ctx.getImage(url) : null;
    }

    public Image getImage(URL url, String name) {
        try {
            return getImage(resolveUrl(url, name));
        } catch (MalformedURLException e) {
            return null;
        }
    }

    public static final CompatAudioClip newAudioClip(URL url) {
        return new SampledAudioClip(url);
    }

    public CompatAudioClip getAudioClip(URL url) {
        CompatAppletContext ctx = getAppletContext();
        return ctx != null ? ctx.getAudioClip(url) : newAudioClip(url);
    }

    public CompatAudioClip getAudioClip(URL url, String name) {
        try {
            return getAudioClip(resolveUrl(url, name));
        } catch (MalformedURLException e) {
            return null;
        }
    }

    public String getAppletInfo() {
        return null;
    }

    @Override
    public Locale getLocale() {
        Locale locale = super.getLocale();
        return locale != null ? locale : Locale.getDefault();
    }

    public String[][] getParameterInfo() {
        return null;
    }

    public void play(URL url) {
        CompatAudioClip clip = getAudioClip(url);
        if (clip != null) {
            clip.play();
        }
    }

    public void play(URL url, String name) {
        CompatAudioClip clip = getAudioClip(url, name);
        if (clip != null) {
            clip.play();
        }
    }

    public void init() {
    }

    public void start() {
    }

    public void stop() {
    }

    public void destroy() {
    }

    @Override
    public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleCompatApplet();
        }
        return accessibleContext;
    }

    protected class AccessibleCompatApplet extends AccessibleAWTPanel {
        private static final long serialVersionUID = 8127374778187708896L;

        @Override
        public AccessibleRole getAccessibleRole() {
            return AccessibleRole.FRAME;
        }

        @Override
        public AccessibleStateSet getAccessibleStateSet() {
            AccessibleStateSet states = super.getAccessibleStateSet();
            states.add(AccessibleState.ACTIVE);
            return states;
        }
    }

    private static URL resolveUrl(URL base, String spec) throws MalformedURLException {
        if (base == null) {
            return URI.create(spec).toURL();
        }
        try {
            return base.toURI().resolve(spec).toURL();
        } catch (Exception e) {
            @SuppressWarnings("deprecation")
            URL fallback = new URL(base, spec);
            return fallback;
        }
    }
}
