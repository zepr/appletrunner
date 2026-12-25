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

import java.awt.Image;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Enumeration;
import java.util.Iterator;

/**
 * Compatibility replacement for {@code java.applet.AppletContext} (removed in JDK 26, JEP 504).
 */
public interface CompatAppletContext {
    CompatAudioClip getAudioClip(URL url);

    Image getImage(URL url);

    CompatApplet getApplet(String name);

    Enumeration<CompatApplet> getApplets();

    void showDocument(URL url);

    void showDocument(URL url, String target);

    void showStatus(String status);

    void setStream(String key, InputStream stream) throws IOException;

    InputStream getStream(String key);

    Iterator<String> getStreamKeys();
}
