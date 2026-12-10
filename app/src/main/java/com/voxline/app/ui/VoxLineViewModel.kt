package com.voxline.app.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voxline.app.audio.RadioAudioEngine
import com.voxline.app.audio.TacticalHaptics
import com.voxline.app.data.firebase.FloorAcquireResult
import com.voxline.app.data.firebase.VoxLineRepository
import com.voxline.app.data.local.UserPreferencesRepository
import com.voxline.app.data.model.ChannelFloor
import com.voxline.app.data.model.FloorStatus
import com.voxline.app.data.model.LocalOperatorDraft
import com.voxline.app.data.model.OperatorPresence
import com.voxline.app.data.model.OperatorStatus
import com.voxline.app.data.model.RadioSettings
import com.voxline.app.data.model.TransceiverMode
import com.voxline.app.data.model.TransmissionRecord
import com.voxline.app.data.model.UiState
import com.voxline.app.data.model.VoxLineConstants
import com.voxline.app.network.ConnectivityObserver
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class TransceiverUiModel(
  val mode: TransceiverMode = TransceiverMode.STANDBY,
  val activeSpeakerName: String = "",
  val activeSpeakerPhoto: String = "",
  val activeSpeakerUid: String = "",
  val busyMessage: String? = null,
  val txElapsedMs: Long = 0L,
  val rxElapsedMs: Long = 0L,
  val operators: List<OperatorPresence> = emptyList(),
  val transmissions: List<TransmissionRecord> = emptyList(),
  val replayingTxId: String? = null,
)

class VoxLineViewModel(
  private val repository: VoxLineRepository,
  private val prefsRepository: UserPreferencesRepository,
  private val audioEngine: RadioAudioEngine,
  private val haptics: TacticalHaptics,
  connectivityObserver: ConnectivityObserver,
  val currentUserId: String,
  val defaultDisplayName: String,
) : ViewModel() {

  companion object {
    private const val TAG = "VoxLineVM"
    private const val STOP_TIMEOUT_MILLIS = 5000L
  }

  // Outlives viewModelScope so terminal cleanup (floor release on process death / app kill)
  // can still complete after the ViewModel is cleared (H7).
  private val externalScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  val isOnline: StateFlow<Boolean> =
    connectivityObserver.isOnline.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
      initialValue = true,
    )

  val radioSettings: StateFlow<RadioSettings> =
    prefsRepository.radioSettings.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
      initialValue = RadioSettings(),
    )

  val operatorDraft: StateFlow<UiState<LocalOperatorDraft>> =
    prefsRepository.observeOperatorDraft(currentUserId)
      .map<LocalOperatorDraft, UiState<LocalOperatorDraft>> { UiState.Success(it) }
      .catch { error ->
        if (error is CancellationException) throw error
        emit(UiState.Error(error.localizedMessage ?: "Failed to load operator profile"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  val waveform: StateFlow<List<Float>> = audioEngine.waveform
  val amplitude: StateFlow<Float> = audioEngine.amplitude
  val dbLevel: StateFlow<Float> = audioEngine.dbLevel

  private val _isTransmitting = MutableStateFlow(false)
  private val _txElapsedMs = MutableStateFlow(0L)
  private val _rxElapsedMs = MutableStateFlow(0L)
  private val _busyMessage = MutableStateFlow<String?>(null)
  private val _replayingTxId = MutableStateFlow<String?>(null)
  private val _actionError = MutableStateFlow<String?>(null)
  val actionError: StateFlow<String?> = _actionError.asStateFlow()

  private val _isSubmittingProfile = MutableStateFlow(false)
  val isSubmittingProfile: StateFlow<Boolean> = _isSubmittingProfile.asStateFlow()

  private var activeTxId: String? = null
  private var txStartTimeMs: Long = 0L
  private var txTimerJob: Job? = null
  private var rxTimerJob: Job? = null
  private var rxChunkJob: Job? = null
  private var activeRxTxId: String? = null
  private val playedChunkSeqs = HashSet<Long>()
  private var busyClearJob: Job? = null
  private var heartbeatJob: Job? = null

  private val operatorsFlow: StateFlow<UiState<List<OperatorPresence>>> =
    repository.observeOperators()
      .map<List<OperatorPresence>, UiState<List<OperatorPresence>>> { list ->
        UiState.Success(list.filter { it.statusEnum() != OperatorStatus.OFFLINE })
      }
      .catch { error ->
        val firestoreError = unwrapFirestoreError(error)
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, "Error observing operators", root)
        emit(UiState.Error(root.localizedMessage ?: "Failed to sync operators"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  private val floorFlow: StateFlow<UiState<ChannelFloor?>> =
    repository.observeChannelFloor()
      .map<ChannelFloor?, UiState<ChannelFloor?>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError = unwrapFirestoreError(error)
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, "Error observing channel floor", root)
        emit(UiState.Error(root.localizedMessage ?: "Failed to sync frequency floor"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  private val transmissionsFlow: StateFlow<UiState<List<TransmissionRecord>>> =
    repository.observeTransmissions()
      .map<List<TransmissionRecord>, UiState<List<TransmissionRecord>>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError = unwrapFirestoreError(error)
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, "Error observing transmissions", root)
        emit(UiState.Error(root.localizedMessage ?: "Failed to load transmission log"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  private data class LiveTelemetry(
    val isTx: Boolean,
    val txMs: Long,
    val rxMs: Long,
    val busyMsg: String?,
    val replayingId: String?,
  )

  private val telemetryFlow = combine(
    _isTransmitting,
    _txElapsedMs,
    _rxElapsedMs,
    _busyMessage,
    _replayingTxId,
  ) { isTx, txMs, rxMs, busy, replayId ->
    LiveTelemetry(isTx, txMs, rxMs, busy, replayId)
  }

  val transceiverState: StateFlow<UiState<TransceiverUiModel>> =
    combine(
      operatorsFlow,
      floorFlow,
      transmissionsFlow,
      telemetryFlow,
    ) { opsState, floorState, txState, telemetry ->
      when {
        floorState is UiState.Error -> UiState.Error(floorState.message)
        opsState is UiState.Error -> UiState.Error(opsState.message)
        floorState is UiState.Loading -> UiState.Loading
        else -> {
          val floor = (floorState as? UiState.Success)?.data
          val ops = (opsState as? UiState.Success)?.data.orEmpty()
          val logs = (txState as? UiState.Success)?.data.orEmpty()

          val floorActive = floor?.floorStatusEnum() == FloorStatus.ACTIVE
          val otherSpeaking = floorActive && floor?.speakerUid?.isNotBlank() == true && floor.speakerUid != currentUserId

          val mode = when {
            telemetry.busyMsg != null -> TransceiverMode.BUSY
            telemetry.isTx || (floorActive && floor?.speakerUid == currentUserId) -> TransceiverMode.TRANSMITTING
            otherSpeaking -> TransceiverMode.RECEIVING
            else -> TransceiverMode.STANDBY
          }

          UiState.Success(
            TransceiverUiModel(
              mode = mode,
              activeSpeakerName = if (otherSpeaking) floor?.speakerName.orEmpty() else "",
              activeSpeakerPhoto = if (otherSpeaking) floor?.speakerPhoto.orEmpty() else "",
              activeSpeakerUid = if (otherSpeaking) floor?.speakerUid.orEmpty() else "",
              busyMessage = telemetry.busyMsg,
              txElapsedMs = telemetry.txMs,
              rxElapsedMs = telemetry.rxMs,
              operators = ops,
              transmissions = logs,
              replayingTxId = telemetry.replayingId,
            )
          )
        }
      }
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
      initialValue = UiState.Loading,
    )

  init {
    viewModelScope.launch {
      radioSettings.collectLatest { settings ->
        audioEngine.sfxEnabled = settings.sfxEnabled
        audioEngine.outputVolume = settings.outputVolume
        audioEngine.isMuted = settings.isMuted
        haptics.enabled = settings.hapticsEnabled
      }
    }

    viewModelScope.launch {
      floorFlow.collectLatest { state ->
        val floor = (state as? UiState.Success)?.data
        handleIncomingFloorTransition(floor)
      }
    }

    viewModelScope.launch {
      operatorDraft.collectLatest { draftState ->
        val draft = (draftState as? UiState.Success)?.data
        if (draft != null && draft.isOnboarded && draft.callSign.isNotBlank()) {
          repository.ensureChannelInitialized()
          repository.upsertOperatorProfile(draft.callSign, draft.photoBase64, OperatorStatus.STANDBY)
          startHeartbeatLoop()
        }
      }
    }
  }

  private fun startHeartbeatLoop() {
    if (heartbeatJob?.isActive == true) return
    heartbeatJob = viewModelScope.launch {
      while (isActive) {
        delay(25_000L)
        val status = if (_isTransmitting.value) OperatorStatus.TRANSMITTING else OperatorStatus.STANDBY
        repository.updateOperatorStatus(status)
      }
    }
  }

  private fun handleIncomingFloorTransition(floor: ChannelFloor?) {
    val isReceivingFromPeer =
      floor != null &&
        floor.floorStatusEnum() == FloorStatus.ACTIVE &&
        floor.speakerUid.isNotBlank() &&
        floor.speakerUid != currentUserId &&
        floor.activeTransmissionId.isNotBlank()

    if (isReceivingFromPeer && floor != null) {
      val txId = floor.activeTransmissionId
      if (activeRxTxId != txId) {
        stopRxListener(playRoger = false)
        activeRxTxId = txId
        playedChunkSeqs.clear()
        audioEngine.playKeyUpSquelch()
        haptics.incomingRxAlert()
        startRxTimer()
        audioEngine.beginRx()
        rxChunkJob = viewModelScope.launch {
          repository.observeAudioChunks(txId)
            .catch { error ->
              val firestoreError = unwrapFirestoreError(error)
              if (firestoreError == null && error is CancellationException) throw error
              Log.w(TAG, "Chunk stream error: ${error.message}")
            }
            .collect { chunks ->
              for (chunk in chunks) {
                if (playedChunkSeqs.add(chunk.seq)) {
                  // Serialized + reordered by seq inside the engine (H4, M4).
                  audioEngine.enqueueRxChunk(chunk.seq, chunk.pcmAdpcmBase64)
                }
              }
            }
        }
      }
    } else if (activeRxTxId != null) {
      stopRxListener(playRoger = true)
    }
  }

  private fun startRxTimer() {
    rxTimerJob?.cancel()
    val start = System.currentTimeMillis()
    _rxElapsedMs.value = 0L
    rxTimerJob = viewModelScope.launch {
      while (isActive) {
        _rxElapsedMs.value = System.currentTimeMillis() - start
        delay(80L)
      }
    }
  }

  private fun stopRxListener(playRoger: Boolean) {
    rxChunkJob?.cancel()
    rxChunkJob = null
    rxTimerJob?.cancel()
    rxTimerJob = null
    _rxElapsedMs.value = 0L
    activeRxTxId = null
    playedChunkSeqs.clear()
    audioEngine.endRx()
    if (playRoger) {
      audioEngine.playRogerBeep()
    }
  }

  fun submitOperatorProfile(callSign: String, photoBase64: String, onSuccess: () -> Unit = {}) {
    val trimmed = callSign.trim().replace(Regex("\\s+"), " ")
    if (trimmed.length < VoxLineConstants.MIN_CALL_SIGN_LEN || trimmed.length > VoxLineConstants.MAX_CALL_SIGN_LEN) {
      _actionError.value = "Call sign must be 2–24 characters."
      return
    }
    viewModelScope.launch {
      _isSubmittingProfile.value = true
      _actionError.value = null
      repository.ensureChannelInitialized()
      val result = repository.upsertOperatorProfile(trimmed, photoBase64, OperatorStatus.STANDBY)
      if (result.isSuccess) {
        prefsRepository.saveOperatorDraft(currentUserId, trimmed, photoBase64, onboarded = true)
        onSuccess()
      } else {
        _actionError.value = result.exceptionOrNull()?.localizedMessage ?: "Could not save operator profile."
      }
      _isSubmittingProfile.value = false
    }
  }

  fun onPttPressed(hasMicPermission: Boolean, onRequestMicPermission: () -> Unit) {
    if (!hasMicPermission) {
      onRequestMicPermission()
      return
    }
    if (_isTransmitting.value) return

    val draft = (operatorDraft.value as? UiState.Success)?.data ?: return
    val currentFloor = (floorFlow.value as? UiState.Success)?.data
    val floorActiveByPeer =
      currentFloor != null &&
        currentFloor.floorStatusEnum() == FloorStatus.ACTIVE &&
        currentFloor.speakerUid.isNotBlank() &&
        currentFloor.speakerUid != currentUserId

    if (floorActiveByPeer && currentFloor != null) {
      triggerBusyFeedback(currentFloor.speakerName)
      return
    }

    // Stop mic monitor if active before taking the floor
    if (radioSettings.value.micMonitorEnabled) {
      viewModelScope.launch { prefsRepository.setMicMonitorEnabled(false) }
      audioEngine.stopMicCheckMonitor()
    }

    _isTransmitting.value = true
    _txElapsedMs.value = 0L
    haptics.keyUp()
    audioEngine.playKeyUpSquelch()

    // Start the mic immediately at key-down so the hardware is warm and the local preview
    // captures from t=0 — the floor round-trip no longer clips the start (H6). Captured
    // chunks buffer until the floor is granted, then the uploader drains them in order.
    audioEngine.startCapture(micLoopback = false)

    viewModelScope.launch {
      when (val acquire = repository.acquireFloor(draft.callSign, draft.photoBase64)) {
        is FloorAcquireResult.Granted -> {
          if (!_isTransmitting.value) {
            // Released before the transaction returned — discard capture, hand the floor back.
            audioEngine.stopCaptureAndCollectPreview()
            repository.releaseFloorAndFinalize(acquire.txId, 0L, "")
            return@launch
          }
          activeTxId = acquire.txId
          txStartTimeMs = System.currentTimeMillis()
          repository.updateOperatorStatus(OperatorStatus.TRANSMITTING)
          startTxTimer()
          audioEngine.armUpload { seq, b64Chunk ->
            if (_isTransmitting.value && activeTxId == acquire.txId) {
              repository.uploadAudioChunk(acquire.txId, seq, b64Chunk)
            }
          }
        }
        is FloorAcquireResult.Busy -> {
          _isTransmitting.value = false
          audioEngine.stopCaptureAndCollectPreview() // discard — we never got the floor
          triggerBusyFeedback(acquire.speakerName)
        }
        is FloorAcquireResult.Failed -> {
          _isTransmitting.value = false
          audioEngine.stopCaptureAndCollectPreview()
          _actionError.value = acquire.message
        }
      }
    }
  }

  fun onPttReleased() {
    if (!_isTransmitting.value && activeTxId == null) return
    _isTransmitting.value = false
    txTimerJob?.cancel()
    txTimerJob = null

    val txIdToFinalize = activeTxId
    activeTxId = null
    val elapsed = if (txStartTimeMs > 0L) (System.currentTimeMillis() - txStartTimeMs).coerceAtLeast(0L) else _txElapsedMs.value
    txStartTimeMs = 0L
    _txElapsedMs.value = 0L

    val previewAudio = audioEngine.stopCaptureAndCollectPreview()
    haptics.release()
    audioEngine.playRogerBeep()

    viewModelScope.launch {
      repository.releaseFloorAndFinalize(txIdToFinalize, elapsed, previewAudio)
      repository.updateOperatorStatus(OperatorStatus.STANDBY)
    }
  }

  private fun startTxTimer() {
    txTimerJob?.cancel()
    txTimerJob = viewModelScope.launch {
      while (isActive && _isTransmitting.value) {
        val elapsed = System.currentTimeMillis() - txStartTimeMs
        _txElapsedMs.value = elapsed
        if (elapsed >= VoxLineConstants.MAX_TRANSMISSION_MS) {
          onPttReleased()
          break
        }
        delay(60L)
      }
    }
  }

  private fun triggerBusyFeedback(speakerName: String) {
    haptics.busyReject()
    audioEngine.playBusyTone()
    val name = speakerName.ifBlank { "Operator" }
    _busyMessage.value = "CHANNEL BUSY · $name ON AIR"
    busyClearJob?.cancel()
    busyClearJob = viewModelScope.launch {
      delay(2200L)
      _busyMessage.value = null
    }
  }

  fun toggleSfx(enabled: Boolean) {
    viewModelScope.launch { prefsRepository.setSfxEnabled(enabled) }
  }

  fun toggleHaptics(enabled: Boolean) {
    viewModelScope.launch { prefsRepository.setHapticsEnabled(enabled) }
  }

  fun setVolume(volume: Float) {
    viewModelScope.launch { prefsRepository.setOutputVolume(volume) }
  }

  fun toggleMute(muted: Boolean) {
    viewModelScope.launch { prefsRepository.setMuted(muted) }
  }

  fun toggleMicMonitor(enabled: Boolean, hasMicPermission: Boolean, onRequestMicPermission: () -> Unit) {
    if (enabled && !hasMicPermission) {
      onRequestMicPermission()
      return
    }
    viewModelScope.launch {
      prefsRepository.setMicMonitorEnabled(enabled)
      if (enabled) {
        audioEngine.startMicCheckMonitor()
      } else {
        audioEngine.stopMicCheckMonitor()
      }
    }
  }

  fun replayTransmission(record: TransmissionRecord) {
    if (record.audioPreviewBase64.isBlank()) {
      _actionError.value = "No audio payload cached for this transmission."
      return
    }
    _replayingTxId.value = record.id
    audioEngine.playFullRecordedTransmission(record.audioPreviewBase64) {
      _replayingTxId.update { current -> if (current == record.id) null else current }
    }
  }

  fun clearError() {
    _actionError.value = null
  }

  suspend fun prepareForSignOut() {
    onPttReleased()
    stopRxListener(playRoger = false)
    audioEngine.stopMicCheckMonitor()
    heartbeatJob?.cancel()
    repository.updateOperatorStatus(OperatorStatus.OFFLINE)
  }

  override fun onCleared() {
    super.onCleared()
    // Capture terminal state before cancelling anything.
    val txIdToFinalize = activeTxId
    val wasTransmitting = _isTransmitting.value
    val elapsed =
      if (txStartTimeMs > 0L) (System.currentTimeMillis() - txStartTimeMs).coerceAtLeast(0L)
      else _txElapsedMs.value
    activeTxId = null
    _isTransmitting.value = false

    heartbeatJob?.cancel()
    txTimerJob?.cancel()
    rxTimerJob?.cancel()
    rxChunkJob?.cancel()
    busyClearJob?.cancel()
    audioEngine.release()

    // Best-effort release so a crash / app-kill mid-transmission does not lock the channel
    // for the full stale-lease window (H7). Runs on a scope that outlives viewModelScope.
    externalScope.launch(NonCancellable) {
      if (wasTransmitting && txIdToFinalize != null) {
        runCatching { repository.releaseFloorAndFinalize(txIdToFinalize, elapsed, "") }
      }
      runCatching { repository.updateOperatorStatus(OperatorStatus.OFFLINE) }
    }
  }

  private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
    generateSequence(error) { it.cause }
      .filterIsInstance<FirebaseFirestoreException>()
      .firstOrNull()
}
