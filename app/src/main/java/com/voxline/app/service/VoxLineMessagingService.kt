package com.voxline.app.service

import android.util.Log
import com.voxline.app.data.firebase.VoxLineRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Receives the high-priority FCM data message the backend fans out when a peer takes the floor,
 * and wakes the device for the incoming transmission even if the app process was dead (C2).
 *
 * The message is intentionally a *data* message (no `notification` payload) so that
 * [onMessageReceived] runs even in the background/Doze, letting us start the foreground radio
 * service, which then opens the receive stream and shows the call-style alert.
 *
 * The matching server (Cloud Function) lives in `functions/` and is a documented deploy step.
 */
class VoxLineMessagingService : FirebaseMessagingService() {

  companion object {
    private const val TAG = "VoxLineFCM"
    private const val TYPE_KEY = "type"
    private const val TYPE_FLOOR_ACTIVE = "floor_active"
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onNewToken(token: String) {
    super.onNewToken(token)
    if (Firebase.auth.currentUser == null) return
    scope.launch {
      runCatching { VoxLineRepository(applicationContext).updateFcmToken(token) }
    }
  }

  override fun onMessageReceived(message: RemoteMessage) {
    super.onMessageReceived(message)
    val type = message.data[TYPE_KEY]
    val speakerUid = message.data["speakerUid"]
    val myUid = Firebase.auth.currentUser?.uid

    // Ignore our own key-up and anything that is not a floor-acquire wake.
    if (type != TYPE_FLOOR_ACTIVE) return
    if (speakerUid != null && speakerUid == myUid) return

    Log.d(TAG, "Floor-active wake received; starting radio service")
    runCatching { VoxLineRadioService.start(applicationContext) }
      .onFailure { Log.w(TAG, "Failed to start radio service from FCM: ${it.message}") }
  }

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }
}
