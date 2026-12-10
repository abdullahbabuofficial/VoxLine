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

  /**
   * Each encoded chunk carries its own 4-byte header, so a multi-chunk recording MUST be
   * decoded frame-by-frame. Decoding the raw concatenation as a single stream mis-reads the
   * second frame's header as sample data — this is the garbled-replay bug (H3). This test
   * pins the per-frame contract the framed preview container relies on.
   */
  @Test
  fun multiFrameMustBeDecodedPerFrame() {
    val frameA = ShortArray(600) { ((it % 50) * 120 - 3000).toShort() }
    val frameB = ShortArray(600) { (4000 - (it % 40) * 150).toShort() }

    val encA = ImaAdpcmCodec.encode(frameA, frameA.size)
    val encB = ImaAdpcmCodec.encode(frameB, frameB.size)

    // Per-frame decode preserves both chunks' sample counts exactly.
    val perFrame = ImaAdpcmCodec.decode(encA) + ImaAdpcmCodec.decode(encB)
    assertEquals(frameA.size + frameB.size, perFrame.size)

    // Decoding the concatenation as one stream does NOT reproduce the per-frame result,
    // which is exactly why framing is required.
    val concatenated = ImaAdpcmCodec.decode(encA + encB)
    assertTrue(
      "Single-stream decode of concatenated frames must differ from per-frame decode",
      concatenated.size != perFrame.size || !concatenated.contentEquals(perFrame),
    )
  }

  /** Round-trip fidelity (M7): decoded speech must track the input, not merely be loud. */
  @Test
  fun roundTripRmsErrorIsBounded() {
    val n = 4000
    val input = ShortArray(n) { i ->
      (sin(2.0 * PI * 300.0 * i / 8000.0) * 9000.0).toInt().toShort()
    }
    val decoded = ImaAdpcmCodec.decode(ImaAdpcmCodec.encode(input, n))
    assertEquals(n, decoded.size)

    var sqErr = 0.0
    var sqSig = 0.0
    for (i in 0 until n) {
      val e = input[i] - decoded[i]
      sqErr += (e * e).toDouble()
      sqSig += (input[i] * input[i]).toDouble()
    }
    val rmsErr = kotlin.math.sqrt(sqErr / n)
    val rmsSig = kotlin.math.sqrt(sqSig / n)
    // Error energy must be well below the signal energy (ADPCM on tonal speech is ~a few %).
    assertTrue("RMS error $rmsErr too high vs signal $rmsSig", rmsErr < rmsSig * 0.35)
  }
}
