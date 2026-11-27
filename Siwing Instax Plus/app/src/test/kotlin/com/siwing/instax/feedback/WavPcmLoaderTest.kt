package com.siwing.instax.feedback

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class WavPcmLoaderTest {

    @Test
    fun parse_standard44100Mono16BitWav_extractsExactPcmPayload() {
        val samplePcm = byteArrayOf(0x10, 0x00, 0x20, 0x00, 0x7F, 0x01, 0x00, 0x80.toByte())
        val wavBytes = buildTestWav(sampleRate = 44100, channels = 1, bits = 16, pcm = samplePcm)

        val parsed = WavPcmLoader.parse(ByteArrayInputStream(wavBytes))
        assertEquals(44100, parsed.sampleRate)
        assertEquals(1, parsed.channelCount)
        assertEquals(16, parsed.bitsPerSample)
        assertArrayEquals(samplePcm, parsed.pcmBytes)
    }

    @Test
    fun parse_wavWithExtraJunkChunkBeforeData_findsDataChunkCorrectly() {
        val samplePcm = byteArrayOf(1, 2, 3, 4)
        val out = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 - 8 + 12 + 8 + samplePcm.size)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1) // PCM
        header.putShort(1) // mono
        header.putInt(44100)
        header.putInt(88200)
        header.putShort(2)
        header.putShort(16)
        out.write(header.array())

        // Odd-sized metadata chunk (3 bytes -> padded to 4)
        val junk = ByteBuffer.allocate(8 + 4).order(ByteOrder.LITTLE_ENDIAN)
        junk.put("JUNK".toByteArray(Charsets.US_ASCII))
        junk.putInt(3)
        junk.put(byteArrayOf(0x55, 0x66, 0x77, 0x00))
        out.write(junk.array())

        val dataHdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        dataHdr.put("data".toByteArray(Charsets.US_ASCII))
        dataHdr.putInt(samplePcm.size)
        out.write(dataHdr.array())
        out.write(samplePcm)

        val parsed = WavPcmLoader.parse(ByteArrayInputStream(out.toByteArray()))
        assertArrayEquals(samplePcm, parsed.pcmBytes)
    }

    private fun buildTestWav(sampleRate: Int, channels: Int, bits: Int, pcm: ByteArray): ByteArray {
        val byteRate = sampleRate * channels * (bits / 8)
        val blockAlign = (channels * (bits / 8)).toShort()
        val buf = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + pcm.size)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(byteRate)
        buf.putShort(blockAlign)
        buf.putShort(bits.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(pcm.size)
        buf.put(pcm)
        return buf.array()
    }
}
