package com.voxline.app

import com.voxline.app.audio.ImaAdpcmCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class ImaAdpcmCodecTest {
  @Test
  fun encodeDecodeSineWavePreservesLengthAndAmplitude() {
    val sampleCount = 2400
    val input = ShortArray(sampleCount) { i ->
      (sin(2.0 * PI * 440.0 * i / 8000.0) * 12000.0).toInt().toShort()
    }

    val encoded = ImaAdpcmCodec.encode(input, sampleCount)
    assertTrue(encoded.size < input.size) // 4:1 compression

    val decoded = ImaAdpcmCodec.decode(encoded)
    assertEquals(sampleCount, decoded.size)

    val normInput = ImaAdpcmCodec.computeNormalizedAmplitude(input)
    val normDecoded = ImaAdpcmCodec.computeNormalizedAmplitude(decoded)
    assertTrue(normInput > 0.5f)
    assertTrue(normDecoded > 0.4f)
  }

  @Test
  fun oddSampleCountRoundtripsCleanly() {
    val input = shortArrayOf(0, 1200, -1400, 3200, 150)
    val encoded = ImaAdpcmCodec.encode(input, input.size)
    val decoded = ImaAdpcmCodec.decode(encoded)
    assertEquals(input.size, decoded.size)
  }
}
