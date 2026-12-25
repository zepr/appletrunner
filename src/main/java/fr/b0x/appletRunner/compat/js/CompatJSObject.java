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
package fr.b0x.appletRunner.compat.js;

import fr.b0x.appletRunner.compat.applet.CompatApplet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Compatibility stub for {@code netscape.javascript.JSObject} (LiveConnect, removed in JDK 11),
 * allowing applets that probe browser JavaScript objects to run without {@link NoClassDefFoundError}.
 */
public class CompatJSObject {

    private static final Logger LOG = LoggerFactory.getLogger(CompatJSObject.class);

    private final Map<String, Object> members = new ConcurrentHashMap<>();
    private final Map<Integer, Object> slots = new ConcurrentHashMap<>();

    protected CompatJSObject() {
    }

    public static CompatJSObject getWindow(CompatApplet applet) throws CompatJSException {
        LOG.debug("Applet requested JSObject.getWindow({}) — returning compatibility stub",
                applet != null ? applet.getClass().getName() : "null");
        return new CompatJSObject();
    }

    public Object call(String methodName, Object[] args) throws CompatJSException {
        LOG.debug("JSObject.call({}, {}) ignored in standalone runner", methodName, Arrays.toString(args));
        return null;
    }

    public Object eval(String s) throws CompatJSException {
        LOG.debug("JSObject.eval({}) ignored in standalone runner", s);
        return null;
    }

    public Object getMember(String name) throws CompatJSException {
        return name != null ? members.get(name) : null;
    }

    public void setMember(String name, Object value) throws CompatJSException {
        if (name != null) {
            if (value == null) {
                members.remove(name);
            } else {
                members.put(name, value);
            }
        }
    }

    public void removeMember(String name) throws CompatJSException {
        if (name != null) {
            members.remove(name);
        }
    }

    public Object getSlot(int index) throws CompatJSException {
        return slots.get(index);
    }

    public void setSlot(int index, Object value) throws CompatJSException {
        if (value == null) {
            slots.remove(index);
        } else {
            slots.put(index, value);
        }
    }
}
