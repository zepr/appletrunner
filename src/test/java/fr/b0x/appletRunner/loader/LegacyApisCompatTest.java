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
package fr.b0x.appletRunner.loader;

import fr.b0x.appletRunner.compat.applet.CompatApplet;
import fr.b0x.appletRunner.security.SecurityGate;
import fr.b0x.appletRunner.security.SecurityMode;
import fr.b0x.appletRunner.security.SecurityPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Generates real legacy bytecode referencing removed JDK 1.0–25 APIs
 * ({@code sun.audio.*}, {@code sun.misc.BASE64*}, {@code com.sun.image.codec.jpeg.*},
 * {@code netscape.javascript.JSObject}, {@code javax.xml.bind.DatatypeConverter},
 * {@code java.lang.Compiler}, {@code Thread.stop/suspend/resume/destroy}) and verifies
 * seamless execution through {@link AppletClassLoader}.
 */
class LegacyApisCompatTest {

    @AfterEach
    void cleanup() {
        SecurityGate.setActivePolicy(null);
    }

    @Test
    void runsAppletUsingSunAudioBase64JpegJsObjectDatatypeConverterCompilerAndThreadStop(@TempDir Path tempDir) throws Exception {
        byte[] classBytes = synthesizeLegacyAppletClass();
        Path classFile = tempDir.resolve("legacy/AllLegacyApisApplet.class");
        Files.createDirectories(classFile.getParent());
        Files.write(classFile, classBytes);

        SecurityGate.setActivePolicy(new SecurityPolicy(SecurityMode.TRUST, null, null, null));

        try (AppletClassLoader loader = new AppletClassLoader(tempDir.toUri().toURL(), List.of())) {
            Class<?> cls = loader.loadClass("legacy.AllLegacyApisApplet");
            CompatApplet applet = (CompatApplet) cls.getDeclaredConstructor().newInstance();

            // Execute init() which exercises every legacy API
            applet.init();

            assertEquals("Hello Legacy!", cls.getField("base64RoundTrip").get(applet));
            assertEquals("CAFE", cls.getField("hexRoundTrip").get(applet));
            assertEquals(Boolean.TRUE, cls.getField("sunAudioOk").get(applet));
            assertEquals(Boolean.TRUE, cls.getField("jpegRoundTripOk").get(applet));
            assertEquals(Boolean.TRUE, cls.getField("jsObjectOk").get(applet));
            assertEquals(Boolean.TRUE, cls.getField("threadStopOk").get(applet));
            assertEquals(Boolean.TRUE, cls.getField("compilerOk").get(applet));
        }
    }

    /**
     * Synthesizes a valid Java 8 class {@code legacy.AllLegacyApisApplet extends java.applet.Applet}
     * directly invoking removed JDK 1.0–25 APIs (which can no longer be compiled with modern javac).
     */
    private static byte[] synthesizeLegacyAppletClass() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "legacy/AllLegacyApisApplet", null, "java/applet/Applet", null);

        cw.visitField(Opcodes.ACC_PUBLIC, "base64RoundTrip", "Ljava/lang/String;", null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC, "hexRoundTrip", "Ljava/lang/String;", null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC, "sunAudioOk", "Z", null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC, "jpegRoundTripOk", "Z", null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC, "jsObjectOk", "Z", null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC, "threadStopOk", "Z", null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC, "compilerOk", "Z", null, null).visitEnd();

        // Default constructor
        MethodVisitor ctor = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/applet/Applet", "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(0, 0);
        ctor.visitEnd();

        // init() method exercising all legacy APIs
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "init", "()V", null, null);
        mv.visitCode();

        // 1. sun.audio.AudioStream + AudioData + ContinuousAudioDataStream + AudioPlayer.player.start/stop
        // AudioStream as = new AudioStream(new ByteArrayInputStream(new byte[]{0, 1, 2, 3}));
        mv.visitTypeInsn(Opcodes.NEW, "sun/audio/AudioStream");
        mv.visitInsn(Opcodes.DUP);
        mv.visitTypeInsn(Opcodes.NEW, "java/io/ByteArrayInputStream");
        mv.visitInsn(Opcodes.DUP);
        mv.visitInsn(Opcodes.ICONST_4);
        mv.visitIntInsn(Opcodes.NEWARRAY, Opcodes.T_BYTE);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/io/ByteArrayInputStream", "<init>", "([B)V", false);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "sun/audio/AudioStream", "<init>", "(Ljava/io/InputStream;)V", false);
        mv.visitVarInsn(Opcodes.ASTORE, 1);

        // AudioData ad = as.getData();
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "sun/audio/AudioStream", "getData", "()Lsun/audio/AudioData;", false);
        mv.visitVarInsn(Opcodes.ASTORE, 2);

        // ContinuousAudioDataStream cads = new ContinuousAudioDataStream(ad);
        mv.visitTypeInsn(Opcodes.NEW, "sun/audio/ContinuousAudioDataStream");
        mv.visitInsn(Opcodes.DUP);
        mv.visitVarInsn(Opcodes.ALOAD, 2);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "sun/audio/ContinuousAudioDataStream", "<init>", "(Lsun/audio/AudioData;)V", false);
        mv.visitVarInsn(Opcodes.ASTORE, 3);

        // AudioPlayer.player.start(cads); AudioPlayer.player.stop(cads);
        mv.visitFieldInsn(Opcodes.GETSTATIC, "sun/audio/AudioPlayer", "player", "Lsun/audio/AudioPlayer;");
        mv.visitVarInsn(Opcodes.ALOAD, 3);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "sun/audio/AudioPlayer", "start", "(Ljava/io/InputStream;)V", false);
        mv.visitFieldInsn(Opcodes.GETSTATIC, "sun/audio/AudioPlayer", "player", "Lsun/audio/AudioPlayer;");
        mv.visitVarInsn(Opcodes.ALOAD, 3);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "sun/audio/AudioPlayer", "stop", "(Ljava/io/InputStream;)V", false);

        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitFieldInsn(Opcodes.PUTFIELD, "legacy/AllLegacyApisApplet", "sunAudioOk", "Z");

        // 2. sun.misc.BASE64Encoder & BASE64Decoder round-trip
        mv.visitTypeInsn(Opcodes.NEW, "sun/misc/BASE64Encoder");
        mv.visitInsn(Opcodes.DUP);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "sun/misc/BASE64Encoder", "<init>", "()V", false);
        mv.visitLdcInsn("Hello Legacy!");
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "getBytes", "()[B", false);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "sun/misc/BASE64Encoder", "encode", "([B)Ljava/lang/String;", false);
        mv.visitVarInsn(Opcodes.ASTORE, 4);

        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitTypeInsn(Opcodes.NEW, "java/lang/String");
        mv.visitInsn(Opcodes.DUP);
        mv.visitTypeInsn(Opcodes.NEW, "sun/misc/BASE64Decoder");
        mv.visitInsn(Opcodes.DUP);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "sun/misc/BASE64Decoder", "<init>", "()V", false);
        mv.visitVarInsn(Opcodes.ALOAD, 4);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "sun/misc/BASE64Decoder", "decodeBuffer", "(Ljava/lang/String;)[B", false);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/String", "<init>", "([B)V", false);
        mv.visitFieldInsn(Opcodes.PUTFIELD, "legacy/AllLegacyApisApplet", "base64RoundTrip", "Ljava/lang/String;");

        // 3. javax.xml.bind.DatatypeConverter
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitLdcInsn("cafe");
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "javax/xml/bind/DatatypeConverter", "parseHexBinary", "(Ljava/lang/String;)[B", false);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "javax/xml/bind/DatatypeConverter", "printHexBinary", "([B)Ljava/lang/String;", false);
        mv.visitFieldInsn(Opcodes.PUTFIELD, "legacy/AllLegacyApisApplet", "hexRoundTrip", "Ljava/lang/String;");

        // 4. com.sun.image.codec.jpeg.JPEGCodec encode + decode round-trip
        mv.visitTypeInsn(Opcodes.NEW, "java/awt/image/BufferedImage");
        mv.visitInsn(Opcodes.DUP);
        mv.visitIntInsn(Opcodes.BIPUSH, 8);
        mv.visitIntInsn(Opcodes.BIPUSH, 8);
        mv.visitInsn(Opcodes.ICONST_1); // TYPE_INT_RGB
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/awt/image/BufferedImage", "<init>", "(III)V", false);
        mv.visitVarInsn(Opcodes.ASTORE, 5);

        mv.visitTypeInsn(Opcodes.NEW, "java/io/ByteArrayOutputStream");
        mv.visitInsn(Opcodes.DUP);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/io/ByteArrayOutputStream", "<init>", "()V", false);
        mv.visitVarInsn(Opcodes.ASTORE, 6);

        mv.visitVarInsn(Opcodes.ALOAD, 6);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "com/sun/image/codec/jpeg/JPEGCodec", "createJPEGEncoder",
                "(Ljava/io/OutputStream;)Lcom/sun/image/codec/jpeg/JPEGImageEncoder;", false);
        mv.visitVarInsn(Opcodes.ALOAD, 5);
        mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "com/sun/image/codec/jpeg/JPEGImageEncoder", "encode",
                "(Ljava/awt/image/BufferedImage;)V", true);

        mv.visitTypeInsn(Opcodes.NEW, "java/io/ByteArrayInputStream");
        mv.visitInsn(Opcodes.DUP);
        mv.visitVarInsn(Opcodes.ALOAD, 6);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/io/ByteArrayOutputStream", "toByteArray", "()[B", false);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/io/ByteArrayInputStream", "<init>", "([B)V", false);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "com/sun/image/codec/jpeg/JPEGCodec", "createJPEGDecoder",
                "(Ljava/io/InputStream;)Lcom/sun/image/codec/jpeg/JPEGImageDecoder;", false);
        mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "com/sun/image/codec/jpeg/JPEGImageDecoder", "decodeAsBufferedImage",
                "()Ljava/awt/image/BufferedImage;", true);
        mv.visitInsn(Opcodes.POP);

        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitFieldInsn(Opcodes.PUTFIELD, "legacy/AllLegacyApisApplet", "jpegRoundTripOk", "Z");

        // 5. netscape.javascript.JSObject.getWindow(this)
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "netscape/javascript/JSObject", "getWindow",
                "(Ljava/applet/Applet;)Lnetscape/javascript/JSObject;", false);
        mv.visitLdcInsn("prop");
        mv.visitLdcInsn("val");
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "netscape/javascript/JSObject", "setMember",
                "(Ljava/lang/String;Ljava/lang/Object;)V", false);

        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitFieldInsn(Opcodes.PUTFIELD, "legacy/AllLegacyApisApplet", "jsObjectOk", "Z");

        // 6. Thread.stop(), suspend(), resume(), destroy() on a worker thread (must not throw UnsupportedOperationException!)
        mv.visitTypeInsn(Opcodes.NEW, "java/lang/Thread");
        mv.visitInsn(Opcodes.DUP);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Thread", "<init>", "()V", false);
        mv.visitVarInsn(Opcodes.ASTORE, 7);

        mv.visitVarInsn(Opcodes.ALOAD, 7);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Thread", "suspend", "()V", false);
        mv.visitVarInsn(Opcodes.ALOAD, 7);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Thread", "resume", "()V", false);
        mv.visitVarInsn(Opcodes.ALOAD, 7);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Thread", "stop", "()V", false);
        mv.visitVarInsn(Opcodes.ALOAD, 7);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Thread", "destroy", "()V", false);
        mv.visitInsn(Opcodes.ICONST_0);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Runtime", "runFinalizersOnExit", "(Z)V", false);

        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitFieldInsn(Opcodes.PUTFIELD, "legacy/AllLegacyApisApplet", "threadStopOk", "Z");

        // 7. java.lang.Compiler.disable()
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Compiler", "disable", "()V", false);
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitFieldInsn(Opcodes.PUTFIELD, "legacy/AllLegacyApisApplet", "compilerOk", "Z");

        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }
}
