package com.voxline.app.data.firebase

import android.content.Context
import com.voxline.app.R
import com.voxline.app.data.model.AudioChunk
import com.voxline.app.data.model.ChannelFloor
import com.voxline.app.data.model.FloorStatus
import com.voxline.app.data.model.OperatorPresence
import com.voxline.app.data.model.OperatorStatus
import com.voxline.app.data.model.TransmissionRecord
import com.voxline.app.data.model.TransmissionStatus
import com.voxline.app.data.model.VoxLineConstants
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date

sealed interface FloorAcquireResult {
  data class Granted(val txId: String) : FloorAcquireResult
  data class Busy(val speakerName: String, val speakerUid: String) : FloorAcquireResult
  data class Failed(val message: String) : FloorAcquireResult
}

class VoxLineRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private fun requireUserId(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
  }

  private fun sanitizeCallSign(raw: String): String {
    val trimmed = raw.trim().replace(Regex("\\s+"), " ")
    return trimmed.take(VoxLineConstants.MAX_CALL_SIGN_LEN)
  }

  private fun sanitizePhoto(raw: String): String {
    if (raw.isBlank()) return ""
    val validPrefix =
      raw.startsWith("data:image/jpeg;base64,") ||
        raw.startsWith("data:image/png;base64,") ||
        raw.startsWith("data:image/webp;base64,")
    return if (validPrefix && raw.length <= 160_000) raw else ""
  }

  fun observeOperators(): Flow<List<OperatorPresence>> = flow {
    val uid = requireUserId()
    val path = "operators"
    emitAll(
      db.collection(path)
        .whereEqualTo("activeChannel", VoxLineConstants.OPEN_FREQUENCY_MHZ)
        .snapshots()
        .map { snapshot ->
          val nowMs = System.currentTimeMillis()
          snapshot
            .toObjects(OperatorPresence::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            // Presence expiry (H8): hide ghost operators whose heartbeat has lapsed and anyone
            // explicitly OFFLINE. The scheduled Cloud Function flips truly stale docs to OFFLINE;
            // this client filter makes the roster correct immediately without waiting for it.
            .filter { op ->
              op.status != OperatorStatus.OFFLINE.name &&
                op.lastSeenAt?.let { nowMs - it.toDate().time <= VoxLineConstants.STALE_PRESENCE_MS } ?: false
            }
            .sortedByDescending { it.lastSeenAt ?: Timestamp(0, 0) }
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  fun observeChannelFloor(): Flow<ChannelFloor?> = flow {
    val uid = requireUserId()
    val path = "channels/${VoxLineConstants.OPEN_CHANNEL_ID}"
    emitAll(
      db.document(path)
        .snapshots()
        .map { snapshot ->
          if (snapshot.exists()) {
            snapshot.toObject(ChannelFloor::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          } else {
            null
          }
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.GET, path)
          }
          throw error
        }
    )
  }

  fun observeTransmissions(): Flow<List<TransmissionRecord>> = flow {
    val uid = requireUserId()
    val path = "channels/${VoxLineConstants.OPEN_CHANNEL_ID}/transmissions"
    emitAll(
      db.collection(path)
        .whereGreaterThan("startedAt", Timestamp(0, 0))
        .orderBy("startedAt", Query.Direction.DESCENDING)
        .limit(25)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            TransmissionRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  fun observeAudioChunks(txId: String): Flow<List<AudioChunk>> = flow {
    val uid = requireUserId()
    require(txId.isNotBlank()) { "txId must not be blank" }
    val path = "channels/${VoxLineConstants.OPEN_CHANNEL_ID}/transmissions/$txId/chunks"
    emitAll(
      db.collection(path)
        .whereEqualTo("txId", txId)
        .snapshots()
        .map { snapshot ->
          snapshot
            .toObjects(AudioChunk::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.seq }
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  suspend fun ensureChannelInitialized(): Result<Unit> {
    val channelPath = "channels/${VoxLineConstants.OPEN_CHANNEL_ID}"
    return try {
      requireUserId()
      val channelRef = db.document(channelPath)
      val snap = channelRef.get().await()
      if (!snap.exists()) {
        val initData =
          mapOf(
            "channelId" to VoxLineConstants.OPEN_CHANNEL_ID,
            "frequencyMhz" to VoxLineConstants.OPEN_FREQUENCY_MHZ,
            "floorStatus" to FloorStatus.IDLE.name,
            "speakerUid" to "",
            "speakerName" to "",
            "speakerPhoto" to "",
            "activeTransmissionId" to "",
            "floorStartedAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        channelRef.set(initData).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, channelPath)
      Result.failure(e)
    }
  }

  suspend fun upsertOperatorProfile(
    callSign: String,
    photoBase64: String,
    status: OperatorStatus = OperatorStatus.STANDBY,
  ): Result<Unit> {
    val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
    val docPath = "operators/$uid"
    return try {
      val cleanName = sanitizeCallSign(callSign)
      require(cleanName.length >= VoxLineConstants.MIN_CALL_SIGN_LEN) {
        "Call sign must be at least ${VoxLineConstants.MIN_CALL_SIGN_LEN} characters"
      }
      val cleanPhoto = sanitizePhoto(photoBase64)
      val docRef = db.collection("operators").document(uid)
      val existing = docRef.get().await()
      if (!existing.exists()) {
        val createPayload =
          mapOf(
            "userId" to uid,
            "callSign" to cleanName,
            "photoBase64" to cleanPhoto,
            "status" to status.name,
            "activeChannel" to VoxLineConstants.OPEN_FREQUENCY_MHZ,
            "lastSeenAt" to FieldValue.serverTimestamp(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        docRef.set(createPayload).await()
      } else {
        val updatePayload =
          mapOf(
            "callSign" to cleanName,
            "photoBase64" to cleanPhoto,
            "status" to status.name,
            "activeChannel" to VoxLineConstants.OPEN_FREQUENCY_MHZ,
            "lastSeenAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        docRef.update(updatePayload).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateOperatorStatus(status: OperatorStatus): Result<Unit> {
    val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
    val docPath = "operators/$uid"
    return try {
      db.collection("operators")
        .document(uid)
        .update(
          mapOf(
            "status" to status.name,
            "lastSeenAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  /**
   * Persists the FCM registration token on the operator doc so the server can wake this
   * device for an incoming transmission. Best-effort: silently no-ops if the operator profile
   * does not yet exist (the token is re-sent on the next onNewToken / app start).
   */
  suspend fun updateFcmToken(token: String): Result<Unit> {
    val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
    if (token.isBlank() || token.length > 4096) return Result.failure(IllegalArgumentException("Invalid token"))
    return try {
      db.collection("operators")
        .document(uid)
        .update(
          mapOf(
            "fcmToken" to token,
            "lastSeenAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      // Not fatal — the profile may not exist yet.
      Result.failure(e)
    }
  }

  suspend fun acquireFloor(callSign: String, photoBase64: String): FloorAcquireResult {
    val channelPath = "channels/${VoxLineConstants.OPEN_CHANNEL_ID}"
    return try {
      val uid = requireUserId()
      val cleanName = sanitizeCallSign(callSign)
      require(cleanName.length >= VoxLineConstants.MIN_CALL_SIGN_LEN) {
        "Call sign must be at least ${VoxLineConstants.MIN_CALL_SIGN_LEN} characters"
      }
      val cleanPhoto = sanitizePhoto(photoBase64)
      val channelRef = db.document(channelPath)
      val txRef = db.collection("$channelPath/transmissions").document()
      val txId = txRef.id

      val outcome =
        db.runTransaction { transaction ->
          val snap = transaction.get(channelRef)
          val currentStatus = snap.getString("floorStatus") ?: FloorStatus.IDLE.name
          val currentSpeakerUid = snap.getString("speakerUid") ?: ""
          val currentSpeakerName = snap.getString("speakerName") ?: "Operator"
          val floorStartedAt = snap.getTimestamp("floorStartedAt")

          val isStale =
            floorStartedAt != null &&
              (Date().time - floorStartedAt.toDate().time) > VoxLineConstants.STALE_FLOOR_LEASE_MS

          val canAcquire =
            !snap.exists() ||
              currentStatus == FloorStatus.IDLE.name ||
              currentSpeakerUid == uid ||
              isStale

          if (!canAcquire) {
            return@runTransaction FloorAcquireResult.Busy(currentSpeakerName, currentSpeakerUid)
          }

          val floorPayload =
            mapOf(
              "channelId" to VoxLineConstants.OPEN_CHANNEL_ID,
              "frequencyMhz" to VoxLineConstants.OPEN_FREQUENCY_MHZ,
              "floorStatus" to FloorStatus.ACTIVE.name,
              "speakerUid" to uid,
              "speakerName" to cleanName,
              "speakerPhoto" to cleanPhoto,
              "activeTransmissionId" to txId,
              "floorStartedAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          if (!snap.exists()) {
            transaction.set(channelRef, floorPayload)
          } else {
            transaction.update(
              channelRef,
              mapOf(
                "floorStatus" to FloorStatus.ACTIVE.name,
                "speakerUid" to uid,
                "speakerName" to cleanName,
                "speakerPhoto" to cleanPhoto,
                "activeTransmissionId" to txId,
                "floorStartedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }

          val txPayload =
            mapOf(
              "channelId" to VoxLineConstants.OPEN_CHANNEL_ID,
              "speakerUid" to uid,
              "speakerName" to cleanName,
              "speakerPhoto" to cleanPhoto,
              "status" to TransmissionStatus.ACTIVE.name,
              "durationMs" to 0L,
              "audioPreviewBase64" to "",
              "startedAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          transaction.set(txRef, txPayload)

          FloorAcquireResult.Granted(txId)
        }.await()

      outcome
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, channelPath)
      FloorAcquireResult.Failed(e.localizedMessage ?: "Failed to acquire frequency floor")
    }
  }

  suspend fun uploadAudioChunk(txId: String, seq: Int, adpcmBase64: String): Result<Unit> {
    val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
    val chunkId = "c_${seq.toString().padStart(5, '0')}"
    val path = "channels/${VoxLineConstants.OPEN_CHANNEL_ID}/transmissions/$txId/chunks/$chunkId"
    return try {
      require(txId.isNotBlank()) { "txId cannot be blank" }
      require(adpcmBase64.isNotBlank() && adpcmBase64.length <= 16384) {
        "Invalid chunk size"
      }
      db.document(path)
        .set(
          mapOf(
            "txId" to txId,
            "speakerUid" to uid,
            "seq" to seq,
            "pcmAdpcmBase64" to adpcmBase64,
            "createdAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun releaseFloorAndFinalize(
    txId: String?,
    durationMs: Long,
    audioPreviewBase64: String,
  ): Result<Unit> {
    val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
    val channelPath = "channels/${VoxLineConstants.OPEN_CHANNEL_ID}"
    return try {
      val clampedDuration = durationMs.coerceIn(0L, 65_000L)
      val safePreview =
        if (audioPreviewBase64.length <= 350_000) audioPreviewBase64 else audioPreviewBase64.take(350_000)

      if (!txId.isNullOrBlank()) {
        val txRef = db.document("$channelPath/transmissions/$txId")
        try {
          txRef.update(
            mapOf(
              "status" to TransmissionStatus.COMPLETED.name,
              "durationMs" to clampedDuration,
              "audioPreviewBase64" to safePreview,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          ).await()
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          handleFirestoreError(e, OperationType.UPDATE, txRef.path)
        }
      }

      val channelRef = db.document(channelPath)
      db.runTransaction { transaction ->
        val snap = transaction.get(channelRef)
        if (snap.exists() && snap.getString("speakerUid") == uid) {
          transaction.update(
            channelRef,
            mapOf(
              "floorStatus" to FloorStatus.IDLE.name,
              "speakerUid" to "",
              "speakerName" to "",
              "speakerPhoto" to "",
              "activeTransmissionId" to "",
              "floorStartedAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
      }.await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, channelPath)
      Result.failure(e)
    }
  }
}
