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

import java.io.ByteArrayInputStream;

/**
 * Compatibility replacement for {@code sun.audio.AudioDataStream}.
 */
public class CompatAudioDataStream extends ByteArrayInputStream {

    private final CompatAudioData audioData;

    public CompatAudioDataStream(CompatAudioData data) {
        super(data != null ? data.buffer : new byte[0]);
        this.audioData = data;
    }

    public CompatAudioData getAudioData() {
        return audioData;
    }
}
