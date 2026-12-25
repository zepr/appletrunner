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

/**
 * Compatibility replacement for {@code sun.audio.AudioData} (legacy JDK 1.0–16 audio API).
 */
public class CompatAudioData {

    private static final AudioFormat DEFAULT_ULAW_FORMAT =
            new AudioFormat(AudioFormat.Encoding.ULAW, 8000f, 8, 1, 1, 8000f, true);

    public final AudioFormat format;
    public final byte[] buffer;

    public CompatAudioData(byte[] buffer) {
        this(DEFAULT_ULAW_FORMAT, buffer);
    }

    public CompatAudioData(AudioFormat format, byte[] buffer) {
        this.format = format != null ? format : DEFAULT_ULAW_FORMAT;
        this.buffer = buffer != null ? buffer : new byte[0];
    }
}
