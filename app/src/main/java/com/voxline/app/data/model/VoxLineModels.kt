package com.voxline.app.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

object VoxLineConstants {
  const val OPEN_CHANNEL_ID = "open-4625625"
  const val OPEN_FREQUENCY_MHZ = "462.5625"
  const val MAX_TRANSMISSION_MS = 60_000L
  const val STALE_FLOOR_LEASE_MS = 60_000L
  const val MAX_CALL_SIGN_LEN = 24
  const val MIN_CALL_SIGN_LEN = 2

  /**
   * An operator whose `lastSeenAt` is older than this is treated as a ghost and hidden from the
   * roster (H8). The heartbeat refreshes `lastSeenAt` every 25 s, so this allows ~3 missed beats.
   */
  const val STALE_PRESENCE_MS = 90_000L
}

enum class OperatorStatus {
  STANDBY,
  TRANSMITTING,
  OFFLINE;

  companion object {
    fun safeValueOf(raw: String?): OperatorStatus =
      entries.firstOrNull { it.name == raw } ?: STANDBY
  }
}

enum class FloorStatus {
  IDLE,
  ACTIVE;

  companion object {
    fun safeValueOf(raw: String?): FloorStatus =
      entries.firstOrNull { it.name == raw } ?: IDLE
  }
}

enum class TransmissionStatus {
  ACTIVE,
  COMPLETED;

  companion object {
    fun safeValueOf(raw: String?): TransmissionStatus =
      entries.firstOrNull { it.name == raw } ?: COMPLETED
  }
}

enum class TransceiverMode {
  STANDBY,
  TRANSMITTING,
  RECEIVING,
  BUSY,
}

@Keep
@IgnoreExtraProperties
data class OperatorPresence(
  @DocumentId val id: String = "",
  val userId: String = "",
  val callSign: String = "",
  val photoBase64: String = "",
  val status: String = OperatorStatus.STANDBY.name,
  val activeChannel: String = VoxLineConstants.OPEN_FREQUENCY_MHZ,
  @ServerTimestamp val lastSeenAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun statusEnum(): OperatorStatus = OperatorStatus.safeValueOf(status)
}

@Keep
@IgnoreExtraProperties
data class ChannelFloor(
  @DocumentId val id: String = "",
  val channelId: String = VoxLineConstants.OPEN_CHANNEL_ID,
  val frequencyMhz: String = VoxLineConstants.OPEN_FREQUENCY_MHZ,
  val floorStatus: String = FloorStatus.IDLE.name,
  val speakerUid: String = "",
  val speakerName: String = "",
  val speakerPhoto: String = "",
  val activeTransmissionId: String = "",
  @ServerTimestamp val floorStartedAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun floorStatusEnum(): FloorStatus = FloorStatus.safeValueOf(floorStatus)
}

@Keep
@IgnoreExtraProperties
data class TransmissionRecord(
  @DocumentId val id: String = "",
  val channelId: String = VoxLineConstants.OPEN_CHANNEL_ID,
  val speakerUid: String = "",
  val speakerName: String = "",
  val speakerPhoto: String = "",
  val status: String = TransmissionStatus.COMPLETED.name,
  val durationMs: Long = 0L,
  val audioPreviewBase64: String = "",
  @ServerTimestamp val startedAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun statusEnum(): TransmissionStatus = TransmissionStatus.safeValueOf(status)
}

@Keep
@IgnoreExtraProperties
data class AudioChunk(
  @DocumentId val id: String = "",
  val txId: String = "",
  val speakerUid: String = "",
  val seq: Long = 0L,
  val pcmAdpcmBase64: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
)

data class RadioSettings(
  val sfxEnabled: Boolean = true,
  val hapticsEnabled: Boolean = true,
  val outputVolume: Float = 0.85f,
  val isMuted: Boolean = false,
  val micMonitorEnabled: Boolean = false,
)

data class LocalOperatorDraft(
  val callSign: String = "",
  val photoBase64: String = "",
  val isOnboarded: Boolean = false,
)

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}
