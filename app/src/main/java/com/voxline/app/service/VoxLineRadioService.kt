package com.voxline.app.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import com.voxline.app.audio.RadioAudioEngine
import com.voxline.app.data.firebase.VoxLineRepository
import com.voxline.app.data.model.ChannelFloor
import com.voxline.app.data.model.FloorStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the open frequency live so the user hears transmissions with
 * the screen off or the app closed (headline feature, C1). It is the single authoritative
 * receive-audio player: it observes the channel floor, and while a peer holds it, streams and
 * plays their audio chunks, holds a partial wake lock, and shows a call-style notification.
 *
 * It is started when the user goes on-channel and, critically, by [VoxLineMessagingService]
 * when a high-priority FCM data message wakes a dead/backgrounded process (C2).
 */
class VoxLineRadioService : Service() {

  companion object {
    private const val TAG = "VoxLineRadioService"
    const val ACTION_START = "com.voxline.app.action.START_MONITOR"
    const val ACTION_STOP = "com.voxline.app.action.STOP_MONITOR"

    fun start(context: Context) {
      val intent = Intent(context, VoxLineRadioService::class.java).apply { action = ACTION_START }
      androidx.core.content.ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
      val intent = Intent(context, VoxLineRadioService::class.java).apply { action = ACTION_STOP }
      context.startService(intent)
    }
  }

  private val serviceScope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
  private lateinit var engine: RadioAudioEngine
  private lateinit var repository: VoxLineRepository
  private var wakeLock: PowerManager.WakeLock? = null

  private var floorJob: Job? = null
  private var chunkJob: Job? = null
  private var activeRxTxId: String? = null
  private val playedSeqs = HashSet<Long>()
  private var started = false

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    NotificationSupport.ensureChannels(this)
    engine = RadioAudioEngine(applicationContext)
    repository = VoxLineRepository(applicationContext)
    val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
    wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "voxline:rx")?.apply {
      setReferenceCounted(false)
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        stopMonitoring()
        stopSelf()
        return START_NOT_STICKY
      }
      else -> startMonitoring()
    }
    return START_STICKY
  }

  private fun startMonitoring() {
    if (started) return
    if (Firebase.auth.currentUser == null) {
      Log.w(TAG, "No signed-in user; not starting monitor")
      stopSelf()
      return
    }
    started = true
    promoteForeground(incoming = false, speakerName = null)

    floorJob = serviceScope.launch {
      repository.observeChannelFloor()
        .catch { e -> Log.w(TAG, "Floor stream error: ${e.message}") }
        .collect { floor -> onFloor(floor) }
    }
  }

  private fun onFloor(floor: ChannelFloor?) {
    val myUid = Firebase.auth.currentUser?.uid
    val peerActive = floor != null &&
      floor.floorStatusEnum() == FloorStatus.ACTIVE &&
      floor.speakerUid.isNotBlank() &&
      floor.speakerUid != myUid &&
      floor.activeTransmissionId.isNotBlank()

    if (peerActive && floor != null) {
      val txId = floor.activeTransmissionId
      if (activeRxTxId == txId) return
      stopRx()
      activeRxTxId = txId
      playedSeqs.clear()
      acquireWakeLock()
      promoteForeground(incoming = true, speakerName = floor.speakerName)
      engine.playKeyUpSquelch()
      engine.beginRx()
      chunkJob = serviceScope.launch {
        repository.observeAudioChunks(txId)
          .catch { e -> Log.w(TAG, "Chunk stream error: ${e.message}") }
          .collect { chunks ->
            for (chunk in chunks) {
              if (playedSeqs.add(chunk.seq)) {
                engine.enqueueRxChunk(chunk.seq, chunk.pcmAdpcmBase64)
              }
            }
          }
      }
    } else if (activeRxTxId != null) {
      stopRx()
      engine.playRogerBeep()
      releaseWakeLock()
      promoteForeground(incoming = false, speakerName = null)
      (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
        ?.cancel(NotificationSupport.INCOMING_NOTIFICATION_ID)
    }
  }

  private fun stopRx() {
    chunkJob?.cancel()
    chunkJob = null
    activeRxTxId = null
    playedSeqs.clear()
    engine.endRx()
  }

  private fun promoteForeground(incoming: Boolean, speakerName: String?) {
    val notification = if (incoming) {
      // Show the call-style alert and keep the service in the foreground on the monitor notif.
      (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
        ?.notify(
          NotificationSupport.INCOMING_NOTIFICATION_ID,
          NotificationSupport.buildIncomingNotification(this, speakerName),
        )
      NotificationSupport.buildMonitorNotification(this)
    } else {
      NotificationSupport.buildMonitorNotification(this)
    }
    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
    } else {
      0
    }
    runCatching {
      ServiceCompat.startForeground(this, NotificationSupport.MONITOR_NOTIFICATION_ID, notification, type)
    }.onFailure { Log.w(TAG, "startForeground failed: ${it.message}") }
  }

  private fun acquireWakeLock() {
    runCatching { if (wakeLock?.isHeld == false) wakeLock?.acquire(70_000L) }
  }

  private fun releaseWakeLock() {
    runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
  }

  private fun stopMonitoring() {
    started = false
    floorJob?.cancel()
    floorJob = null
    stopRx()
    releaseWakeLock()
    (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
      ?.cancel(NotificationSupport.INCOMING_NOTIFICATION_ID)
  }

  override fun onDestroy() {
    stopMonitoring()
    runCatching { engine.release() }
    serviceScope.cancel()
    super.onDestroy()
  }
}
