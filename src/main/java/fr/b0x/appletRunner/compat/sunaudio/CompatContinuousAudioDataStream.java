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

/**
 * Compatibility replacement for {@code sun.audio.ContinuousAudioDataStream} (looping audio stream).
 */
public class CompatContinuousAudioDataStream extends CompatAudioDataStream {

    public CompatContinuousAudioDataStream(CompatAudioData data) {
        super(data);
    }

    @Override
    public int read() {
        int i = super.read();
        if (i == -1) {
            reset();
            i = super.read();
        }
        return i;
    }

    @Override
    public int read(byte[] buf, int pos, int len) {
        if (buf == null || len <= 0) {
            return 0;
        }
        int total = 0;
        while (total < len) {
            int n = super.read(buf, pos + total, len - total);
            if (n <= 0) {
                reset();
                if (available() == 0) {
                    break;
                }
            } else {
                total += n;
            }
        }
        return total;
    }
}
