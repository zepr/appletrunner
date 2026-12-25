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

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Iterator;

/**
 * Compatibility replacement for {@code com.sun.image.codec.jpeg.JPEGCodec} (removed in JDK 9),
 * backed by standard {@link ImageIO}.
 */
public final class CompatJPEGCodec {

    private CompatJPEGCodec() {
    }

    public static CompatJPEGImageDecoder createJPEGDecoder(InputStream src) {
        return new CompatJPEGImageDecoder() {
            @Override
            public BufferedImage decodeAsBufferedImage() throws IOException {
                BufferedImage img = ImageIO.read(src);
                if (img == null) {
                    throw new CompatImageFormatException("Unable to decode JPEG stream");
                }
                return img;
            }

            @Override
            public Raster decodeAsRaster() throws IOException {
                return decodeAsBufferedImage().getData();
            }

            @Override
            public InputStream getInputStream() {
                return src;
            }
        };
    }

    public static CompatJPEGImageEncoder createJPEGEncoder(OutputStream dest) {
        return createJPEGEncoder(dest, new DefaultParam());
    }

    public static CompatJPEGImageEncoder createJPEGEncoder(OutputStream dest, CompatJPEGEncodeParam jep) {
        return new CompatJPEGImageEncoder() {
            private CompatJPEGEncodeParam param = jep != null ? jep : new DefaultParam();

            @Override
            public void encode(BufferedImage bi) throws IOException {
                encode(bi, this.param);
            }

            @Override
            public void encode(BufferedImage bi, CompatJPEGEncodeParam p) throws IOException {
                float q = p != null ? p.getQuality() : 0.75f;
                Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
                if (!writers.hasNext()) {
                    ImageIO.write(bi, "jpeg", dest);
                    return;
                }
                ImageWriter writer = writers.next();
                try (ImageOutputStream ios = ImageIO.createImageOutputStream(dest)) {
                    writer.setOutput(ios);
                    ImageWriteParam iwp = writer.getDefaultWriteParam();
                    if (iwp.canWriteCompressed()) {
                        iwp.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                        iwp.setCompressionQuality(Math.max(0f, Math.min(1f, q)));
                    }
                    writer.write(null, new IIOImage(bi, null, null), iwp);
                } finally {
                    writer.dispose();
                }
            }

            @Override
            public CompatJPEGEncodeParam getDefaultJPEGEncodeParam(BufferedImage bi) {
                return new DefaultParam();
            }

            @Override
            public void setJPEGEncodeParam(CompatJPEGEncodeParam p) {
                if (p != null) {
                    this.param = p;
                }
            }

            @Override
            public CompatJPEGEncodeParam getJPEGEncodeParam() {
                return this.param;
            }

            @Override
            public OutputStream getOutputStream() {
                return dest;
            }
        };
    }

    public static CompatJPEGEncodeParam getDefaultJPEGEncodeParam(BufferedImage bi) {
        return new DefaultParam();
    }

    private static final class DefaultParam implements CompatJPEGEncodeParam {
        private float quality = 0.75f;

        @Override
        public float getQuality() {
            return quality;
        }

        @Override
        public void setQuality(float quality, boolean forceBaseline) {
            this.quality = quality;
        }
    }
}
