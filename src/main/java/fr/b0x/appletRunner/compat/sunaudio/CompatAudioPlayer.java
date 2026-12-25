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

import fr.b0x.appletRunner.compat.runtime.SampledAudioClip;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineEvent;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Compatibility replacement for {@code sun.audio.AudioPlayer} (legacy JDK 1.0–16 audio API).
 * Plays {@link CompatAudioStream}, {@link CompatAudioDataStream}, {@link CompatContinuousAudioDataStream},
 * and standard {@link InputStream} audio payloads via {@code javax.sound.sampled.AudioSystem}.
 */
public class CompatAudioPlayer extends Thread {

    private static final Logger LOG = LoggerFactory.getLogger(CompatAudioPlayer.class);

    public static final CompatAudioPlayer player = new CompatAudioPlayer();

    private final Map<InputStream, Clip> activeClips = Collections.synchronizedMap(new IdentityHashMap<>());

    private CompatAudioPlayer() {
        super("AppletRunner-CompatAudioPlayer");
        setDaemon(true);
    }

    public synchronized void start(InputStream in) {
        if (in == null) {
            return;
        }
        stop(in);
        try {
            boolean loop = in instanceof CompatContinuousAudioDataStream;
            try (AudioInputStream raw = openAudioStream(in);
                 AudioInputStream pcm = SampledAudioClip.toPcmSigned(raw)) {
                Clip clip = AudioSystem.getClip();
                clip.open(pcm);
                activeClips.put(in, clip);
                clip.addLineListener(event -> {
                    if (event.getType() == LineEvent.Type.STOP && !loop) {
                        activeClips.remove(in, clip);
                        clip.close();
                    }
                });
                if (loop) {
                    clip.loop(Clip.LOOP_CONTINUOUSLY);
                } else {
                    clip.start();
                }
            }
        } catch (Exception e) {
            LOG.debug("Unable to play sun.audio stream ({}): {}", in.getClass().getSimpleName(), e.getMessage());
        }
    }

    public synchronized void stop(InputStream in) {
        if (in == null) {
            return;
        }
        Clip clip = activeClips.remove(in);
        if (clip != null) {
            try {
                clip.stop();
                clip.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static AudioInputStream openAudioStream(InputStream in) throws Exception {
        if (in instanceof CompatAudioStream cas) {
            try {
                return AudioSystem.getAudioInputStream(new ByteArrayInputStream(cas.getRawBytes()));
            } catch (Exception ignored) {
                AudioFormat fmt = cas.getDetectedFormat();
                byte[] payload = cas.getAudioPayload();
                long frameLen = fmt.getFrameSize() > 0 ? payload.length / fmt.getFrameSize() : payload.length;
                return new AudioInputStream(new ByteArrayInputStream(payload), fmt, frameLen);
            }
        }
        if (in instanceof CompatAudioDataStream ads && ads.getAudioData() != null) {
            CompatAudioData data = ads.getAudioData();
            try {
                return AudioSystem.getAudioInputStream(new ByteArrayInputStream(data.buffer));
            } catch (Exception ignored) {
                AudioFormat fmt = data.format;
                long frameLen = fmt.getFrameSize() > 0 ? data.buffer.length / fmt.getFrameSize() : data.buffer.length;
                return new AudioInputStream(new ByteArrayInputStream(data.buffer), fmt, frameLen);
            }
        }
        InputStream buffered = in.markSupported() ? in : new BufferedInputStream(in);
        return AudioSystem.getAudioInputStream(buffered);
    }
}
