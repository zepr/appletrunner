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
package fr.b0x.appletRunner.compat.runtime;

import fr.b0x.appletRunner.compat.applet.CompatAudioClip;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import java.net.URL;

/**
 * {@link CompatAudioClip} backed by {@code javax.sound.sampled.AudioSystem},
 * with automatic PCM conversion for legacy ULAW/ALAW {@code .au} applet audio files.
 */
public class SampledAudioClip implements CompatAudioClip {

    private static final Logger LOG = LoggerFactory.getLogger(SampledAudioClip.class);

    private final URL url;
    private volatile Clip clip;

    public SampledAudioClip(URL url) {
        this.url = url;
    }

    private synchronized Clip ensureClip() {
        if (clip != null && clip.isOpen()) {
            return clip;
        }
        if (url == null) {
            return null;
        }
        try (AudioInputStream raw = AudioSystem.getAudioInputStream(url);
             AudioInputStream pcm = toPcmSigned(raw)) {
            Clip newClip = AudioSystem.getClip();
            newClip.open(pcm);
            this.clip = newClip;
            return newClip;
        } catch (Exception e) {
            LOG.warn("Unable to load audio clip from {}: {}", url, e.getMessage());
            return null;
        }
    }

    public static AudioInputStream toPcmSigned(AudioInputStream source) {
        AudioFormat base = source.getFormat();
        if (base.getEncoding() == AudioFormat.Encoding.PCM_SIGNED) {
            return source;
        }
        AudioFormat target = new AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                base.getSampleRate(),
                16,
                base.getChannels(),
                base.getChannels() * 2,
                base.getSampleRate(),
                false
        );
        if (AudioSystem.isConversionSupported(target, base)) {
            return AudioSystem.getAudioInputStream(target, source);
        }
        return source;
    }

    @Override
    public synchronized void play() {
        Clip c = ensureClip();
        if (c != null) {
            c.stop();
            c.setFramePosition(0);
            c.start();
        }
    }

    @Override
    public synchronized void loop() {
        Clip c = ensureClip();
        if (c != null) {
            c.stop();
            c.setFramePosition(0);
            c.loop(Clip.LOOP_CONTINUOUSLY);
        }
    }

    @Override
    public synchronized void stop() {
        if (clip != null) {
            clip.stop();
        }
    }
}
