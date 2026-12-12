package com.voxline.app.data.firebase

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestoreException
import com.voxline.app.BuildConfig
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

enum class OperationType(val value: String) {
  CREATE("create"),
  UPDATE("update"),
  DELETE("delete"),
  LIST("list"),
  GET("get"),
  WRITE("write"),
}

/**
 * Builds a compact, **PII-free** diagnostic for a Firestore failure and logs it only in debug
 * builds (M2). Previously this logged the signed-in user's uid, email and provider emails to
 * logcat on every error — readable by any app with log access on older devices. We now log only
 * the Firestore error code, the operation, and the collection path (identifiers, not personal
 * data), and never the user's identity.
 */
fun handleFirestoreError(
  exception: Throwable,
  operationType: OperationType,
  path: String?,
): String {
  val causes = generateSequence(exception) { it.cause }
  val rootError =
    causes.firstOrNull { it is FirebaseFirestoreException }
      ?: causes.firstOrNull { it !is CancellationException }
      ?: exception

  val code = (rootError as? FirebaseFirestoreException)?.code?.name ?: "UNKNOWN"

  val errorInfoJson =
    JSONObject().apply {
      put("code", code)
      put("operationType", operationType.value)
      put("path", path)
    }

  val jsonString = errorInfoJson.toString()
  if (BuildConfig.DEBUG) {
    Log.e("FirestoreError", "Firestore $operationType failed: $jsonString")
  }
  return jsonString
}
