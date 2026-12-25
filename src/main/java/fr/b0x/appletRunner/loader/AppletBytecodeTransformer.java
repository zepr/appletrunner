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

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.JSRInlinerAdapter;
import org.objectweb.asm.commons.LocalVariablesSorter;
import org.objectweb.asm.commons.SimpleRemapper;

import java.util.HashMap;
import java.util.Map;

/**
 * Transforms applet bytecode on the fly using ASM:
 * <ol>
 *     <li>Remaps removed JRE 26+ Applet API classes ({@code java.applet.*}, {@code javax.swing.JApplet},
 *     {@code java.beans.AppletInitializer}) to {@code fr.b0x.appletRunner.compat.*}.</li>
 *     <li>Instruments sensitive JDK method and constructor calls to pass through
 *     {@code fr.b0x.appletRunner.security.SecurityInterceptor} (replacing the removed {@code SecurityManager}).</li>
 * </ol>
 */
public final class AppletBytecodeTransformer {

    private static final int ASM_API = Opcodes.ASM9;
    private static final String INTERCEPTOR = "fr/b0x/appletRunner/security/SecurityInterceptor";
    private static final String LEGACY_BRIDGE = "fr/b0x/appletRunner/compat/lang/LegacyApiBridge";

    public static final Map<String, String> CLASS_REMAPPING = Map.ofEntries(
            // JEP 504 (JDK 26+): removed Applet API
            Map.entry("java/applet/Applet", "fr/b0x/appletRunner/compat/applet/CompatApplet"),
            Map.entry("java/applet/Applet$AccessibleApplet", "fr/b0x/appletRunner/compat/applet/CompatApplet$AccessibleCompatApplet"),
            Map.entry("java/applet/AppletContext", "fr/b0x/appletRunner/compat/applet/CompatAppletContext"),
            Map.entry("java/applet/AppletStub", "fr/b0x/appletRunner/compat/applet/CompatAppletStub"),
            Map.entry("java/applet/AudioClip", "fr/b0x/appletRunner/compat/applet/CompatAudioClip"),
            Map.entry("javax/swing/JApplet", "fr/b0x/appletRunner/compat/swing/CompatJApplet"),
            Map.entry("javax/swing/JApplet$AccessibleJApplet", "fr/b0x/appletRunner/compat/swing/CompatJApplet$AccessibleCompatJApplet"),
            Map.entry("java/beans/AppletInitializer", "fr/b0x/appletRunner/compat/beans/CompatAppletInitializer"),

            // Legacy JDK 1.0–16: sun.audio.*
            Map.entry("sun/audio/AudioPlayer", "fr/b0x/appletRunner/compat/sunaudio/CompatAudioPlayer"),
            Map.entry("sun/audio/AudioStream", "fr/b0x/appletRunner/compat/sunaudio/CompatAudioStream"),
            Map.entry("sun/audio/AudioData", "fr/b0x/appletRunner/compat/sunaudio/CompatAudioData"),
            Map.entry("sun/audio/AudioDataStream", "fr/b0x/appletRunner/compat/sunaudio/CompatAudioDataStream"),
            Map.entry("sun/audio/ContinuousAudioDataStream", "fr/b0x/appletRunner/compat/sunaudio/CompatContinuousAudioDataStream"),
            Map.entry("sun/audio/AudioStreamSequence", "fr/b0x/appletRunner/compat/sunaudio/CompatAudioStreamSequence"),
            Map.entry("sun/audio/NativeAudioStream", "fr/b0x/appletRunner/compat/sunaudio/CompatNativeAudioStream"),
            Map.entry("sun/audio/InvalidAudioFormatException", "fr/b0x/appletRunner/compat/sunaudio/CompatInvalidAudioFormatException"),
            Map.entry("sun/audio/AudioSecurityException", "fr/b0x/appletRunner/compat/sunaudio/CompatAudioSecurityException"),

            // Legacy JDK 1.2–8: sun.misc.BASE64*
            Map.entry("sun/misc/BASE64Encoder", "fr/b0x/appletRunner/compat/sunmisc/CompatBASE64Encoder"),
            Map.entry("sun/misc/BASE64Decoder", "fr/b0x/appletRunner/compat/sunmisc/CompatBASE64Decoder"),

            // Legacy JDK 1.2–8: com.sun.image.codec.jpeg.*
            Map.entry("com/sun/image/codec/jpeg/JPEGCodec", "fr/b0x/appletRunner/compat/jpeg/CompatJPEGCodec"),
            Map.entry("com/sun/image/codec/jpeg/JPEGImageDecoder", "fr/b0x/appletRunner/compat/jpeg/CompatJPEGImageDecoder"),
            Map.entry("com/sun/image/codec/jpeg/JPEGImageEncoder", "fr/b0x/appletRunner/compat/jpeg/CompatJPEGImageEncoder"),
            Map.entry("com/sun/image/codec/jpeg/JPEGEncodeParam", "fr/b0x/appletRunner/compat/jpeg/CompatJPEGEncodeParam"),
            Map.entry("com/sun/image/codec/jpeg/ImageFormatException", "fr/b0x/appletRunner/compat/jpeg/CompatImageFormatException"),

            // Legacy LiveConnect (removed in JDK 11): netscape.javascript.*
            Map.entry("netscape/javascript/JSObject", "fr/b0x/appletRunner/compat/js/CompatJSObject"),
            Map.entry("netscape/javascript/JSException", "fr/b0x/appletRunner/compat/js/CompatJSException"),

            // Legacy JAXB (removed in JDK 11)
            Map.entry("javax/xml/bind/DatatypeConverter", "fr/b0x/appletRunner/compat/jaxb/CompatDatatypeConverter"),

            // Removed in JDK 21
            Map.entry("java/lang/Compiler", "fr/b0x/appletRunner/compat/lang/CompatCompiler")
    );

    /**
     * Remaps a binary class name (e.g. {@code sun.audio.AudioStream}) to its compatibility
     * replacement if applicable, otherwise returns the original name.
     */
    public static String remapBinaryClassName(String binaryName) {
        if (binaryName == null) {
            return null;
        }
        String mapped = CLASS_REMAPPING.get(binaryName.replace('.', '/'));
        return mapped != null ? mapped.replace('/', '.') : binaryName;
    }

    private record CallKey(int opcode, String owner, String name, String descriptor) {
    }

    private record Redirect(String targetOwner, String targetMethod, String targetDescriptor) {
    }

    private static final Map<CallKey, Redirect> METHOD_REDIRECTS = new HashMap<>();
    private static final Map<CallKey, String> CTOR_PRECHECKS = new HashMap<>();

    static {
        // ---- Constructor Pre-Checks ----
        ctor("java/io/FileInputStream", "(Ljava/lang/String;)V", "checkFileInputStream");
        ctor("java/io/FileInputStream", "(Ljava/io/File;)V", "checkFileInputStream");
        ctor("java/io/FileInputStream", "(Ljava/io/FileDescriptor;)V", "checkFileInputStream");

        ctor("java/io/FileOutputStream", "(Ljava/lang/String;)V", "checkFileOutputStream");
        ctor("java/io/FileOutputStream", "(Ljava/lang/String;Z)V", "checkFileOutputStream");
        ctor("java/io/FileOutputStream", "(Ljava/io/File;)V", "checkFileOutputStream");
        ctor("java/io/FileOutputStream", "(Ljava/io/File;Z)V", "checkFileOutputStream");
        ctor("java/io/FileOutputStream", "(Ljava/io/FileDescriptor;)V", "checkFileOutputStream");

        ctor("java/io/FileReader", "(Ljava/lang/String;)V", "checkFileReader");
        ctor("java/io/FileReader", "(Ljava/io/File;)V", "checkFileReader");
        ctor("java/io/FileReader", "(Ljava/io/FileDescriptor;)V", "checkFileReader");
        ctor("java/io/FileReader", "(Ljava/lang/String;Ljava/nio/charset/Charset;)V", "checkFileReader");
        ctor("java/io/FileReader", "(Ljava/io/File;Ljava/nio/charset/Charset;)V", "checkFileReader");

        ctor("java/io/FileWriter", "(Ljava/lang/String;)V", "checkFileWriter");
        ctor("java/io/FileWriter", "(Ljava/lang/String;Z)V", "checkFileWriter");
        ctor("java/io/FileWriter", "(Ljava/io/File;)V", "checkFileWriter");
        ctor("java/io/FileWriter", "(Ljava/io/File;Z)V", "checkFileWriter");
        ctor("java/io/FileWriter", "(Ljava/io/FileDescriptor;)V", "checkFileWriter");
        ctor("java/io/FileWriter", "(Ljava/lang/String;Ljava/nio/charset/Charset;)V", "checkFileWriter");
        ctor("java/io/FileWriter", "(Ljava/lang/String;Ljava/nio/charset/Charset;Z)V", "checkFileWriter");
        ctor("java/io/FileWriter", "(Ljava/io/File;Ljava/nio/charset/Charset;)V", "checkFileWriter");
        ctor("java/io/FileWriter", "(Ljava/io/File;Ljava/nio/charset/Charset;Z)V", "checkFileWriter");

        ctor("java/io/RandomAccessFile", "(Ljava/lang/String;Ljava/lang/String;)V", "checkRandomAccessFile");
        ctor("java/io/RandomAccessFile", "(Ljava/io/File;Ljava/lang/String;)V", "checkRandomAccessFile");

        ctor("java/net/Socket", "(Ljava/lang/String;I)V", "checkSocket");
        ctor("java/net/Socket", "(Ljava/net/InetAddress;I)V", "checkSocket");
        ctor("java/net/Socket", "(Ljava/lang/String;ILjava/net/InetAddress;I)V", "checkSocket");
        ctor("java/net/Socket", "(Ljava/net/InetAddress;ILjava/net/InetAddress;I)V", "checkSocket");
        ctor("java/net/Socket", "(Ljava/net/Proxy;)V", "checkSocket");

        ctor("java/net/ServerSocket", "(I)V", "checkServerSocket");
        ctor("java/net/ServerSocket", "(II)V", "checkServerSocket");
        ctor("java/net/ServerSocket", "(IILjava/net/InetAddress;)V", "checkServerSocket");

        ctor("java/net/DatagramSocket", "()V", "checkDatagramSocket");
        ctor("java/net/DatagramSocket", "(I)V", "checkDatagramSocket");
        ctor("java/net/DatagramSocket", "(ILjava/net/InetAddress;)V", "checkDatagramSocket");
        ctor("java/net/DatagramSocket", "(Ljava/net/SocketAddress;)V", "checkDatagramSocket");

        ctor("java/awt/Robot", "()V", "checkRobot");
        ctor("java/awt/Robot", "(Ljava/awt/GraphicsDevice;)V", "checkRobot");

        ctor("java/net/URLClassLoader", "([Ljava/net/URL;)V", "checkUrlClassLoader");
        ctor("java/net/URLClassLoader", "([Ljava/net/URL;Ljava/lang/ClassLoader;)V", "checkUrlClassLoader");
        ctor("java/net/URLClassLoader", "([Ljava/net/URL;Ljava/lang/ClassLoader;Ljava/net/URLStreamHandlerFactory;)V", "checkUrlClassLoader");
        ctor("java/net/URLClassLoader", "(Ljava/lang/String;[Ljava/net/URL;Ljava/lang/ClassLoader;)V", "checkUrlClassLoader");
        ctor("java/net/URLClassLoader", "(Ljava/lang/String;[Ljava/net/URL;Ljava/lang/ClassLoader;Ljava/net/URLStreamHandlerFactory;)V", "checkUrlClassLoader");

        // ---- java.io.File ----
        virtual("java/io/File", "delete", "()Z", "file_delete");
        virtual("java/io/File", "deleteOnExit", "()V", "file_deleteOnExit");
        virtual("java/io/File", "createNewFile", "()Z", "file_createNewFile");
        virtual("java/io/File", "mkdir", "()Z", "file_mkdir");
        virtual("java/io/File", "mkdirs", "()Z", "file_mkdirs");
        virtual("java/io/File", "renameTo", "(Ljava/io/File;)Z", "file_renameTo");
        virtual("java/io/File", "list", "()[Ljava/lang/String;", "file_list");
        virtual("java/io/File", "list", "(Ljava/io/FilenameFilter;)[Ljava/lang/String;", "file_list");
        virtual("java/io/File", "listFiles", "()[Ljava/io/File;", "file_listFiles");
        virtual("java/io/File", "listFiles", "(Ljava/io/FilenameFilter;)[Ljava/io/File;", "file_listFiles");
        virtual("java/io/File", "listFiles", "(Ljava/io/FileFilter;)[Ljava/io/File;", "file_listFiles");
        virtual("java/io/File", "exists", "()Z", "file_exists");
        virtual("java/io/File", "canRead", "()Z", "file_canRead");
        virtual("java/io/File", "canWrite", "()Z", "file_canWrite");
        virtual("java/io/File", "length", "()J", "file_length");

        // ---- java.nio.file.Files & FileChannel ----
        staticCall("java/nio/file/Files", "readAllBytes", "(Ljava/nio/file/Path;)[B", "files_readAllBytes");
        staticCall("java/nio/file/Files", "readString", "(Ljava/nio/file/Path;)Ljava/lang/String;", "files_readString");
        staticCall("java/nio/file/Files", "readString", "(Ljava/nio/file/Path;Ljava/nio/charset/Charset;)Ljava/lang/String;", "files_readString");
        staticCall("java/nio/file/Files", "readAllLines", "(Ljava/nio/file/Path;)Ljava/util/List;", "files_readAllLines");
        staticCall("java/nio/file/Files", "readAllLines", "(Ljava/nio/file/Path;Ljava/nio/charset/Charset;)Ljava/util/List;", "files_readAllLines");
        staticCall("java/nio/file/Files", "newInputStream", "(Ljava/nio/file/Path;[Ljava/nio/file/OpenOption;)Ljava/io/InputStream;", "files_newInputStream");
        staticCall("java/nio/file/Files", "newBufferedReader", "(Ljava/nio/file/Path;)Ljava/io/BufferedReader;", "files_newBufferedReader");
        staticCall("java/nio/file/Files", "newBufferedReader", "(Ljava/nio/file/Path;Ljava/nio/charset/Charset;)Ljava/io/BufferedReader;", "files_newBufferedReader");
        staticCall("java/nio/file/Files", "write", "(Ljava/nio/file/Path;[B[Ljava/nio/file/OpenOption;)Ljava/nio/file/Path;", "files_write");
        staticCall("java/nio/file/Files", "writeString", "(Ljava/nio/file/Path;Ljava/lang/CharSequence;[Ljava/nio/file/OpenOption;)Ljava/nio/file/Path;", "files_writeString");
        staticCall("java/nio/file/Files", "writeString", "(Ljava/nio/file/Path;Ljava/lang/CharSequence;Ljava/nio/charset/Charset;[Ljava/nio/file/OpenOption;)Ljava/nio/file/Path;", "files_writeString");
        staticCall("java/nio/file/Files", "newOutputStream", "(Ljava/nio/file/Path;[Ljava/nio/file/OpenOption;)Ljava/io/OutputStream;", "files_newOutputStream");
        staticCall("java/nio/file/Files", "newBufferedWriter", "(Ljava/nio/file/Path;[Ljava/nio/file/OpenOption;)Ljava/io/BufferedWriter;", "files_newBufferedWriter");
        staticCall("java/nio/file/Files", "newBufferedWriter", "(Ljava/nio/file/Path;Ljava/nio/charset/Charset;[Ljava/nio/file/OpenOption;)Ljava/io/BufferedWriter;", "files_newBufferedWriter");
        staticCall("java/nio/file/Files", "delete", "(Ljava/nio/file/Path;)V", "files_delete");
        staticCall("java/nio/file/Files", "deleteIfExists", "(Ljava/nio/file/Path;)Z", "files_deleteIfExists");
        staticCall("java/nio/file/Files", "createFile", "(Ljava/nio/file/Path;[Ljava/nio/file/attribute/FileAttribute;)Ljava/nio/file/Path;", "files_createFile");
        staticCall("java/nio/file/Files", "createDirectory", "(Ljava/nio/file/Path;[Ljava/nio/file/attribute/FileAttribute;)Ljava/nio/file/Path;", "files_createDirectory");
        staticCall("java/nio/file/Files", "createDirectories", "(Ljava/nio/file/Path;[Ljava/nio/file/attribute/FileAttribute;)Ljava/nio/file/Path;", "files_createDirectories");
        staticCall("java/nio/file/Files", "copy", "(Ljava/nio/file/Path;Ljava/nio/file/Path;[Ljava/nio/file/CopyOption;)Ljava/nio/file/Path;", "files_copy");
        staticCall("java/nio/file/Files", "move", "(Ljava/nio/file/Path;Ljava/nio/file/Path;[Ljava/nio/file/CopyOption;)Ljava/nio/file/Path;", "files_move");
        staticCall("java/nio/file/Files", "list", "(Ljava/nio/file/Path;)Ljava/util/stream/Stream;", "files_list");
        staticCall("java/nio/file/Files", "walk", "(Ljava/nio/file/Path;[Ljava/nio/file/FileVisitOption;)Ljava/util/stream/Stream;", "files_walk");

        staticCall("java/nio/channels/FileChannel", "open", "(Ljava/nio/file/Path;[Ljava/nio/file/OpenOption;)Ljava/nio/channels/FileChannel;", "fileChannel_open");
        staticCall("java/nio/channels/FileChannel", "open", "(Ljava/nio/file/Path;Ljava/util/Set;[Ljava/nio/file/attribute/FileAttribute;)Ljava/nio/channels/FileChannel;", "fileChannel_open");

        // ---- Runtime & ProcessBuilder ----
        virtual("java/lang/Runtime", "exec", "(Ljava/lang/String;)Ljava/lang/Process;", "runtime_exec");
        virtual("java/lang/Runtime", "exec", "([Ljava/lang/String;)Ljava/lang/Process;", "runtime_exec");
        virtual("java/lang/Runtime", "exec", "(Ljava/lang/String;[Ljava/lang/String;)Ljava/lang/Process;", "runtime_exec");
        virtual("java/lang/Runtime", "exec", "([Ljava/lang/String;[Ljava/lang/String;)Ljava/lang/Process;", "runtime_exec");
        virtual("java/lang/Runtime", "exec", "(Ljava/lang/String;[Ljava/lang/String;Ljava/io/File;)Ljava/lang/Process;", "runtime_exec");
        virtual("java/lang/Runtime", "exec", "([Ljava/lang/String;[Ljava/lang/String;Ljava/io/File;)Ljava/lang/Process;", "runtime_exec");
        virtual("java/lang/Runtime", "load", "(Ljava/lang/String;)V", "runtime_load");
        virtual("java/lang/Runtime", "loadLibrary", "(Ljava/lang/String;)V", "runtime_loadLibrary");
        virtual("java/lang/Runtime", "exit", "(I)V", "runtime_exit");
        virtual("java/lang/Runtime", "halt", "(I)V", "runtime_halt");
        virtual("java/lang/ProcessBuilder", "start", "()Ljava/lang/Process;", "processBuilder_start");

        // ---- System ----
        staticCall("java/lang/System", "exit", "(I)V", "system_exit");
        staticCall("java/lang/System", "load", "(Ljava/lang/String;)V", "system_load");
        staticCall("java/lang/System", "loadLibrary", "(Ljava/lang/String;)V", "system_loadLibrary");
        staticCall("java/lang/System", "getProperty", "(Ljava/lang/String;)Ljava/lang/String;", "system_getProperty");
        staticCall("java/lang/System", "getProperty", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", "system_getProperty");
        staticCall("java/lang/System", "getProperties", "()Ljava/util/Properties;", "system_getProperties");
        staticCall("java/lang/System", "setProperty", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", "system_setProperty");
        staticCall("java/lang/System", "clearProperty", "(Ljava/lang/String;)Ljava/lang/String;", "system_clearProperty");
        staticCall("java/lang/System", "getenv", "()Ljava/util/Map;", "system_getenv");
        staticCall("java/lang/System", "getenv", "(Ljava/lang/String;)Ljava/lang/String;", "system_getenv");

        // ---- Network ----
        virtual("java/net/URL", "openConnection", "()Ljava/net/URLConnection;", "url_openConnection");
        virtual("java/net/URL", "openConnection", "(Ljava/net/Proxy;)Ljava/net/URLConnection;", "url_openConnection");
        virtual("java/net/URL", "openStream", "()Ljava/io/InputStream;", "url_openStream");
        virtual("java/net/Socket", "connect", "(Ljava/net/SocketAddress;)V", "socket_connect");
        virtual("java/net/Socket", "connect", "(Ljava/net/SocketAddress;I)V", "socket_connect");
        staticCall("java/nio/channels/SocketChannel", "open", "(Ljava/net/SocketAddress;)Ljava/nio/channels/SocketChannel;", "socketChannel_open");
        virtual("java/net/http/HttpClient", "send", "(Ljava/net/http/HttpRequest;Ljava/net/http/HttpResponse$BodyHandler;)Ljava/net/http/HttpResponse;", "httpClient_send");
        virtual("java/net/http/HttpClient", "sendAsync", "(Ljava/net/http/HttpRequest;Ljava/net/http/HttpResponse$BodyHandler;)Ljava/util/concurrent/CompletableFuture;", "httpClient_sendAsync");

        // ---- UI & Desktop ----
        virtual("java/awt/Toolkit", "getSystemClipboard", "()Ljava/awt/datatransfer/Clipboard;", "toolkit_getSystemClipboard");
        virtual("java/awt/Desktop", "browse", "(Ljava/net/URI;)V", "desktop_browse");
        virtual("java/awt/Desktop", "open", "(Ljava/io/File;)V", "desktop_open");
        virtual("java/awt/Desktop", "edit", "(Ljava/io/File;)V", "desktop_edit");
        virtual("java/awt/Desktop", "mail", "()V", "desktop_mail");
        virtual("java/awt/Desktop", "mail", "(Ljava/net/URI;)V", "desktop_mail");

        // ---- Dynamic Class.forName redirect for JRE 26+ & legacy APIs ----
        staticCall("java/lang/Class", "forName", "(Ljava/lang/String;)Ljava/lang/Class;", "class_forName");
        staticCall("java/lang/Class", "forName", "(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;", "class_forName");

        // ---- Legacy JDK 1.0–1.4 removed/throwing methods on core classes ----
        legacyVirtual("java/lang/Thread", "stop", "()V", "thread_stop");
        legacyVirtual("java/lang/Thread", "stop", "(Ljava/lang/Throwable;)V", "thread_stop");
        legacyVirtual("java/lang/Thread", "suspend", "()V", "thread_suspend");
        legacyVirtual("java/lang/Thread", "resume", "()V", "thread_resume");
        legacyVirtual("java/lang/Thread", "destroy", "()V", "thread_destroy");
        legacyVirtual("java/lang/Thread", "countStackFrames", "()I", "thread_countStackFrames");
        legacyStatic("java/lang/Runtime", "runFinalizersOnExit", "(Z)V", "runtime_runFinalizersOnExit");
        legacyStatic("java/lang/System", "runFinalizersOnExit", "(Z)V", "system_runFinalizersOnExit");
        legacyStatic("java/lang/System", "setSecurityManager", "(Ljava/lang/SecurityManager;)V", "system_setSecurityManager");

        // ---- Reflection Anti-Bypass ----
        virtual("java/lang/reflect/AccessibleObject", "setAccessible", "(Z)V", "accessibleObject_setAccessible");
        virtual("java/lang/reflect/Method", "setAccessible", "(Z)V", "accessibleObject_setAccessible");
        virtual("java/lang/reflect/Field", "setAccessible", "(Z)V", "accessibleObject_setAccessible");
        virtual("java/lang/reflect/Constructor", "setAccessible", "(Z)V", "accessibleObject_setAccessible");
        virtual("java/lang/reflect/Method", "invoke", "(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;", "method_invoke");
        virtual("java/lang/reflect/Constructor", "newInstance", "([Ljava/lang/Object;)Ljava/lang/Object;", "constructor_newInstance");
    }

    private static void ctor(String owner, String descriptor, String checkMethod) {
        CTOR_PRECHECKS.put(new CallKey(Opcodes.INVOKESPECIAL, owner, "<init>", descriptor), checkMethod);
    }

    private static void staticCall(String owner, String name, String descriptor, String targetMethod) {
        METHOD_REDIRECTS.put(new CallKey(Opcodes.INVOKESTATIC, owner, name, descriptor),
                new Redirect(INTERCEPTOR, targetMethod, descriptor));
    }

    private static void virtual(String owner, String name, String descriptor, String targetMethod) {
        String staticDesc = "(L" + owner + ";" + descriptor.substring(1);
        METHOD_REDIRECTS.put(new CallKey(Opcodes.INVOKEVIRTUAL, owner, name, descriptor),
                new Redirect(INTERCEPTOR, targetMethod, staticDesc));
    }

    private static void legacyStatic(String owner, String name, String descriptor, String targetMethod) {
        METHOD_REDIRECTS.put(new CallKey(Opcodes.INVOKESTATIC, owner, name, descriptor),
                new Redirect(LEGACY_BRIDGE, targetMethod, descriptor));
    }

    private static void legacyVirtual(String owner, String name, String descriptor, String targetMethod) {
        String staticDesc = "(L" + owner + ";" + descriptor.substring(1);
        METHOD_REDIRECTS.put(new CallKey(Opcodes.INVOKEVIRTUAL, owner, name, descriptor),
                new Redirect(LEGACY_BRIDGE, targetMethod, staticDesc));
    }

    private final ClassLoader fallbackLoader;

    public AppletBytecodeTransformer(ClassLoader fallbackLoader) {
        this.fallbackLoader = fallbackLoader != null ? fallbackLoader : AppletBytecodeTransformer.class.getClassLoader();
    }

    public byte[] transform(byte[] originalBytes) {
        ClassReader reader = new ClassReader(originalBytes);
        int majorVersion = ((originalBytes[6] & 0xFF) << 8) | (originalBytes[7] & 0xFF);
        boolean supportsFrames = majorVersion >= Opcodes.V1_6;

        int writerFlags = supportsFrames ? ClassWriter.COMPUTE_FRAMES : ClassWriter.COMPUTE_MAXS;
        ClassWriter writer = new SafeClassWriter(reader, writerFlags, fallbackLoader);

        SimpleRemapper remapper = new SimpleRemapper(ASM_API, CLASS_REMAPPING);
        ClassVisitor remappingVisitor = new ClassRemapper(writer, remapper);
        ClassVisitor securityVisitor = new SecurityClassVisitor(remappingVisitor, !supportsFrames);

        int readerFlags = supportsFrames ? ClassReader.EXPAND_FRAMES : 0;
        reader.accept(securityVisitor, readerFlags);
        return writer.toByteArray();
    }

    private static final class SecurityClassVisitor extends ClassVisitor {

        private final boolean inlineJsr;

        SecurityClassVisitor(ClassVisitor cv, boolean inlineJsr) {
            super(ASM_API, cv);
            this.inlineJsr = inlineJsr;
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
            MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
            if (mv == null) {
                return null;
            }
            boolean isInstanceMethod = (access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0;
            boolean guardPaintEntry = isInstanceMethod
                    && "(Ljava/awt/Graphics;)V".equals(descriptor)
                    && ("paint".equals(name) || "update".equals(name));
            SecurityMethodVisitor secMv = new SecurityMethodVisitor(access, descriptor, mv, guardPaintEntry);
            if (inlineJsr) {
                return new JSRInlinerAdapter(secMv, access, name, descriptor, signature, exceptions);
            }
            return secMv;
        }
    }

    private static final class SecurityMethodVisitor extends LocalVariablesSorter {

        private final boolean guardPaintEntry;

        SecurityMethodVisitor(int access, String descriptor, MethodVisitor mv, boolean guardPaintEntry) {
            super(ASM_API, access, descriptor, mv);
            this.guardPaintEntry = guardPaintEntry;
        }

        @Override
        public void visitCode() {
            super.visitCode();
            if (guardPaintEntry) {
                super.visitVarInsn(Opcodes.ALOAD, 0);
                super.visitMethodInsn(
                        Opcodes.INVOKESTATIC,
                        LEGACY_BRIDGE,
                        "shouldSkipPaint",
                        "(Ljava/lang/Object;)Z",
                        false);
                Label proceed = new Label();
                super.visitJumpInsn(Opcodes.IFEQ, proceed);
                super.visitInsn(Opcodes.RETURN);
                super.visitLabel(proceed);
            }
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
            // Handle removed RepaintManager.addDirtyRegion(Applet, int, int, int, int) in JRE 26+
            if (opcode == Opcodes.INVOKEVIRTUAL
                    && "javax/swing/RepaintManager".equals(owner)
                    && "addDirtyRegion".equals(name)
                    && "(Ljava/applet/Applet;IIII)V".equals(descriptor)) {
                super.visitMethodInsn(
                        Opcodes.INVOKESTATIC,
                        INTERCEPTOR,
                        "repaintManager_addDirtyRegion",
                        "(Ljavax/swing/RepaintManager;Ljava/applet/Applet;IIII)V",
                        false);
                return;
            }

            if (opcode == Opcodes.INVOKESPECIAL && "<init>".equals(name)) {
                String checkMethod = CTOR_PRECHECKS.get(new CallKey(opcode, owner, name, descriptor));
                if (checkMethod != null) {
                    emitConstructorPreCheck(checkMethod, descriptor);
                }
                super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                return;
            }

            Redirect redirect = METHOD_REDIRECTS.get(new CallKey(opcode, owner, name, descriptor));
            if (redirect != null) {
                super.visitMethodInsn(Opcodes.INVOKESTATIC, redirect.targetOwner(), redirect.targetMethod(),
                        redirect.targetDescriptor(), false);
                return;
            }

            super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
        }

        private void emitConstructorPreCheck(String checkMethod, String descriptor) {
            Type[] argTypes = Type.getArgumentTypes(descriptor);
            if (argTypes.length == 0) {
                super.visitMethodInsn(Opcodes.INVOKESTATIC, INTERCEPTOR, checkMethod, "()V", false);
                return;
            }
            int[] locals = new int[argTypes.length];
            for (int i = argTypes.length - 1; i >= 0; i--) {
                locals[i] = newLocal(argTypes[i]);
                super.visitVarInsn(argTypes[i].getOpcode(Opcodes.ISTORE), locals[i]);
            }
            for (int i = 0; i < argTypes.length; i++) {
                super.visitVarInsn(argTypes[i].getOpcode(Opcodes.ILOAD), locals[i]);
            }
            super.visitMethodInsn(Opcodes.INVOKESTATIC, INTERCEPTOR, checkMethod, descriptor, false);
            for (int i = 0; i < argTypes.length; i++) {
                super.visitVarInsn(argTypes[i].getOpcode(Opcodes.ILOAD), locals[i]);
            }
        }
    }

    /**
     * {@link ClassWriter} that avoids failing frame computation when referencing applet classes
     * that are not yet loaded on the application classpath.
     */
    private static final class SafeClassWriter extends ClassWriter {

        private final ClassLoader loader;

        SafeClassWriter(ClassReader reader, int flags, ClassLoader loader) {
            super(reader, flags);
            this.loader = loader;
        }

        @Override
        protected String getCommonSuperClass(String type1, String type2) {
            try {
                Class<?> c1 = Class.forName(type1.replace('/', '.'), false, loader);
                Class<?> c2 = Class.forName(type2.replace('/', '.'), false, loader);
                if (c1.isAssignableFrom(c2)) {
                    return type1;
                }
                if (c2.isAssignableFrom(c1)) {
                    return type2;
                }
                if (c1.isInterface() || c2.isInterface()) {
                    return "java/lang/Object";
                }
                do {
                    c1 = c1.getSuperclass();
                } while (c1 != null && !c1.isAssignableFrom(c2));
                return c1 != null ? c1.getName().replace('.', '/') : "java/lang/Object";
            } catch (Throwable ignored) {
                return "java/lang/Object";
            }
        }
    }
}
