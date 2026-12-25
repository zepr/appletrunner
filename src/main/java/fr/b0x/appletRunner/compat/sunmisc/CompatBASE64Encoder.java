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
package fr.b0x.appletRunner.compat.sunmisc;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Compatibility replacement for {@code sun.misc.BASE64Encoder} (removed in JDK 9).
 */
public class CompatBASE64Encoder {

    private static final Base64.Encoder MIME = Base64.getMimeEncoder(76, new byte[]{'\n'});

    public String encode(byte[] aBuffer) {
        return aBuffer != null ? MIME.encodeToString(aBuffer) : "";
    }

    public String encodeBuffer(byte[] aBuffer) {
        return encode(aBuffer);
    }

    public String encode(ByteBuffer aBuffer) {
        return encode(toBytes(aBuffer));
    }

    public String encodeBuffer(ByteBuffer aBuffer) {
        return encode(toBytes(aBuffer));
    }

    public void encode(byte[] aBuffer, OutputStream aStream) throws IOException {
        if (aBuffer != null && aStream != null) {
            aStream.write(encode(aBuffer).getBytes(StandardCharsets.ISO_8859_1));
        }
    }

    public void encodeBuffer(byte[] aBuffer, OutputStream aStream) throws IOException {
        encode(aBuffer, aStream);
    }

    public void encode(InputStream inStream, OutputStream outStream) throws IOException {
        if (inStream != null && outStream != null) {
            encode(inStream.readAllBytes(), outStream);
        }
    }

    public void encodeBuffer(InputStream inStream, OutputStream outStream) throws IOException {
        encode(inStream, outStream);
    }

    private static byte[] toBytes(ByteBuffer buf) {
        if (buf == null) {
            return new byte[0];
        }
        ByteBuffer dup = buf.duplicate();
        byte[] bytes = new byte[dup.remaining()];
        dup.get(bytes);
        return bytes;
    }
}
