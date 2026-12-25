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

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Compatibility replacement for {@code sun.audio.NativeAudioStream}.
 */
public class CompatNativeAudioStream extends FilterInputStream {

    public CompatNativeAudioStream(InputStream in) throws IOException {
        super(in);
    }

    public int getLength() {
        return 0;
    }
}
