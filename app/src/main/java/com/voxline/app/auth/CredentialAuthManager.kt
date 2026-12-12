package com.voxline.app.auth

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Generates a fresh, high-entropy nonce for a single Google sign-in request (L2). The raw value is
 * random per request; we pass its SHA-256 hash to the credential request, and Google echoes it back
 * inside the signed ID token, which lets the verifier reject replayed/injected tokens.
 */
private fun generateSignInNonce(): String {
  val bytes = ByteArray(32)
  SecureRandom().nextBytes(bytes)
  val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
  return digest.joinToString("") { "%02x".format(it) }
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
  val listener = FirebaseAuth.AuthStateListener { auth ->
    trySend(auth.currentUser)
  }
  addAuthStateListener(listener)
  awaitClose { removeAuthStateListener(listener) }
}

/**
 * Resolves the Google Web OAuth client id that the google-services plugin generates
 * (`R.string.default_web_client_id`) at runtime instead of at compile time.
 *
 * On a clean checkout there is no `google-services.json`, so that resource is never
 * generated. Referencing `R.string.default_web_client_id` directly is a compile-time
 * symbol and makes the whole module fail to compile. Looking it up by name keeps the
 * project building and running without any secret file; Google Sign-In then simply
 * reports a missing configuration, which callers already handle gracefully. When a real
 * `google-services.json` is added, the generated resource is found here automatically.
 */
private fun resolveWebClientId(context: Context): String? {
  val resId = context.resources.getIdentifier(
    "default_web_client_id",
    "string",
    context.packageName,
  )
  return if (resId == 0) null else context.getString(resId).takeIf { it.isNotBlank() }
}

fun attemptAutoSignIn(
  context: Context,
  credentialManager: CredentialManager,
  onAuthSuccess: () -> Unit,
  onUnauthenticated: () -> Unit,
  scope: CoroutineScope,
) {
  if (Firebase.auth.currentUser != null) {
    onAuthSuccess()
    return
  }
  val clientId = resolveWebClientId(context) ?: run {
    onUnauthenticated()
    return
  }
  val googleIdOption = GetGoogleIdOption.Builder()
    .setFilterByAuthorizedAccounts(true)
    .setServerClientId(clientId)
    .setAutoSelectEnabled(true)
    .setNonce(generateSignInNonce())
    .build()
  val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()
  scope.launch {
    try {
      val cred = credentialManager.getCredential(context, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        onAuthSuccess()
      } else {
        onUnauthenticated()
      }
    } catch (_: Exception) {
      onUnauthenticated()
    }
  }
}

/**
 * Enters the radio net with Firebase **anonymous auth** (C3). This honors the product spec — a
 * call sign + photo with no Google wall — and still yields a stable `uid` that satisfies the
 * Firestore rules. Google sign-in remains available as an optional, stronger identity; a later
 * build can `linkWithCredential` an anonymous account to Google without losing the uid.
 *
 * Requires the Anonymous provider to be enabled in the Firebase console (documented deploy step).
 */
fun signInAnonymously(
  onAuthSuccess: () -> Unit,
  onAuthError: (String) -> Unit,
  scope: CoroutineScope,
) {
  if (Firebase.auth.currentUser != null) {
    onAuthSuccess()
    return
  }
  scope.launch {
    try {
      Firebase.auth.signInAnonymously().await()
      onAuthSuccess()
    } catch (e: Exception) {
      Log.e("Auth", "Anonymous sign-in failed", e)
      onAuthError(e.localizedMessage ?: "Could not enter the net")
    }
  }
}

fun onGoogleSignInClicked(
  context: Context,
  credentialManager: CredentialManager,
  onAuthSuccess: () -> Unit,
  onAuthError: (String) -> Unit,
  scope: CoroutineScope,
  onAuthCancelled: () -> Unit = {},
) {
  val clientId = resolveWebClientId(context) ?: run {
    onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
    return
  }
  val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId)
    .setNonce(generateSignInNonce())
    .build()
  val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
  scope.launch {
    try {
      val activityContext = context as? Activity
      if (activityContext == null) {
        onAuthError("Unable to launch Google Sign-In without an Activity context")
        return@launch
      }
      val cred = credentialManager.getCredential(activityContext, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        onAuthSuccess()
      } else {
        onAuthError("Unexpected credential type returned by Google Sign-In")
      }
    } catch (e: GetCredentialCancellationException) {
      Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
      onAuthCancelled()
    } catch (e: Exception) {
      Log.e("Auth", "Google Sign-In failed", e)
      onAuthError(e.localizedMessage ?: "Sign in failed")
    }
  }
}

fun signOut(
  credentialManager: CredentialManager,
  scope: CoroutineScope,
  onBeforeSignOut: suspend () -> Unit = {},
  onSignOutComplete: () -> Unit = {},
) {
  scope.launch {
    withContext(NonCancellable) {
      try {
        onBeforeSignOut()
      } catch (e: Exception) {
        Log.w("Auth", "Cleanup before sign-out warning: ${e.message}")
      }
      try {
        credentialManager.clearCredentialState(ClearCredentialStateRequest())
      } catch (e: Exception) {
        Log.w("Auth", "Failed to clear credential state: ${e.message}")
      } finally {
        Firebase.auth.signOut()
        onSignOutComplete()
      }
    }
  }
}
