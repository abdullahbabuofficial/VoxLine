package com.voxline.app.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.TreeMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Hardware voice capture, radio bandpass playback, and local Web-Audio-style synthesized
 * squelch, roger beep, and busy tones.
 *
 * Threading / correctness guarantees (roadmap P1):
 * - Capture is decoupled from upload: the mic read loop never blocks on network. Encoded
 *   chunks are offered to a bounded channel that a separate uploader drains (H5).
 * - Receive playback is serialized through a single consumer coroutine with a small
 *   sequence-ordered reorder buffer, so concurrent/`out-of-order writes to one AudioTrack
 *   can no longer occur (H4, M4).
 * - The local preview is stored as length-framed per-chunk ADPCM, so multi-chunk replay
 *   decodes each frame with its own header instead of mis-decoding a concatenation (H3).
 * - Audio focus + MODE_IN_COMMUNICATION are requested around active TX/RX (H11).
 *
 * @param appContext application context used only for audio-focus/mode management. When null
 *   (e.g. in unit tests) focus handling is skipped.
 */
class RadioAudioEngine(private val appContext: Context? = null) {
  companion object {
    const val SAMPLE_RATE_HZ = 8000
    private const val CHUNK_SAMPLES = 2400 // 300ms per chunk @ 8kHz
    private const val WAVEFORM_BARS = 28
    private const val TAG = "RadioAudioEngine"

    // Local preview container format. "V1" magic, then repeated [uint16-BE length][frame].
    private const val PREVIEW_MAGIC_0: Byte = 'V'.code.toByte()
    private const val PREVIEW_MAGIC_1: Byte = '1'.code.toByte()
    private const val PREVIEW_MAX_BYTES = 240_000

    // Upload backpressure: if the uploader falls behind, drop oldest undelivered chunks
    // from the live stream rather than stalling the mic. The local preview keeps every frame.
    private const val TX_CHANNEL_CAPACITY = 64

    // Reorder buffer: tolerate this much out-of-order arrival before skipping a gap.
    private const val RX_REORDER_LIMIT = 8
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val audioManager: AudioManager? =
    appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

  private val _waveform = MutableStateFlow(List(WAVEFORM_BARS) { 0.06f })
  val waveform: StateFlow<List<Float>> = _waveform.asStateFlow()

  private val _amplitude = MutableStateFlow(0f)
  val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

  private val _dbLevel = MutableStateFlow(-60f)
  val dbLevel: StateFlow<Float> = _dbLevel.asStateFlow()

  private var captureJob: Job? = null
  private var uploaderJob: Job? = null
  private var monitorJob: Job? = null
  private var txChannel: Channel<TxChunk>? = null

  private var rxPlaybackTrack: AudioTrack? = null
  private val rxLock = Any()
  private var rxConsumerJob: Job? = null
  private var rxChannel: Channel<RxChunk>? = null

  @Volatile var sfxEnabled: Boolean = true
  @Volatile var outputVolume: Float = 0.85f
  @Volatile var isMuted: Boolean = false

  private val capturedPreviewBuffer = ByteArrayOutputStream()
  private val previewLock = Any()
  private var previewHeaderWritten = false

  // Reference counts so TX and RX can independently request focus/comm mode.
  private var focusRefCount = 0
  private var previousAudioMode: Int? = null
  private var focusRequest: AudioFocusRequest? = null

  private data class TxChunk(val seq: Int, val base64: String)
  private data class RxChunk(val seq: Long, val base64: String)

  // region Transmit ----------------------------------------------------------------------

  /**
   * Starts microphone capture immediately (so the mic is warm from key-down, avoiding
   * start-of-transmission clipping — H6). Encoded chunks are buffered; call [armUpload] once
   * the floor is granted to begin forwarding them to the network.
   */
  @SuppressLint("MissingPermission")
  fun startCapture(micLoopback: Boolean) {
    stopCaptureInternal()
    synchronized(previewLock) {
      capturedPreviewBuffer.reset()
      previewHeaderWritten = false
    }
    val channel = Channel<TxChunk>(
      capacity = TX_CHANNEL_CAPACITY,
      onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    txChannel = channel
    acquireFocus()

    captureJob = scope.launch {
      val minBuf = AudioRecord.getMinBufferSize(
        SAMPLE_RATE_HZ,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      ).coerceAtLeast(CHUNK_SAMPLES * 2)

      var recorder: AudioRecord? = null
      var aec: AcousticEchoCanceler? = null
      var ns: NoiseSuppressor? = null
      var monitorTrack: AudioTrack? = null

      try {
        recorder = AudioRecord(
          MediaRecorder.AudioSource.VOICE_COMMUNICATION,
          SAMPLE_RATE_HZ,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          minBuf * 2,
        )

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
          recorder.release()
          recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2,
          )
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
          Log.w(TAG, "AudioRecord failed to initialize")
          return@launch
        }

        if (AcousticEchoCanceler.isAvailable()) {
          aec = runCatching { AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true } }.getOrNull()
        }
        if (NoiseSuppressor.isAvailable()) {
          ns = runCatching { NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true } }.getOrNull()
        }

        if (micLoopback && !isMuted) {
          monitorTrack = createPlaybackTrack()
          monitorTrack?.play()
        }

        recorder.startRecording()
        val readBuf = ShortArray(CHUNK_SAMPLES)
        var seq = 0

        while (isActive) {
          var offset = 0
          while (offset < CHUNK_SAMPLES && isActive) {
            val read = recorder.read(readBuf, offset, CHUNK_SAMPLES - offset)
            if (read <= 0) break
            offset += read
            updateMeter(readBuf, offset)
          }
          if (!isActive || offset <= 0) break

          val shaped = applyRadioVoiceFilter(readBuf, offset)
          if (micLoopback && monitorTrack != null && !isMuted) {
            monitorTrack.setVolume(outputVolume * 0.65f)
            monitorTrack.write(shaped, 0, shaped.size)
          }

          val encoded = ImaAdpcmCodec.encode(shaped, shaped.size)
          appendPreviewFrame(encoded)
          val b64 = Base64.encodeToString(encoded, Base64.NO_WRAP)
          // Never blocks: DROP_OLDEST keeps the mic real-time under slow uploads.
          channel.trySend(TxChunk(seq++, b64))
        }
      } catch (e: Exception) {
        Log.w(TAG, "Audio capture ended: ${e.message}")
      } finally {
        runCatching { recorder?.stop() }
        runCatching { aec?.release() }
        runCatching { ns?.release() }
        runCatching { recorder?.release() }
        runCatching { monitorTrack?.stop(); monitorTrack?.release() }
        channel.close()
        resetMeter()
      }
    }
  }

  /**
   * Begins forwarding buffered and subsequent captured chunks to [onEncodedChunk]. Safe to
   * call once per [startCapture]; chunks captured before this call are delivered in order.
   */
  fun armUpload(onEncodedChunk: suspend (seq: Int, base64Chunk: String) -> Unit) {
    val channel = txChannel ?: return
    uploaderJob?.cancel()
    uploaderJob = scope.launch {
      try {
        for (chunk in channel) {
          onEncodedChunk(chunk.seq, chunk.base64)
        }
      } catch (e: Exception) {
        Log.w(TAG, "Uploader ended: ${e.message}")
      }
    }
  }

  private fun stopCaptureInternal() {
    captureJob?.cancel()
    captureJob = null
    uploaderJob?.cancel()
    uploaderJob = null
    txChannel?.close()
    txChannel = null
    resetMeter()
  }

  /** Stops capture and returns the framed preview (base64) for the finished transmission. */
  fun stopCaptureAndCollectPreview(): String {
    stopCaptureInternal()
    releaseFocus()
    val bytes = synchronized(previewLock) {
      val raw = capturedPreviewBuffer.toByteArray()
      capturedPreviewBuffer.reset()
      previewHeaderWritten = false
      raw
    }
    return if (bytes.isNotEmpty()) Base64.encodeToString(bytes, Base64.NO_WRAP) else ""
  }

  private fun appendPreviewFrame(frame: ByteArray) {
    if (frame.isEmpty() || frame.size > 0xFFFF) return
    synchronized(previewLock) {
      if (capturedPreviewBuffer.size() + frame.size + 4 > PREVIEW_MAX_BYTES) return
      if (!previewHeaderWritten) {
        capturedPreviewBuffer.write(PREVIEW_MAGIC_0.toInt())
        capturedPreviewBuffer.write(PREVIEW_MAGIC_1.toInt())
        previewHeaderWritten = true
      }
      capturedPreviewBuffer.write((frame.size ushr 8) and 0xFF)
      capturedPreviewBuffer.write(frame.size and 0xFF)
      capturedPreviewBuffer.write(frame)
    }
  }

  // endregion

  // region Mic monitor --------------------------------------------------------------------

  @SuppressLint("MissingPermission")
  fun startMicCheckMonitor() {
    stopMicCheckMonitor()
    monitorJob = scope.launch {
      val minBuf = AudioRecord.getMinBufferSize(
        SAMPLE_RATE_HZ,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      ).coerceAtLeast(1024)
      var recorder: AudioRecord? = null
      var track: AudioTrack? = null
      try {
        recorder = AudioRecord(
          MediaRecorder.AudioSource.VOICE_COMMUNICATION,
          SAMPLE_RATE_HZ,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          minBuf * 2,
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) return@launch
        track = createPlaybackTrack()
        track?.play()
        recorder.startRecording()
        val buf = ShortArray(640)
        while (isActive) {
          val n = recorder.read(buf, 0, buf.size)
          if (n > 0) {
            updateMeter(buf, n)
            if (!isMuted && track != null) {
              val shaped = applyRadioVoiceFilter(buf, n)
              track.setVolume(outputVolume * 0.7f)
              track.write(shaped, 0, shaped.size)
            }
          }
        }
      } catch (e: Exception) {
        Log.w(TAG, "Mic monitor check error: ${e.message}")
      } finally {
        runCatching { recorder?.stop(); recorder?.release() }
        runCatching { track?.stop(); track?.release() }
        resetMeter()
      }
    }
  }

  fun stopMicCheckMonitor() {
    monitorJob?.cancel()
    monitorJob = null
    resetMeter()
  }

  // endregion

  // region Receive ------------------------------------------------------------------------

  /** Opens a serialized receive stream. Chunks are enqueued via [enqueueRxChunk]. */
  fun beginRx() {
    endRx()
    acquireFocus()
    val channel = Channel<RxChunk>(capacity = Channel.UNLIMITED)
    rxChannel = channel
    rxConsumerJob = scope.launch {
      val track = createPlaybackTrack()?.apply { play() }
      synchronized(rxLock) { rxPlaybackTrack = track }
      val pending = TreeMap<Long, String>()
      var nextSeq = -1L
      try {
        for (chunk in channel) {
          if (nextSeq < 0) nextSeq = chunk.seq // anchor to the first observed sequence
          when {
            chunk.seq < nextSeq -> Unit // already played / too late — drop
            else -> pending[chunk.seq] = chunk.base64
          }
          // Emit every in-order chunk we can.
          while (pending.isNotEmpty()) {
            val head = pending.firstKey()
            if (head == nextSeq) {
              writeRxFrame(track, pending.remove(head)!!)
              nextSeq++
            } else if (pending.size > RX_REORDER_LIMIT) {
              // A gap is stuck; skip it to bound latency.
              nextSeq = head
            } else {
              break
            }
          }
        }
        // Channel closed: flush whatever remains in order.
        for ((_, b64) in pending) writeRxFrame(track, b64)
      } catch (e: Exception) {
        Log.w(TAG, "RX consumer error: ${e.message}")
      } finally {
        synchronized(rxLock) {
          runCatching { track?.stop(); track?.release() }
          if (rxPlaybackTrack === track) rxPlaybackTrack = null
        }
        resetMeter()
      }
    }
  }

  fun enqueueRxChunk(seq: Long, adpcmBase64: String) {
    if (adpcmBase64.isBlank()) return
    rxChannel?.trySend(RxChunk(seq, adpcmBase64))
  }

  fun endRx() {
    rxConsumerJob?.cancel()
    rxConsumerJob = null
    rxChannel?.close()
    rxChannel = null
    stopRxPlayback()
    releaseFocus()
  }

  private fun writeRxFrame(track: AudioTrack?, adpcmBase64: String) {
    try {
      val raw = Base64.decode(adpcmBase64, Base64.DEFAULT)
      val pcm = ImaAdpcmCodec.decode(raw)
      if (pcm.isEmpty()) return
      updateMeter(pcm, pcm.size)
      if (!isMuted) {
        track?.setVolume(outputVolume)
        track?.write(pcm, 0, pcm.size)
      }
    } catch (e: Exception) {
      Log.w(TAG, "RX frame decode error: ${e.message}")
    }
  }

  fun stopRxPlayback() {
    synchronized(rxLock) {
      runCatching { rxPlaybackTrack?.stop() }
      runCatching { rxPlaybackTrack?.release() }
      rxPlaybackTrack = null
    }
    resetMeter()
  }

  fun playFullRecordedTransmission(previewBase64: String, onFinished: () -> Unit = {}) {
    if (previewBase64.isBlank()) {
      onFinished()
      return
    }
    scope.launch {
      var track: AudioTrack? = null
      try {
        if (sfxEnabled && !isMuted) {
          playSynthBuffer(generateSquelchClickSamples())
        }
        val pcm = decodePreview(Base64.decode(previewBase64, Base64.DEFAULT))
        if (pcm.isNotEmpty() && !isMuted) {
          track = createPlaybackTrack()
          track?.setVolume(outputVolume)
          track?.play()
          val step = 640
          var idx = 0
          while (idx < pcm.size && isActive) {
            val len = minOf(step, pcm.size - idx)
            val slice = pcm.copyOfRange(idx, idx + len)
            updateMeter(slice, slice.size)
            track?.write(slice, 0, slice.size)
            idx += len
          }
        }
        if (sfxEnabled && !isMuted) {
          playSynthBuffer(generateRogerBeepSamples())
        }
      } catch (e: Exception) {
        Log.w(TAG, "Replay error: ${e.message}")
      } finally {
        runCatching { track?.stop(); track?.release() }
        resetMeter()
        onFinished()
      }
    }
  }

  /**
   * Decodes a preview container. V1 previews are length-framed per chunk and decoded
   * frame-by-frame; anything else is treated as a single legacy ADPCM stream.
   */
  private fun decodePreview(bytes: ByteArray): ShortArray {
    if (bytes.size < 2 || bytes[0] != PREVIEW_MAGIC_0 || bytes[1] != PREVIEW_MAGIC_1) {
      return runCatching { ImaAdpcmCodec.decode(bytes) }.getOrElse { ShortArray(0) }
    }
    val out = ByteArrayOutputStream()
    var i = 2
    while (i + 2 <= bytes.size) {
      val len = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
      i += 2
      if (len <= 0 || i + len > bytes.size) break
      val frame = bytes.copyOfRange(i, i + len)
      i += len
      val pcm = runCatching { ImaAdpcmCodec.decode(frame) }.getOrNull() ?: continue
      for (s in pcm) {
        out.write(s.toInt() and 0xFF)
        out.write((s.toInt() shr 8) and 0xFF)
      }
    }
    val raw = out.toByteArray()
    val shorts = ShortArray(raw.size / 2)
    for (j in shorts.indices) {
      val lo = raw[j * 2].toInt() and 0xFF
      val hi = raw[j * 2 + 1].toInt() and 0xFF
      shorts[j] = ((hi shl 8) or lo).toShort()
    }
    return shorts
  }

  // endregion

  // region Synthesized radio acoustics (zero external assets) -----------------------------

  fun playKeyUpSquelch() {
    if (!sfxEnabled || isMuted) return
    scope.launch { playSynthBuffer(generateSquelchClickSamples()) }
  }

  fun playRogerBeep() {
    if (!sfxEnabled || isMuted) return
    scope.launch { playSynthBuffer(generateRogerBeepSamples()) }
  }

  fun playBusyTone() {
    if (!sfxEnabled || isMuted) return
    scope.launch { playSynthBuffer(generateBusyToneSamples()) }
  }

  private fun generateSquelchClickSamples(): ShortArray {
    // 55ms crisp mechanical click + bandpass static tail
    val count = (SAMPLE_RATE_HZ * 0.055f).toInt()
    val out = ShortArray(count)
    val rng = Random(System.nanoTime())
    for (i in 0 until count) {
      val env = 1f - (i.toFloat() / count)
      val click = if (i < 80) sin(2.0 * PI * 920.0 * i / SAMPLE_RATE_HZ).toFloat() * 0.55f else 0f
      val hiss = (rng.nextFloat() * 2f - 1f) * 0.28f * env
      out[i] = ((click + hiss) * 14000f).toInt().coerceIn(-32768, 32767).toShort()
    }
    return out
  }

  private fun generateRogerBeepSamples(): ShortArray {
    // Classic dual-step VHF roger chirp (1480 Hz -> 1860 Hz) + soft squelch tail
    val count = (SAMPLE_RATE_HZ * 0.14f).toInt()
    val out = ShortArray(count)
    val split = (count * 0.45f).toInt()
    for (i in 0 until count) {
      val freq = if (i < split) 1480.0 else 1860.0
      val localProgress = if (i < split) i.toFloat() / split else (i - split).toFloat() / (count - split)
      val env = sin(PI * localProgress.toDouble()).toFloat()
      val tone = sin(2.0 * PI * freq * i / SAMPLE_RATE_HZ).toFloat() * env * 0.45f
      out[i] = (tone * 18000f).toInt().coerceIn(-32768, 32767).toShort()
    }
    return out
  }

  private fun generateBusyToneSamples(): ShortArray {
    // Double low-mid rejection beep (480 Hz)
    val count = (SAMPLE_RATE_HZ * 0.22f).toInt()
    val out = ShortArray(count)
    for (i in 0 until count) {
      val phase = i.toFloat() / count
      val active = (phase in 0.0f..0.38f) || (phase in 0.55f..0.95f)
      val sample =
        if (active) sin(2.0 * PI * 480.0 * i / SAMPLE_RATE_HZ).toFloat() * 0.4f else 0f
      out[i] = (sample * 16000f).toInt().coerceIn(-32768, 32767).toShort()
    }
    return out
  }

  private fun playSynthBuffer(samples: ShortArray) {
    var track: AudioTrack? = null
    try {
      val minBuf = AudioTrack.getMinBufferSize(
        SAMPLE_RATE_HZ,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      ).coerceAtLeast(samples.size * 2)
      track = AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE_HZ)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        )
        .setBufferSizeInBytes(minBuf)
        .setTransferMode(AudioTrack.MODE_STATIC)
        .build()
      track.setVolume(outputVolume)
      track.write(samples, 0, samples.size)
      track.play()
      Thread.sleep((samples.size * 1000L / SAMPLE_RATE_HZ) + 30L)
    } catch (_: Exception) {
      // Ignore audio focus interruption on SFX
    } finally {
      runCatching { track?.stop(); track?.release() }
    }
  }

  private fun createPlaybackTrack(): AudioTrack? {
    val minBuf = AudioTrack.getMinBufferSize(
      SAMPLE_RATE_HZ,
      AudioFormat.CHANNEL_OUT_MONO,
      AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(CHUNK_SAMPLES * 2)
    return AudioTrack.Builder()
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build()
      )
      .setAudioFormat(
        AudioFormat.Builder()
          .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
          .setSampleRate(SAMPLE_RATE_HZ)
          .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
          .build()
      )
      .setBufferSizeInBytes(minBuf * 2)
      .setTransferMode(AudioTrack.MODE_STREAM)
      .build()
  }

  // endregion

  // region Audio focus / communication mode (H11) -----------------------------------------

  @Synchronized
  private fun acquireFocus() {
    val am = audioManager ?: return
    focusRefCount++
    if (focusRefCount > 1) return
    if (previousAudioMode == null) previousAudioMode = am.mode
    runCatching { am.mode = AudioManager.MODE_IN_COMMUNICATION }
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val attrs = AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
          .setAudioAttributes(attrs)
          .setOnAudioFocusChangeListener { }
          .build()
        focusRequest = req
        am.requestAudioFocus(req)
      } else {
        @Suppress("DEPRECATION")
        am.requestAudioFocus(
          null,
          AudioManager.STREAM_VOICE_CALL,
          AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
        )
      }
    }
  }

  @Synchronized
  private fun releaseFocus() {
    val am = audioManager ?: return
    if (focusRefCount == 0) return
    focusRefCount--
    if (focusRefCount > 0) return
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        focusRequest?.let { am.abandonAudioFocusRequest(it) }
        focusRequest = null
      } else {
        @Suppress("DEPRECATION")
        am.abandonAudioFocus(null)
      }
    }
    previousAudioMode?.let { runCatching { am.mode = it } }
    previousAudioMode = null
  }

  // endregion

  /**
   * Gentle high-pass + speech presence shaping for authentic walkie-talkie clarity.
   */
  private fun applyRadioVoiceFilter(input: ShortArray, count: Int): ShortArray {
    val out = ShortArray(count)
    var prevIn = 0f
    var prevOut = 0f
    val alpha = 0.84f // ~240 Hz high-pass cut to remove wind/handling rumble
    for (i in 0 until count) {
      val x = input[i].toFloat()
      val y = alpha * (prevOut + x - prevIn)
      prevIn = x
      prevOut = y
      out[i] = (y * 1.15f).toInt().coerceIn(-32768, 32767).toShort()
    }
    return out
  }

  private fun updateMeter(samples: ShortArray, count: Int) {
    if (count <= 0) return
    val norm = ImaAdpcmCodec.computeNormalizedAmplitude(samples, count)
    _amplitude.value = norm

    val db = if (norm > 0.001f) (20f * log10(norm)).coerceIn(-60f, 0f) else -60f
    _dbLevel.value = db

    val step = max(1, count / WAVEFORM_BARS)
    val bars = List(WAVEFORM_BARS) { barIdx ->
      val start = (barIdx * step).coerceAtMost(count - 1)
      val end = ((barIdx + 1) * step).coerceAtMost(count)
      var peak = 0
      for (i in start until end) {
        val v = abs(samples[i].toInt())
        if (v > peak) peak = v
      }
      (peak / 14000f).coerceIn(0.06f, 1f)
    }
    _waveform.value = bars
  }

  private fun resetMeter() {
    _amplitude.value = 0f
    _dbLevel.value = -60f
    _waveform.value = List(WAVEFORM_BARS) { 0.06f }
  }

  fun release() {
    stopCaptureAndCollectPreview()
    stopMicCheckMonitor()
    endRx()
  }
}
