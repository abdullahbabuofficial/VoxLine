package com.voxline.app.audio

import kotlin.math.abs

/**
 * Compact 4-bit IMA-ADPCM codec for 8 kHz mono 16-bit PCM speech.
 * Compresses 16-bit PCM samples 4:1 (~4 KB/sec) for fast real-time chunk relay.
 */
object ImaAdpcmCodec {
  private val INDEX_TABLE = intArrayOf(
    -1, -1, -1, -1, 2, 4, 6, 8,
    -1, -1, -1, -1, 2, 4, 6, 8,
  )

  private val STEP_TABLE = intArrayOf(
    7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
    50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230,
    253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963,
    1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327,
    3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487,
    12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767,
  )

  fun encode(pcm: ShortArray, sampleCount: Int = pcm.size): ByteArray {
    if (sampleCount <= 0) return ByteArray(0)
    // Header: 2 bytes initial sample (LE), 1 byte step index, 1 byte reserved + packed nibbles
    val nibbleBytes = (sampleCount + 1) / 2
    val out = ByteArray(4 + nibbleBytes)

    var predictor = pcm[0].toInt()
    var stepIndex = 0
    out[0] = (predictor and 0xFF).toByte()
    out[1] = ((predictor shr 8) and 0xFF).toByte()
    out[2] = stepIndex.toByte()
    out[3] = (sampleCount and 0x01).toByte() // parity bit if odd count

    var outPos = 4
    var lowNibble = true
    var currentByte = 0

    for (i in 0 until sampleCount) {
      val sample = pcm[i].toInt()
      var diff = sample - predictor
      var nibble = 0
      if (diff < 0) {
        nibble = 8
        diff = -diff
      }

      var step = STEP_TABLE[stepIndex]
      var delta = step shr 3

      if (diff >= step) {
        nibble = nibble or 4
        diff -= step
        delta += step
      }
      step = step shr 1
      if (diff >= step) {
        nibble = nibble or 2
        diff -= step
        delta += step
      }
      step = step shr 1
      if (diff >= step) {
        nibble = nibble or 1
        delta += step
      }

      if ((nibble and 8) != 0) {
        predictor -= delta
      } else {
        predictor += delta
      }
      predictor = predictor.coerceIn(-32768, 32767)

      stepIndex = (stepIndex + INDEX_TABLE[nibble and 0x0F]).coerceIn(0, STEP_TABLE.lastIndex)

      if (lowNibble) {
        currentByte = nibble and 0x0F
        lowNibble = false
      } else {
        currentByte = currentByte or ((nibble and 0x0F) shl 4)
        out[outPos++] = currentByte.toByte()
        lowNibble = true
      }
    }
    if (!lowNibble) {
      out[outPos] = currentByte.toByte()
    }
    return out
  }

  fun decode(encoded: ByteArray): ShortArray {
    if (encoded.size < 4) return ShortArray(0)
    val rawPredictor = (encoded[0].toInt() and 0xFF) or ((encoded[1].toInt() and 0xFF) shl 8)
    var predictor = rawPredictor.toShort().toInt()
    var stepIndex = (encoded[2].toInt() and 0xFF).coerceIn(0, STEP_TABLE.lastIndex)
    val oddCount = (encoded[3].toInt() and 0x01) == 1
    val nibbleByteCount = encoded.size - 4
    val totalSamples = nibbleByteCount * 2 - if (oddCount && nibbleByteCount > 0) 1 else 0
    if (totalSamples <= 0) return ShortArray(0)

    val out = ShortArray(totalSamples)
    var sampleIdx = 0

    for (bIdx in 4 until encoded.size) {
      val byteVal = encoded[bIdx].toInt() and 0xFF
      for (shift in 0..1) {
        if (sampleIdx >= totalSamples) break
        val nibble = if (shift == 0) (byteVal and 0x0F) else ((byteVal ushr 4) and 0x0F)
        var step = STEP_TABLE[stepIndex]
        var delta = step shr 3
        if ((nibble and 4) != 0) delta += step
        if ((nibble and 2) != 0) delta += (step shr 1)
        if ((nibble and 1) != 0) delta += (step shr 2)

        if ((nibble and 8) != 0) predictor -= delta else predictor += delta
        predictor = predictor.coerceIn(-32768, 32767)

        stepIndex = (stepIndex + INDEX_TABLE[nibble and 0x0F]).coerceIn(0, STEP_TABLE.lastIndex)
        out[sampleIdx++] = predictor.toShort()
      }
    }
    return out
  }

  fun computeNormalizedAmplitude(pcm: ShortArray, length: Int = pcm.size): Float {
    if (length <= 0) return 0f
    var sumAbs = 0L
    for (i in 0 until length) {
      sumAbs += abs(pcm[i].toInt())
    }
    val avg = sumAbs.toFloat() / length.toFloat()
    return (avg / 9000f).coerceIn(0f, 1f)
  }
}
