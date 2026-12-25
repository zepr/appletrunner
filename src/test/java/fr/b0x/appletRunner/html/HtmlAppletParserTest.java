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
package fr.b0x.appletRunner.html;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.URL;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HtmlAppletParserTest {

    private final HtmlAppletParser parser = new HtmlAppletParser();

    @Test
    void parsesClassicAppletTagWithParamsAndUnquotedAttributes() throws Exception {
        String html = """
                <html>
                <body>
                <!-- <applet code="Ignored.class" width=100 height=100></applet> -->
                <APPLET CODE="com/example/DemoApplet.class" CODEBASE="classes" ARCHIVE="app.jar, lib/helper.jar"
                        WIDTH=640 HEIGHT="480px" NAME="demo1">
                    <PARAM NAME="greeting" VALUE="Hello &amp; Welcome &quot;World&quot;">
                    <param name=color value='#336699'/>
                </APPLET>
                </body>
                </html>
                """;
        URL docBase = URI.create("https://example.org/app/index.html").toURL();
        List<AppletDescriptor> list = parser.parse(html, docBase);

        assertEquals(1, list.size());
        AppletDescriptor a = list.get(0);
        assertEquals("com.example.DemoApplet", a.code());
        assertEquals("demo1", a.name());
        assertEquals(640, a.width());
        assertEquals(480, a.height());
        assertTrue(a.hasValidDimensions());
        assertEquals("https://example.org/app/classes/", a.codeBase().toExternalForm());
        assertEquals(2, a.archives().size());
        assertEquals("https://example.org/app/classes/app.jar", a.archives().get(0).toExternalForm());
        assertEquals("https://example.org/app/classes/lib/helper.jar", a.archives().get(1).toExternalForm());
        assertEquals("Hello & Welcome \"World\"", a.parameters().get("greeting"));
        assertEquals("#336699", a.parameters().get("color"));
    }

    @Test
    void handlesMissingAndPercentageDimensions() throws Exception {
        String html = """
                <applet code="NoSizeApplet.class" width="100%" height="auto"></applet>
                """;
        URL docBase = URI.create("file:///tmp/page.html").toURL();
        List<AppletDescriptor> list = parser.parse(html, docBase);

        assertEquals(1, list.size());
        assertNull(list.get(0).width());
        assertNull(list.get(0).height());
        assertFalse(list.get(0).hasValidDimensions());
    }

    @Test
    void parsesObjectTagWithNestedFallbackEmbedWithoutDuplication() throws Exception {
        String html = """
                <object classid="clsid:8AD9C840-044E-11D1-B3E9-00805F499D93"
                        width="500" height="300"
                        codebase="http://java.sun.com/update/1.6.0/jinstall.cab">
                    <param name="code" value="org.legacy.LegacyApplet.class">
                    <param name="archive" value="legacy.jar">
                    <param name="mode" value="fast">
                    <embed type="application/x-java-applet" code="org.legacy.LegacyApplet.class"
                           archive="legacy.jar" width="500" height="300">
                </object>
                """;
        URL docBase = URI.create("http://localhost:8080/legacy/test.html").toURL();
        List<AppletDescriptor> list = parser.parse(html, docBase);

        assertEquals(1, list.size());
        AppletDescriptor a = list.get(0);
        assertEquals("org.legacy.LegacyApplet", a.code());
        assertEquals(500, a.width());
        assertEquals(300, a.height());
        assertEquals("http://localhost:8080/legacy/", a.codeBase().toExternalForm());
        assertEquals(1, a.archives().size());
        assertEquals("http://localhost:8080/legacy/legacy.jar", a.archives().get(0).toExternalForm());
        assertEquals("fast", a.parameters().get("mode"));
    }

    @Test
    void parsesStandaloneEmbedAndMultipleApplets() throws Exception {
        String html = """
                <applet code="FirstApplet" width="300" height="200"></applet>
                <embed type="application/x-java-applet;version=1.8"
                       code="SecondApplet.class" archive="two.jar"
                       width="400" height="300" customKey="customVal">
                """;
        URL docBase = URI.create("http://localhost/multi.html").toURL();
        List<AppletDescriptor> list = parser.parse(html, docBase);

        assertEquals(2, list.size());
        assertEquals("FirstApplet", list.get(0).code());
        assertEquals("SecondApplet", list.get(1).code());
        assertEquals("customVal", list.get(1).parameters().get("customkey"));
    }
}
