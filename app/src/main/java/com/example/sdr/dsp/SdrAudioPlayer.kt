package com.example.sdr.dsp

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

/**
 * Low-latency Android AudioTrack wrapper for mono 48 kHz 16-bit PCM SDR audio playback.
 * Gracefully no-ops if the host environment (e.g., headless JVM test) lacks an audio mixer.
 */
class SdrAudioPlayer(
    private val sampleRateHz: Int = 48_000
) {
    private var audioTrack: AudioTrack? = null
    private var isPlaying = false

    @Synchronized
    fun start() {
        if (isPlaying && audioTrack != null) return
        runCatching {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRateHz,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRateHz)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 3)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            track.play()
            audioTrack = track
            isPlaying = true
        }
    }

    @Synchronized
    fun writeSamples(samples: ShortArray) {
        if (samples.isEmpty()) return
        val track = audioTrack ?: return
        if (!isPlaying) return
        runCatching {
            track.write(samples, 0, samples.size, AudioTrack.WRITE_NON_BLOCKING)
        }
    }

    @Synchronized
    fun pauseAndFlush() {
        isPlaying = false
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
        }
    }

    @Synchronized
    fun release() {
        isPlaying = false
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null
    }
}
