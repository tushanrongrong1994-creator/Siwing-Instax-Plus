package com.siwing.instax.feedback

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class WavPcmData(
    val sampleRate: Int,
    val channelCount: Int,
    val bitsPerSample: Int,
    val pcmBytes: ByteArray
)

/**
 * Parses standard RIFF/WAVE PCM streams into raw sample arrays so audio effects
 * can be played deterministically via AudioTrack without relying on SoundPool's
 * async MediaExtractor decoder or STREAM_SYSTEM routing.
 */
object WavPcmLoader {
    fun parse(input: InputStream): WavPcmData {
        val allBytes = input.readBytes()
        require(allBytes.size >= 44) { "Invalid WAV stream: too short (${allBytes.size} bytes)" }

        val buf = ByteBuffer.wrap(allBytes).order(ByteOrder.LITTLE_ENDIAN)
        val riff = readFourCc(buf, 0)
        val wave = readFourCc(buf, 8)
        require(riff == "RIFF" && wave == "WAVE") { "Unsupported WAV header: $riff / $wave" }

        var sampleRate = 44100
        var channelCount = 1
        var bitsPerSample = 16
        var pcmOffset = -1
        var pcmLength = 0

        var offset = 12
        while (offset + 8 <= allBytes.size) {
            val chunkId = readFourCc(buf, offset)
            val chunkSize = buf.getInt(offset + 4).coerceAtLeast(0)
            val dataStart = offset + 8

            when (chunkId) {
                "fmt " -> {
                    if (dataStart + 16 <= allBytes.size) {
                        channelCount = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                        sampleRate = buf.getInt(dataStart + 4)
                        bitsPerSample = buf.getShort(dataStart + 14).toInt() and 0xFFFF
                    }
                }
                "data" -> {
                    pcmOffset = dataStart
                    pcmLength = chunkSize.coerceAtMost(allBytes.size - dataStart)
                    break
                }
            }

            // RIFF chunks are word-aligned (even size padding)
            val paddedSize = chunkSize + (chunkSize and 1)
            offset = dataStart + paddedSize
        }

        require(pcmOffset >= 0 && pcmLength > 0) { "WAV stream missing valid data chunk" }
        val pcmBytes = allBytes.copyOfRange(pcmOffset, pcmOffset + pcmLength)
        return WavPcmData(
            sampleRate = sampleRate,
            channelCount = channelCount,
            bitsPerSample = bitsPerSample,
            pcmBytes = pcmBytes
        )
    }

    private fun readFourCc(buf: ByteBuffer, offset: Int): String {
        return String(
            byteArrayOf(
                buf.get(offset),
                buf.get(offset + 1),
                buf.get(offset + 2),
                buf.get(offset + 3)
            ),
            Charsets.US_ASCII
        )
    }
}
