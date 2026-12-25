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
package fr.b0x.appletRunner.compat.jpeg;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Compatibility replacement for {@code com.sun.image.codec.jpeg.JPEGImageEncoder}.
 */
public interface CompatJPEGImageEncoder {
    void encode(BufferedImage bi) throws IOException, CompatImageFormatException;

    void encode(BufferedImage bi, CompatJPEGEncodeParam jep) throws IOException, CompatImageFormatException;

    CompatJPEGEncodeParam getDefaultJPEGEncodeParam(BufferedImage bi);

    void setJPEGEncodeParam(CompatJPEGEncodeParam jep);

    CompatJPEGEncodeParam getJPEGEncodeParam();

    OutputStream getOutputStream();
}
