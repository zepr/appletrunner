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

import java.awt.Desktop;
import java.awt.GraphicsDevice;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileFilter;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandlerFactory;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.channels.FileChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.Charset;
import java.nio.file.CopyOption;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * Static bridge methods invoked by ASM-instrumented applet bytecode before dangerous JDK operations execute.
 * Replaces the removed/disabled JVM {@code SecurityManager} for JRE 24/25/26+.
 */
@SuppressWarnings({"unused", "deprecation"})
public final class SecurityInterceptor {

    private SecurityInterceptor() {
    }

    // ==================== Constructor Pre-Checks ====================

    public static void checkFileInputStream(String name) {
        SecurityGate.check(SecurityCategory.FILE_READ, "new FileInputStream", name);
    }

    public static void checkFileInputStream(File file) {
        SecurityGate.check(SecurityCategory.FILE_READ, "new FileInputStream", describeFile(file));
    }

    public static void checkFileInputStream(FileDescriptor fd) {
        SecurityGate.check(SecurityCategory.FILE_READ, "new FileInputStream", String.valueOf(fd));
    }

    public static void checkFileOutputStream(String name) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileOutputStream", name);
    }

    public static void checkFileOutputStream(String name, boolean append) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileOutputStream", name + (append ? " (append)" : ""));
    }

    public static void checkFileOutputStream(File file) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileOutputStream", describeFile(file));
    }

    public static void checkFileOutputStream(File file, boolean append) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileOutputStream",
                describeFile(file) + (append ? " (append)" : ""));
    }

    public static void checkFileOutputStream(FileDescriptor fd) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileOutputStream", String.valueOf(fd));
    }

    public static void checkFileReader(String name) {
        SecurityGate.check(SecurityCategory.FILE_READ, "new FileReader", name);
    }

    public static void checkFileReader(File file) {
        SecurityGate.check(SecurityCategory.FILE_READ, "new FileReader", describeFile(file));
    }

    public static void checkFileReader(FileDescriptor fd) {
        SecurityGate.check(SecurityCategory.FILE_READ, "new FileReader", String.valueOf(fd));
    }

    public static void checkFileReader(String name, Charset cs) {
        SecurityGate.check(SecurityCategory.FILE_READ, "new FileReader", name);
    }

    public static void checkFileReader(File file, Charset cs) {
        SecurityGate.check(SecurityCategory.FILE_READ, "new FileReader", describeFile(file));
    }

    public static void checkFileWriter(String name) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileWriter", name);
    }

    public static void checkFileWriter(String name, boolean append) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileWriter", name + (append ? " (append)" : ""));
    }

    public static void checkFileWriter(File file) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileWriter", describeFile(file));
    }

    public static void checkFileWriter(File file, boolean append) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileWriter",
                describeFile(file) + (append ? " (append)" : ""));
    }

    public static void checkFileWriter(FileDescriptor fd) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileWriter", String.valueOf(fd));
    }

    public static void checkFileWriter(String name, Charset cs) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileWriter", name);
    }

    public static void checkFileWriter(String name, Charset cs, boolean append) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileWriter", name + (append ? " (append)" : ""));
    }

    public static void checkFileWriter(File file, Charset cs) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileWriter", describeFile(file));
    }

    public static void checkFileWriter(File file, Charset cs, boolean append) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "new FileWriter",
                describeFile(file) + (append ? " (append)" : ""));
    }

    public static void checkRandomAccessFile(String name, String mode) {
        SecurityCategory cat = (mode != null && mode.contains("w")) ? SecurityCategory.FILE_WRITE : SecurityCategory.FILE_READ;
        SecurityGate.check(cat, "new RandomAccessFile(" + mode + ")", name);
    }

    public static void checkRandomAccessFile(File file, String mode) {
        SecurityCategory cat = (mode != null && mode.contains("w")) ? SecurityCategory.FILE_WRITE : SecurityCategory.FILE_READ;
        SecurityGate.check(cat, "new RandomAccessFile(" + mode + ")", describeFile(file));
    }

    public static void checkSocket(String host, int port) {
        checkNetworkConnect("new Socket", host, port);
    }

    public static void checkSocket(InetAddress addr, int port) {
        checkNetworkConnect("new Socket", addr != null ? addr.getHostName() : "null", port);
    }

    public static void checkSocket(String host, int port, InetAddress localAddr, int localPort) {
        checkNetworkConnect("new Socket", host, port);
    }

    public static void checkSocket(InetAddress addr, int port, InetAddress localAddr, int localPort) {
        checkNetworkConnect("new Socket", addr != null ? addr.getHostName() : "null", port);
    }

    public static void checkSocket(Proxy proxy) {
        SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, "new Socket(Proxy)", String.valueOf(proxy));
    }

    public static void checkServerSocket(int port) {
        SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, "new ServerSocket", "listen:" + port);
    }

    public static void checkServerSocket(int port, int backlog) {
        SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, "new ServerSocket", "listen:" + port);
    }

    public static void checkServerSocket(int port, int backlog, InetAddress bindAddr) {
        SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, "new ServerSocket",
                (bindAddr != null ? bindAddr.getHostAddress() : "*") + ":" + port);
    }

    public static void checkDatagramSocket() {
        SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, "new DatagramSocket", "UDP");
    }

    public static void checkDatagramSocket(int port) {
        SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, "new DatagramSocket", "UDP:" + port);
    }

    public static void checkDatagramSocket(int port, InetAddress laddr) {
        SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, "new DatagramSocket",
                "UDP " + (laddr != null ? laddr.getHostAddress() : "*") + ":" + port);
    }

    public static void checkDatagramSocket(SocketAddress bindaddr) {
        SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, "new DatagramSocket", String.valueOf(bindaddr));
    }

    public static void checkRobot() {
        SecurityGate.check(SecurityCategory.UI_SENSITIVE, "new Robot", "Screen / Input automation");
    }

    public static void checkRobot(GraphicsDevice screen) {
        SecurityGate.check(SecurityCategory.UI_SENSITIVE, "new Robot", String.valueOf(screen));
    }

    public static void checkUrlClassLoader(URL[] urls) {
        SecurityGate.check(SecurityCategory.REFLECTION_AND_CLASSLOADER, "new URLClassLoader", Arrays.toString(urls));
    }

    public static void checkUrlClassLoader(URL[] urls, ClassLoader parent) {
        SecurityGate.check(SecurityCategory.REFLECTION_AND_CLASSLOADER, "new URLClassLoader", Arrays.toString(urls));
    }

    public static void checkUrlClassLoader(URL[] urls, ClassLoader parent, URLStreamHandlerFactory factory) {
        SecurityGate.check(SecurityCategory.REFLECTION_AND_CLASSLOADER, "new URLClassLoader", Arrays.toString(urls));
    }

    public static void checkUrlClassLoader(String name, URL[] urls, ClassLoader parent) {
        SecurityGate.check(SecurityCategory.REFLECTION_AND_CLASSLOADER, "new URLClassLoader", Arrays.toString(urls));
    }

    public static void checkUrlClassLoader(String name, URL[] urls, ClassLoader parent, URLStreamHandlerFactory factory) {
        SecurityGate.check(SecurityCategory.REFLECTION_AND_CLASSLOADER, "new URLClassLoader", Arrays.toString(urls));
    }

    // ==================== java.io.File ====================

    public static boolean file_delete(File f) {
        SecurityGate.check(SecurityCategory.FILE_DELETE, "File.delete", describeFile(f));
        return f.delete();
    }

    public static void file_deleteOnExit(File f) {
        SecurityGate.check(SecurityCategory.FILE_DELETE, "File.deleteOnExit", describeFile(f));
        f.deleteOnExit();
    }

    public static boolean file_createNewFile(File f) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "File.createNewFile", describeFile(f));
        return f.createNewFile();
    }

    public static boolean file_mkdir(File f) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "File.mkdir", describeFile(f));
        return f.mkdir();
    }

    public static boolean file_mkdirs(File f) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "File.mkdirs", describeFile(f));
        return f.mkdirs();
    }

    public static boolean file_renameTo(File f, File dest) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "File.renameTo",
                describeFile(f) + " -> " + describeFile(dest));
        return f.renameTo(dest);
    }

    public static String[] file_list(File f) {
        SecurityGate.check(SecurityCategory.FILE_READ, "File.list", describeFile(f));
        return f.list();
    }

    public static String[] file_list(File f, FilenameFilter filter) {
        SecurityGate.check(SecurityCategory.FILE_READ, "File.list", describeFile(f));
        return f.list(filter);
    }

    public static File[] file_listFiles(File f) {
        SecurityGate.check(SecurityCategory.FILE_READ, "File.listFiles", describeFile(f));
        return f.listFiles();
    }

    public static File[] file_listFiles(File f, FilenameFilter filter) {
        SecurityGate.check(SecurityCategory.FILE_READ, "File.listFiles", describeFile(f));
        return f.listFiles(filter);
    }

    public static File[] file_listFiles(File f, FileFilter filter) {
        SecurityGate.check(SecurityCategory.FILE_READ, "File.listFiles", describeFile(f));
        return f.listFiles(filter);
    }

    public static boolean file_exists(File f) {
        SecurityGate.check(SecurityCategory.FILE_READ, "File.exists", describeFile(f));
        return f.exists();
    }

    public static boolean file_canRead(File f) {
        SecurityGate.check(SecurityCategory.FILE_READ, "File.canRead", describeFile(f));
        return f.canRead();
    }

    public static boolean file_canWrite(File f) {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "File.canWrite", describeFile(f));
        return f.canWrite();
    }

    public static long file_length(File f) {
        SecurityGate.check(SecurityCategory.FILE_READ, "File.length", describeFile(f));
        return f.length();
    }

    // ==================== java.nio.file.Files & FileChannel ====================

    public static byte[] files_readAllBytes(Path path) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_READ, "Files.readAllBytes", String.valueOf(path));
        return Files.readAllBytes(path);
    }

    public static String files_readString(Path path) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_READ, "Files.readString", String.valueOf(path));
        return Files.readString(path);
    }

    public static String files_readString(Path path, Charset cs) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_READ, "Files.readString", String.valueOf(path));
        return Files.readString(path, cs);
    }

    public static List<String> files_readAllLines(Path path) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_READ, "Files.readAllLines", String.valueOf(path));
        return Files.readAllLines(path);
    }

    public static List<String> files_readAllLines(Path path, Charset cs) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_READ, "Files.readAllLines", String.valueOf(path));
        return Files.readAllLines(path, cs);
    }

    public static InputStream files_newInputStream(Path path, OpenOption... options) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_READ, "Files.newInputStream", String.valueOf(path));
        return Files.newInputStream(path, options);
    }

    public static BufferedReader files_newBufferedReader(Path path) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_READ, "Files.newBufferedReader", String.valueOf(path));
        return Files.newBufferedReader(path);
    }

    public static BufferedReader files_newBufferedReader(Path path, Charset cs) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_READ, "Files.newBufferedReader", String.valueOf(path));
        return Files.newBufferedReader(path, cs);
    }

    public static Path files_write(Path path, byte[] bytes, OpenOption... options) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "Files.write", String.valueOf(path));
        return Files.write(path, bytes, options);
    }

    public static Path files_writeString(Path path, CharSequence csq, OpenOption... options) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "Files.writeString", String.valueOf(path));
        return Files.writeString(path, csq, options);
    }

    public static Path files_writeString(Path path, CharSequence csq, Charset cs, OpenOption... options) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "Files.writeString", String.valueOf(path));
        return Files.writeString(path, csq, cs, options);
    }

    public static OutputStream files_newOutputStream(Path path, OpenOption... options) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "Files.newOutputStream", String.valueOf(path));
        return Files.newOutputStream(path, options);
    }

    public static BufferedWriter files_newBufferedWriter(Path path, OpenOption... options) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "Files.newBufferedWriter", String.valueOf(path));
        return Files.newBufferedWriter(path, options);
    }

    public static BufferedWriter files_newBufferedWriter(Path path, Charset cs, OpenOption... options) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "Files.newBufferedWriter", String.valueOf(path));
        return Files.newBufferedWriter(path, cs, options);
    }

    public static void files_delete(Path path) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_DELETE, "Files.delete", String.valueOf(path));
        Files.delete(path);
    }

    public static boolean files_deleteIfExists(Path path) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_DELETE, "Files.deleteIfExists", String.valueOf(path));
        return Files.deleteIfExists(path);
    }

    public static Path files_createFile(Path path, FileAttribute<?>... attrs) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "Files.createFile", String.valueOf(path));
        return Files.createFile(path, attrs);
    }

    public static Path files_createDirectory(Path dir, FileAttribute<?>... attrs) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "Files.createDirectory", String.valueOf(dir));
        return Files.createDirectory(dir, attrs);
    }

    public static Path files_createDirectories(Path dir, FileAttribute<?>... attrs) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "Files.createDirectories", String.valueOf(dir));
        return Files.createDirectories(dir, attrs);
    }

    public static Path files_copy(Path source, Path target, CopyOption... options) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "Files.copy", source + " -> " + target);
        return Files.copy(source, target, options);
    }

    public static Path files_move(Path source, Path target, CopyOption... options) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_WRITE, "Files.move", source + " -> " + target);
        return Files.move(source, target, options);
    }

    public static Stream<Path> files_list(Path dir) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_READ, "Files.list", String.valueOf(dir));
        return Files.list(dir);
    }

    public static Stream<Path> files_walk(Path start, FileVisitOption... options) throws IOException {
        SecurityGate.check(SecurityCategory.FILE_READ, "Files.walk", String.valueOf(start));
        return Files.walk(start, options);
    }

    public static FileChannel fileChannel_open(Path path, OpenOption... options) throws IOException {
        SecurityCategory cat = hasWriteOption(options) ? SecurityCategory.FILE_WRITE : SecurityCategory.FILE_READ;
        SecurityGate.check(cat, "FileChannel.open", String.valueOf(path));
        return FileChannel.open(path, options);
    }

    public static FileChannel fileChannel_open(Path path, Set<? extends OpenOption> options, FileAttribute<?>... attrs) throws IOException {
        boolean write = options != null && options.stream().anyMatch(SecurityInterceptor::isWriteOption);
        SecurityGate.check(write ? SecurityCategory.FILE_WRITE : SecurityCategory.FILE_READ,
                "FileChannel.open", String.valueOf(path));
        return FileChannel.open(path, options, attrs);
    }

    // ==================== Process & Native Libraries ====================

    public static Process runtime_exec(Runtime rt, String command) throws IOException {
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "Runtime.exec", command);
        return rt.exec(command);
    }

    public static Process runtime_exec(Runtime rt, String[] cmdarray) throws IOException {
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "Runtime.exec", Arrays.toString(cmdarray));
        return rt.exec(cmdarray);
    }

    public static Process runtime_exec(Runtime rt, String command, String[] envp) throws IOException {
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "Runtime.exec", command);
        return rt.exec(command, envp);
    }

    public static Process runtime_exec(Runtime rt, String[] cmdarray, String[] envp) throws IOException {
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "Runtime.exec", Arrays.toString(cmdarray));
        return rt.exec(cmdarray, envp);
    }

    public static Process runtime_exec(Runtime rt, String command, String[] envp, File dir) throws IOException {
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "Runtime.exec", command);
        return rt.exec(command, envp, dir);
    }

    public static Process runtime_exec(Runtime rt, String[] cmdarray, String[] envp, File dir) throws IOException {
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "Runtime.exec", Arrays.toString(cmdarray));
        return rt.exec(cmdarray, envp, dir);
    }

    public static Process processBuilder_start(ProcessBuilder pb) throws IOException {
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "ProcessBuilder.start", String.valueOf(pb.command()));
        return pb.start();
    }

    public static void runtime_load(Runtime rt, String filename) {
        SecurityGate.check(SecurityCategory.NATIVE_LIBRARY, "Runtime.load", filename);
        rt.load(filename);
    }

    public static void runtime_loadLibrary(Runtime rt, String libname) {
        SecurityGate.check(SecurityCategory.NATIVE_LIBRARY, "Runtime.loadLibrary", libname);
        rt.loadLibrary(libname);
    }

    public static void runtime_exit(Runtime rt, int status) {
        SecurityGate.check(SecurityCategory.JVM_CONTROL, "Runtime.exit", "status=" + status);
        rt.exit(status);
    }

    public static void runtime_halt(Runtime rt, int status) {
        SecurityGate.check(SecurityCategory.JVM_CONTROL, "Runtime.halt", "status=" + status);
        rt.halt(status);
    }

    // ==================== java.lang.System ====================

    public static void system_exit(int status) {
        SecurityGate.check(SecurityCategory.JVM_CONTROL, "System.exit", "status=" + status);
        System.exit(status);
    }

    public static void system_load(String filename) {
        SecurityGate.check(SecurityCategory.NATIVE_LIBRARY, "System.load", filename);
        System.load(filename);
    }

    public static void system_loadLibrary(String libname) {
        SecurityGate.check(SecurityCategory.NATIVE_LIBRARY, "System.loadLibrary", libname);
        System.loadLibrary(libname);
    }

    public static String system_getProperty(String key) {
        if (!SecurityGate.isSafeSystemProperty(key)) {
            SecurityGate.check(SecurityCategory.SYSTEM_PROPERTY, "System.getProperty", key);
        }
        return System.getProperty(key);
    }

    public static String system_getProperty(String key, String def) {
        if (!SecurityGate.isSafeSystemProperty(key)) {
            SecurityGate.check(SecurityCategory.SYSTEM_PROPERTY, "System.getProperty", key);
        }
        return System.getProperty(key, def);
    }

    public static Properties system_getProperties() {
        SecurityGate.check(SecurityCategory.SYSTEM_PROPERTY, "System.getProperties", "*");
        return System.getProperties();
    }

    public static String system_setProperty(String key, String value) {
        SecurityGate.check(SecurityCategory.SYSTEM_PROPERTY, "System.setProperty", key + "=" + value);
        return System.setProperty(key, value);
    }

    public static String system_clearProperty(String key) {
        SecurityGate.check(SecurityCategory.SYSTEM_PROPERTY, "System.clearProperty", key);
        return System.clearProperty(key);
    }

    public static Map<String, String> system_getenv() {
        SecurityGate.check(SecurityCategory.SYSTEM_PROPERTY, "System.getenv", "*");
        return System.getenv();
    }

    public static String system_getenv(String name) {
        SecurityGate.check(SecurityCategory.SYSTEM_PROPERTY, "System.getenv", name);
        return System.getenv(name);
    }

    // ==================== Network ====================

    public static URLConnection url_openConnection(URL url) throws IOException {
        checkUrlAccess("URL.openConnection", url);
        return url.openConnection();
    }

    public static URLConnection url_openConnection(URL url, Proxy proxy) throws IOException {
        checkUrlAccess("URL.openConnection(Proxy)", url);
        return url.openConnection(proxy);
    }

    public static InputStream url_openStream(URL url) throws IOException {
        checkUrlAccess("URL.openStream", url);
        return url.openStream();
    }

    public static void socket_connect(Socket socket, SocketAddress endpoint) throws IOException {
        checkSocketAddress("Socket.connect", endpoint);
        socket.connect(endpoint);
    }

    public static void socket_connect(Socket socket, SocketAddress endpoint, int timeout) throws IOException {
        checkSocketAddress("Socket.connect", endpoint);
        socket.connect(endpoint, timeout);
    }

    public static SocketChannel socketChannel_open(SocketAddress remote) throws IOException {
        checkSocketAddress("SocketChannel.open", remote);
        return SocketChannel.open(remote);
    }

    public static <T> HttpResponse<T> httpClient_send(
            HttpClient client, HttpRequest request, HttpResponse.BodyHandler<T> handler)
            throws IOException, InterruptedException {
        if (request != null && request.uri() != null && !SecurityGate.isOriginAllowed(request.uri().getHost())) {
            SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, "HttpClient.send", request.uri().toString());
        }
        return client.send(request, handler);
    }

    public static <T> CompletableFuture<HttpResponse<T>> httpClient_sendAsync(
            HttpClient client, HttpRequest request, HttpResponse.BodyHandler<T> handler) {
        if (request != null && request.uri() != null && !SecurityGate.isOriginAllowed(request.uri().getHost())) {
            SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, "HttpClient.sendAsync", request.uri().toString());
        }
        return client.sendAsync(request, handler);
    }

    // ==================== UI & Desktop ====================

    public static Clipboard toolkit_getSystemClipboard(Toolkit toolkit) {
        SecurityGate.check(SecurityCategory.UI_SENSITIVE, "Toolkit.getSystemClipboard", "System Clipboard");
        return toolkit.getSystemClipboard();
    }

    public static void desktop_browse(Desktop desktop, URI uri) throws IOException {
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "Desktop.browse", String.valueOf(uri));
        desktop.browse(uri);
    }

    public static void desktop_open(Desktop desktop, File file) throws IOException {
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "Desktop.open", describeFile(file));
        desktop.open(file);
    }

    public static void desktop_edit(Desktop desktop, File file) throws IOException {
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "Desktop.edit", describeFile(file));
        desktop.edit(file);
    }

    public static void desktop_mail(Desktop desktop) throws IOException {
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "Desktop.mail", "mailto:");
        desktop.mail();
    }

    public static void desktop_mail(Desktop desktop, URI mailtoURI) throws IOException {
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "Desktop.mail", String.valueOf(mailtoURI));
        desktop.mail(mailtoURI);
    }

    public static void repaintManager_addDirtyRegion(
            javax.swing.RepaintManager manager,
            fr.b0x.appletRunner.compat.applet.CompatApplet applet,
            int x, int y, int w, int h) {
        if (applet != null) {
            applet.repaint(0, x, y, w, h);
        }
    }

    // ==================== Dynamic Class.forName Redirect (JRE 26+ & Legacy APIs) ====================

    private static final StackWalker CALLER_WALKER =
            StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

    public static Class<?> class_forName(String className) throws ClassNotFoundException {
        String targetName = fr.b0x.appletRunner.loader.AppletBytecodeTransformer.remapBinaryClassName(className);
        ClassLoader callerLoader = CALLER_WALKER.walk(frames -> frames
                .map(StackWalker.StackFrame::getDeclaringClass)
                .filter(cls -> cls != SecurityInterceptor.class)
                .map(Class::getClassLoader)
                .findFirst()
                .orElse(Thread.currentThread().getContextClassLoader()));
        if (callerLoader == null) {
            callerLoader = Thread.currentThread().getContextClassLoader();
        }
        return Class.forName(targetName, true, callerLoader);
    }

    public static Class<?> class_forName(String name, boolean initialize, ClassLoader loader) throws ClassNotFoundException {
        return Class.forName(
                fr.b0x.appletRunner.loader.AppletBytecodeTransformer.remapBinaryClassName(name),
                initialize,
                loader
        );
    }

    // ==================== Reflection Anti-Bypass ====================

    public static void accessibleObject_setAccessible(AccessibleObject obj, boolean flag) {
        if (flag) {
            SecurityGate.check(SecurityCategory.REFLECTION_AND_CLASSLOADER,
                    "AccessibleObject.setAccessible", String.valueOf(obj));
        }
        obj.setAccessible(flag);
    }

    public static Object method_invoke(Method method, Object target, Object... args)
            throws IllegalAccessException, InvocationTargetException {
        if (method != null) {
            String owner = method.getDeclaringClass().getName();
            String name = method.getName();
            if (isSensitiveReflectiveTarget(owner, name)) {
                SecurityGate.check(SecurityCategory.REFLECTION_AND_CLASSLOADER,
                        "Method.invoke", owner + "." + name + "(" + Arrays.toString(args) + ")");
            }
        }
        return method.invoke(target, args);
    }

    public static <T> T constructor_newInstance(Constructor<T> ctor, Object... args)
            throws InstantiationException, IllegalAccessException, InvocationTargetException {
        if (ctor != null) {
            String owner = ctor.getDeclaringClass().getName();
            if (isSensitiveReflectiveClass(owner)) {
                SecurityGate.check(SecurityCategory.REFLECTION_AND_CLASSLOADER,
                        "Constructor.newInstance", owner + "(" + Arrays.toString(args) + ")");
            }
        }
        return ctor.newInstance(args);
    }

    // ==================== Helpers ====================

    private static void checkNetworkConnect(String action, String host, int port) {
        if (!SecurityGate.isOriginAllowed(host)) {
            SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, action, host + ":" + port);
        }
    }

    private static void checkSocketAddress(String action, SocketAddress addr) {
        if (addr instanceof InetSocketAddress isa) {
            checkNetworkConnect(action, isa.getHostString(), isa.getPort());
        } else {
            SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, action, String.valueOf(addr));
        }
    }

    private static void checkUrlAccess(String action, URL url) {
        if (url == null) {
            return;
        }
        String protocol = url.getProtocol();
        if ("file".equalsIgnoreCase(protocol)) {
            SecurityGate.check(SecurityCategory.FILE_READ, action, url.toExternalForm());
        } else if ("jar".equalsIgnoreCase(protocol)) {
            // Allow reading resources from the applet's own loaded JARs, guard arbitrary external jars
            if (!url.toExternalForm().contains("appletrunner-jars-")) {
                SecurityGate.check(SecurityCategory.FILE_READ, action, url.toExternalForm());
            }
        } else if (!SecurityGate.isOriginAllowed(url.getHost())) {
            SecurityGate.check(SecurityCategory.NETWORK_EXTERNAL, action, url.toExternalForm());
        }
    }

    private static boolean hasWriteOption(OpenOption[] options) {
        if (options == null) {
            return false;
        }
        for (OpenOption opt : options) {
            if (isWriteOption(opt)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isWriteOption(OpenOption opt) {
        return opt == StandardOpenOption.WRITE
                || opt == StandardOpenOption.APPEND
                || opt == StandardOpenOption.CREATE
                || opt == StandardOpenOption.CREATE_NEW
                || opt == StandardOpenOption.TRUNCATE_EXISTING
                || opt == StandardOpenOption.DELETE_ON_CLOSE;
    }

    private static boolean isSensitiveReflectiveTarget(String owner, String methodName) {
        if (owner.equals("java.lang.Runtime") && (methodName.equals("exec") || methodName.equals("exit")
                || methodName.equals("halt") || methodName.startsWith("load"))) {
            return true;
        }
        if (owner.equals("java.lang.ProcessBuilder") && methodName.startsWith("start")) {
            return true;
        }
        if (owner.equals("java.lang.System") && (methodName.equals("exit") || methodName.startsWith("load")
                || methodName.equals("getenv") || methodName.contains("Propert"))) {
            return true;
        }
        if (owner.equals("java.nio.file.Files") || owner.equals("java.io.File")
                || owner.equals("java.awt.Desktop") || owner.equals("java.awt.Robot")
                || owner.equals("java.net.URL") || owner.equals("java.net.Socket")) {
            return true;
        }
        return owner.startsWith("fr.b0x.appletRunner.security.");
    }

    private static boolean isSensitiveReflectiveClass(String owner) {
        return owner.equals("java.io.FileInputStream")
                || owner.equals("java.io.FileOutputStream")
                || owner.equals("java.io.FileReader")
                || owner.equals("java.io.FileWriter")
                || owner.equals("java.io.RandomAccessFile")
                || owner.equals("java.net.Socket")
                || owner.equals("java.net.ServerSocket")
                || owner.equals("java.net.DatagramSocket")
                || owner.equals("java.awt.Robot")
                || owner.equals("java.net.URLClassLoader")
                || owner.equals("java.lang.ProcessBuilder");
    }

    private static String describeFile(File file) {
        return file != null ? file.getPath() : "null";
    }
}
