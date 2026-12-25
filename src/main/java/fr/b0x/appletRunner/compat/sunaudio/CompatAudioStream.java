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
package fr.b0x.appletRunner.compat.sunaudio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Compatibility replacement for {@code sun.audio.AudioStream} (legacy JDK 1.0–16 audio API).
 * Buffers the underlying audio stream so it can be both played by {@link CompatAudioPlayer}
 * and converted into {@link CompatAudioData} via {@link #getData()}.
 */
public class CompatAudioStream extends FilterInputStream {

    private final byte[] rawBytes;
    private AudioFormat detectedFormat;
    private byte[] audioPayload;

    public CompatAudioStream(InputStream in) throws IOException {
        super(in != null ? in : new ByteArrayInputStream(new byte[0]));
        this.rawBytes = in != null ? in.readAllBytes() : new byte[0];
        this.in = new ByteArrayInputStream(this.rawBytes);
        parseHeader();
    }

    private void parseHeader() {
        try (AudioInputStream ais = AudioSystem.getAudioInputStream(new ByteArrayInputStream(rawBytes))) {
            this.detectedFormat = ais.getFormat();
            this.audioPayload = ais.readAllBytes();
        } catch (Exception e) {
            // Fall back to raw ULAW payload if the input was headerless
            this.detectedFormat = new AudioFormat(AudioFormat.Encoding.ULAW, 8000f, 8, 1, 1, 8000f, true);
            this.audioPayload = rawBytes;
        }
    }

    public CompatAudioData getData() throws IOException {
        return new CompatAudioData(detectedFormat, audioPayload);
    }

    public int getLength() {
        return audioPayload != null ? audioPayload.length : rawBytes.length;
    }

    byte[] getRawBytes() {
        return rawBytes;
    }

    AudioFormat getDetectedFormat() {
        return detectedFormat;
    }

    byte[] getAudioPayload() {
        return audioPayload;
    }
}
