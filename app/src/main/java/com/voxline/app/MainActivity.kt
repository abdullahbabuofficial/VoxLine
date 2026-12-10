package com.voxline.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.voxline.app.audio.RadioAudioEngine
import com.voxline.app.audio.TacticalHaptics
import com.voxline.app.auth.authStateFlow
import com.voxline.app.auth.signOut
import com.voxline.app.data.firebase.VoxLineRepository
import com.voxline.app.data.local.UserPreferencesRepository
import com.voxline.app.data.model.UiState
import com.voxline.app.network.ConnectivityObserver
import com.voxline.app.service.VoxLineRadioService
import com.voxline.app.ui.VoxLineViewModel
import com.voxline.app.ui.screens.AuthScreen
import com.voxline.app.ui.screens.OnboardingScreen
import com.voxline.app.ui.screens.TransceiverScreen
import com.voxline.app.ui.theme.ObsidianCanvas
import com.voxline.app.ui.theme.VoxLineTheme
import com.voxline.app.ui.theme.VoxLineTokens
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(ObsidianCanvas.toArgb()),
      navigationBarStyle = SystemBarStyle.dark(ObsidianCanvas.toArgb()),
    )
    setContent {
      VoxLineTheme {
        VoxLineApp()
      }
    }
  }
}

@Composable
fun VoxLineApp(auth: FirebaseAuth = Firebase.auth) {
  val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
  val user = currentUser

  if (user == null) {
    AuthScreen(onAuthSuccess = {})
  } else {
    val uid = user.uid
    val defaultName = user.displayName?.takeIf { it.isNotBlank() } ?: "OP-${uid.take(4).uppercase()}"
    key(uid) {
      AuthenticatedVoxLineFlow(
        currentUserId = uid,
        defaultDisplayName = defaultName,
      )
    }
  }
}

@Composable
private fun AuthenticatedVoxLineFlow(
  currentUserId: String,
  defaultDisplayName: String,
) {
  val palette = VoxLineTokens.palette
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  val viewModel: VoxLineViewModel = viewModel(
    key = currentUserId,
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY]) {
          "APPLICATION_KEY missing from CreationExtras"
        }
        val databaseId = app.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)
        val repository = VoxLineRepository(db)
        val prefsRepository = UserPreferencesRepository(app)
        val audioEngine = RadioAudioEngine(app)
        val haptics = TacticalHaptics(app)
        val connectivity = ConnectivityObserver(app)
        VoxLineViewModel(
          repository = repository,
          prefsRepository = prefsRepository,
          audioEngine = audioEngine,
          haptics = haptics,
          connectivityObserver = connectivity,
          currentUserId = currentUserId,
          defaultDisplayName = defaultDisplayName,
        )
      }
    },
  )

  val draftState by viewModel.operatorDraft.collectAsStateWithLifecycle()
  val isSubmitting by viewModel.isSubmittingProfile.collectAsStateWithLifecycle()
  val actionError by viewModel.actionError.collectAsStateWithLifecycle()

  val handleSignOut: () -> Unit = {
    VoxLineRadioService.stop(context)
    signOut(
      credentialManager = credentialManager,
      scope = scope,
      onBeforeSignOut = { viewModel.prepareForSignOut() },
    )
  }

  when (val draft = draftState) {
    is UiState.Loading -> {
      Box(
        modifier = Modifier.fillMaxSize().background(palette.canvas),
        contentAlignment = Alignment.Center,
      ) {
        CircularProgressIndicator(color = palette.txOrange)
      }
    }
    is UiState.Error -> {
      OnboardingScreen(
        defaultCallSign = defaultDisplayName,
        initialPhotoBase64 = "",
        isSubmitting = isSubmitting,
        errorMessage = draft.message,
        onSubmitProfile = { callSign, photo -> viewModel.submitOperatorProfile(callSign, photo) },
        onSignOutClick = handleSignOut,
      )
    }
    is UiState.Success -> {
      if (!draft.data.isOnboarded) {
        OnboardingScreen(
          defaultCallSign = draft.data.callSign.ifBlank { defaultDisplayName },
          initialPhotoBase64 = draft.data.photoBase64,
          isSubmitting = isSubmitting,
          errorMessage = actionError,
          onSubmitProfile = { callSign, photo -> viewModel.submitOperatorProfile(callSign, photo) },
          onSignOutClick = handleSignOut,
        )
      } else {
        TransceiverScreen(
          viewModel = viewModel,
          draft = draft.data,
          onSignOut = handleSignOut,
        )
      }
    }
  }
}
