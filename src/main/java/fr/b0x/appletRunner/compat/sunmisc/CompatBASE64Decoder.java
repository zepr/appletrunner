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
 * Compatibility replacement for {@code sun.misc.BASE64Decoder} (removed in JDK 9).
 */
public class CompatBASE64Decoder {

    private static final Base64.Decoder MIME = Base64.getMimeDecoder();

    public byte[] decodeBuffer(String inputString) throws IOException {
        if (inputString == null) {
            return new byte[0];
        }
        try {
            return MIME.decode(inputString.trim());
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid Base64 input: " + e.getMessage(), e);
        }
    }

    public byte[] decodeBuffer(InputStream in) throws IOException {
        if (in == null) {
            return new byte[0];
        }
        return decodeBuffer(new String(in.readAllBytes(), StandardCharsets.ISO_8859_1));
    }

    public void decodeBuffer(InputStream aStream, OutputStream bStream) throws IOException {
        if (aStream != null && bStream != null) {
            bStream.write(decodeBuffer(aStream));
        }
    }

    public ByteBuffer decodeBufferToByteBuffer(String inputString) throws IOException {
        return ByteBuffer.wrap(decodeBuffer(inputString));
    }

    public ByteBuffer decodeBufferToByteBuffer(InputStream in) throws IOException {
        return ByteBuffer.wrap(decodeBuffer(in));
    }
}
