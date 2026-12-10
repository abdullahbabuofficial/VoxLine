package com.voxline.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.voxline.app.R
import com.voxline.app.data.model.LocalOperatorDraft
import com.voxline.app.data.model.OperatorPresence
import com.voxline.app.data.model.OperatorStatus
import com.voxline.app.data.model.RadioSettings
import com.voxline.app.data.model.TransceiverMode
import com.voxline.app.data.model.UiState
import com.voxline.app.ui.TransceiverUiModel
import com.voxline.app.ui.VoxLineViewModel
import com.voxline.app.ui.components.FrequencyStatusDeck
import com.voxline.app.ui.components.OperatorAvatar
import com.voxline.app.ui.components.OscilloscopeMeter
import com.voxline.app.service.VoxLineRadioService
import com.voxline.app.ui.components.TacticalPttActuator
import com.voxline.app.ui.theme.VoxLineTokens
import com.google.firebase.messaging.FirebaseMessaging

private enum class ActiveSheet {
  NONE,
  PROFILE,
  CONTROLS,
  LOG,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransceiverScreen(
  viewModel: VoxLineViewModel,
  draft: LocalOperatorDraft,
  onSignOut: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = VoxLineTokens.palette
  val context = LocalContext.current

  val uiState by viewModel.transceiverState.collectAsStateWithLifecycle()
  val settings by viewModel.radioSettings.collectAsStateWithLifecycle()
  val waveform by viewModel.waveform.collectAsStateWithLifecycle()
  val amplitude by viewModel.amplitude.collectAsStateWithLifecycle()
  val dbLevel by viewModel.dbLevel.collectAsStateWithLifecycle()
  val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
  val actionError by viewModel.actionError.collectAsStateWithLifecycle()
  val isSavingProfile by viewModel.isSubmittingProfile.collectAsStateWithLifecycle()

  var hasMicPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    )
  }
  var micPermissionRequestedOnce by remember { mutableStateOf(false) }

  val micPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { granted ->
    hasMicPermission = granted
    micPermissionRequestedOnce = true
  }

  val permanentlyDenied = remember(hasMicPermission, micPermissionRequestedOnce) {
    !hasMicPermission &&
      micPermissionRequestedOnce &&
      (context as? Activity)?.let { !ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO) } == true
  }

  // Re-read the mic permission every time the screen resumes, so granting it in App Settings
  // (via the deep link) is reflected immediately without restarting the app (H2).
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        hasMicPermission = ContextCompat.checkSelfPermission(
          context,
          Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  var activeSheet by remember { mutableStateOf(ActiveSheet.NONE) }
  val snackbarHostState = remember { SnackbarHostState() }
  val focusRequester = remember { FocusRequester() }

  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { /* result handled by the system notification state */ }

  // Going on-channel: start the always-on foreground monitor so transmissions are heard with
  // the screen off / app closed, request notification permission (Android 13+), and register
  // this device's FCM token for dead-process wake (P2).
  LaunchedEffect(Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    runCatching { VoxLineRadioService.start(context) }
    runCatching {
      FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
        viewModel.registerFcmToken(token)
      }
    }
  }

  LaunchedEffect(actionError) {
    val msg = actionError
    if (msg != null) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearError()
    }
  }

  LaunchedEffect(Unit) {
    runCatching { focusRequester.requestFocus() }
  }

  val shareInvite: () -> Unit = {
    val shareText = context.getString(R.string.invite_share_text)
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_TEXT, shareText)
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.invite_crew_cta)))
  }

  Scaffold(
    modifier = modifier
      .fillMaxSize()
      .background(palette.canvas)
      .focusRequester(focusRequester)
      .focusable()
      .onPreviewKeyEvent { event ->
        if (event.key == Key.Spacebar && activeSheet == ActiveSheet.NONE) {
          when (event.type) {
            KeyEventType.KeyDown -> {
              viewModel.onPttPressed(hasMicPermission) {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
              }
              true
            }
            KeyEventType.KeyUp -> {
              viewModel.onPttReleased()
              true
            }
            else -> false
          }
        } else false
      },
    containerColor = palette.canvas,
    contentWindowInsets = WindowInsets.safeDrawing,
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
    ) {
      // Compact 52dp Tactical Top Bar
      TopTransceiverBar(
        draft = draft,
        onShareClick = shareInvite,
        onControlsClick = { activeSheet = ActiveSheet.CONTROLS },
        onProfileClick = { activeSheet = ActiveSheet.PROFILE },
      )

      AnimatedVisibility(visible = !isOnline) {
        Surface(
          color = palette.alertRedGlow,
          border = BorderStroke(1.dp, palette.alertRed.copy(alpha = 0.5f)),
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
          shape = MaterialTheme.shapes.small,
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = palette.alertRed, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.status_offline),
              style = MaterialTheme.typography.labelSmall,
              color = palette.textPrimary,
            )
          }
        }
      }

      when (val state = uiState) {
        is UiState.Loading -> {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              CircularProgressIndicator(color = palette.txOrange)
              Spacer(modifier = Modifier.height(12.dp))
              Text(
                text = "SYNCING FREQUENCY...",
                style = MaterialTheme.typography.labelLarge,
                color = palette.textSecondary,
              )
            }
          }
        }
        is UiState.Error -> {
          Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Surface(
              color = palette.surface,
              border = BorderStroke(1.dp, palette.alertRed.copy(alpha = 0.5f)),
              shape = MaterialTheme.shapes.medium,
            ) {
              Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text(
                  text = "FREQUENCY SYNC ERROR",
                  style = MaterialTheme.typography.titleLarge,
                  color = palette.alertRed,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                  text = state.message,
                  style = MaterialTheme.typography.bodyMedium,
                  color = palette.textSecondary,
                  textAlign = TextAlign.Center,
                )
              }
            }
          }
        }
        is UiState.Success -> {
          val model = state.data
          BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            if (maxWidth >= 840.dp) {
              // Tablet / Foldable / Desktop 3-Column Dispatch Console
              ExpandedDispatchLayout(
                model = model,
                draft = draft,
                settings = settings,
                waveform = waveform,
                amplitude = amplitude,
                dbLevel = dbLevel,
                hasMicPermission = hasMicPermission,
                permanentlyDenied = permanentlyDenied,
                currentUserId = viewModel.currentUserId,
                onRequestMicPermission = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                onPttPress = {
                  viewModel.onPttPressed(hasMicPermission) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                  }
                },
                onPttRelease = { viewModel.onPttReleased() },
                onShareInvite = shareInvite,
                onProfileClick = { activeSheet = ActiveSheet.PROFILE },
                onVolumeChange = viewModel::setVolume,
                onMuteToggle = viewModel::toggleMute,
                onSfxToggle = viewModel::toggleSfx,
                onHapticsToggle = viewModel::toggleHaptics,
                onMicMonitorToggle = { enabled ->
                  viewModel.toggleMicMonitor(enabled, hasMicPermission) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                  }
                },
                onReplayClick = viewModel::replayTransmission,
              )
            } else {
              // Mobile Handset Ergonomic Thumb-Zone Layout
              CompactHandsetLayout(
                model = model,
                draft = draft,
                waveform = waveform,
                amplitude = amplitude,
                dbLevel = dbLevel,
                hasMicPermission = hasMicPermission,
                permanentlyDenied = permanentlyDenied,
                currentUserId = viewModel.currentUserId,
                onRequestMicPermission = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                onPttPress = {
                  viewModel.onPttPressed(hasMicPermission) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                  }
                },
                onPttRelease = { viewModel.onPttReleased() },
                onOpenLogSheet = { activeSheet = ActiveSheet.LOG },
                onOpenControlsSheet = { activeSheet = ActiveSheet.CONTROLS },
              )
            }
          }
        }
      }
    }
  }

  if (activeSheet != ActiveSheet.NONE) {
    ModalBottomSheet(
      onDismissRequest = { activeSheet = ActiveSheet.NONE },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = palette.surface,
      contentColor = palette.textPrimary,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp)
      ) {
        when (activeSheet) {
          ActiveSheet.PROFILE -> {
            OperatorProfileContent(
              initialCallSign = draft.callSign,
              initialPhotoBase64 = draft.photoBase64,
              isSaving = isSavingProfile,
              onSaveProfile = { callSign, photo ->
                viewModel.submitOperatorProfile(callSign, photo) {
                  activeSheet = ActiveSheet.NONE
                }
              },
              onSignOut = {
                activeSheet = ActiveSheet.NONE
                onSignOut()
              },
            )
          }
          ActiveSheet.CONTROLS -> {
            RadioControlsContent(
              settings = settings,
              dbLevel = dbLevel,
              hasMicPermission = hasMicPermission,
              onVolumeChange = viewModel::setVolume,
              onMuteToggle = viewModel::toggleMute,
              onSfxToggle = viewModel::toggleSfx,
              onHapticsToggle = viewModel::toggleHaptics,
              onMicMonitorToggle = { enabled ->
                viewModel.toggleMicMonitor(enabled, hasMicPermission) {
                  micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
              },
            )
          }
          ActiveSheet.LOG -> {
            val logs = (uiState as? UiState.Success)?.data?.transmissions.orEmpty()
            val replayingId = (uiState as? UiState.Success)?.data?.replayingTxId
            TransmissionLogContent(
              transmissions = logs,
              replayingTxId = replayingId,
              onReplayClick = viewModel::replayTransmission,
            )
          }
          ActiveSheet.NONE -> {}
        }
      }
    }
  }
}

@Composable
private fun TopTransceiverBar(
  draft: LocalOperatorDraft,
  onShareClick: () -> Unit,
  onControlsClick: () -> Unit,
  onProfileClick: () -> Unit,
) {
  val palette = VoxLineTokens.palette
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(56.dp)
      .padding(horizontal = 16.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier = Modifier
          .size(30.dp)
          .clip(CircleShape)
          .background(palette.txOrange),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.Radio,
          contentDescription = null,
          tint = palette.textPrimary,
          modifier = Modifier.size(18.dp),
        )
      }
      Spacer(modifier = Modifier.width(10.dp))
      Text(
        text = stringResource(R.string.app_name).uppercase(),
        style = MaterialTheme.typography.titleLarge,
        color = palette.textPrimary,
      )
    }

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      IconButton(
        onClick = onShareClick,
        modifier = Modifier.size(48.dp).testTag("share_frequency_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Share,
          contentDescription = stringResource(R.string.invite_crew_cta),
          tint = palette.textSecondary,
        )
      }
      IconButton(
        onClick = onControlsClick,
        modifier = Modifier.size(48.dp).testTag("open_controls_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = stringResource(R.string.cd_controls_button),
          tint = palette.textSecondary,
        )
      }
      Box(
        modifier = Modifier
          .size(48.dp)
          .clip(CircleShape)
          .clickable(onClick = onProfileClick)
          .testTag("open_profile_button"),
        contentAlignment = Alignment.Center,
      ) {
        OperatorAvatar(
          photoBase64 = draft.photoBase64,
          callSign = draft.callSign,
          size = 34.dp,
          ringColor = palette.hairlineStrong,
          ringWidth = 1.dp,
        )
      }
    }
  }
}

@Composable
private fun CompactHandsetLayout(
  model: TransceiverUiModel,
  draft: LocalOperatorDraft,
  waveform: List<Float>,
  amplitude: Float,
  dbLevel: Float,
  hasMicPermission: Boolean,
  permanentlyDenied: Boolean,
  currentUserId: String,
  onRequestMicPermission: () -> Unit,
  onPttPress: () -> Unit,
  onPttRelease: () -> Unit,
  onOpenLogSheet: () -> Unit,
  onOpenControlsSheet: () -> Unit,
) {
  val palette = VoxLineTokens.palette
  val elapsed = when (model.mode) {
    TransceiverMode.TRANSMITTING -> model.txElapsedMs
    TransceiverMode.RECEIVING -> model.rxElapsedMs
    else -> 0L
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp)
      .padding(bottom = 12.dp),
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(
      modifier = Modifier
        .weight(1f)
        .verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (!hasMicPermission) {
        MicrophonePermissionBanner(
          permanentlyDenied = permanentlyDenied,
          onRequestPermission = onRequestMicPermission,
        )
      }

      FrequencyStatusDeck(
        mode = model.mode,
        elapsedMs = elapsed,
        dbLevel = dbLevel,
        onlineCount = model.operators.size.coerceAtLeast(1),
      )

      ActiveSpeakerSpotlight(
        model = model,
        draft = draft,
      )

      OscilloscopeMeter(
        waveform = waveform,
        mode = model.mode,
      )

      // Online Operators Strip
      Column {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.active_operators_title),
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary,
          )
          Text(
            text = "${model.operators.size} TUNED IN",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textDim,
          )
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (model.operators.size <= 1) {
          Surface(
            color = palette.surface,
            shape = MaterialTheme.shapes.small,
            border = BorderStroke(1.dp, palette.hairline),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = stringResource(R.string.operators_empty),
              style = MaterialTheme.typography.bodyMedium,
              color = palette.textSecondary,
              modifier = Modifier.padding(12.dp),
            )
          }
        } else {
          LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
          ) {
            items(model.operators, key = { it.userId }) { op ->
              OperatorChip(
                operator = op,
                isSelf = op.userId == currentUserId,
                isSpeaking = (model.mode == TransceiverMode.RECEIVING && op.userId == model.activeSpeakerUid) ||
                  (model.mode == TransceiverMode.TRANSMITTING && op.userId == currentUserId),
              )
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(8.dp))

    // Bottom Thumb Zone: Quick Utility Triggers + Oversized Recessed PTT Actuator
    Column(
      modifier = Modifier.fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedButton(
          onClick = onOpenLogSheet,
          modifier = Modifier.height(44.dp).testTag("open_log_sheet_button"),
          border = BorderStroke(1.dp, palette.hairlineStrong),
          shape = MaterialTheme.shapes.small,
        ) {
          Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.textSecondary)
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "LOG (${model.transmissions.size})",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textPrimary,
          )
        }

        OutlinedButton(
          onClick = onOpenControlsSheet,
          modifier = Modifier.height(44.dp).testTag("open_controls_pill_button"),
          border = BorderStroke(1.dp, palette.hairlineStrong),
          shape = MaterialTheme.shapes.small,
        ) {
          Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.textSecondary)
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "RADIO",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textPrimary,
          )
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      TacticalPttActuator(
        mode = model.mode,
        amplitude = amplitude,
        onPress = onPttPress,
        onRelease = onPttRelease,
        diameter = 152.dp,
      )
    }
  }
}

@Composable
private fun ExpandedDispatchLayout(
  model: TransceiverUiModel,
  draft: LocalOperatorDraft,
  settings: RadioSettings,
  waveform: List<Float>,
  amplitude: Float,
  dbLevel: Float,
  hasMicPermission: Boolean,
  permanentlyDenied: Boolean,
  currentUserId: String,
  onRequestMicPermission: () -> Unit,
  onPttPress: () -> Unit,
  onPttRelease: () -> Unit,
  onShareInvite: () -> Unit,
  onProfileClick: () -> Unit,
  onVolumeChange: (Float) -> Unit,
  onMuteToggle: (Boolean) -> Unit,
  onSfxToggle: (Boolean) -> Unit,
  onHapticsToggle: (Boolean) -> Unit,
  onMicMonitorToggle: (Boolean) -> Unit,
  onReplayClick: (com.voxline.app.data.model.TransmissionRecord) -> Unit,
) {
  val palette = VoxLineTokens.palette
  val elapsed = when (model.mode) {
    TransceiverMode.TRANSMITTING -> model.txElapsedMs
    TransceiverMode.RECEIVING -> model.rxElapsedMs
    else -> 0L
  }

  Row(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 20.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // Left Column: Online Operators Roster + Self Card + Invite
    Surface(
      modifier = Modifier.weight(1f).fillMaxHeight(),
      color = palette.surface,
      shape = MaterialTheme.shapes.medium,
      border = BorderStroke(1.dp, palette.hairline),
    ) {
      Column(modifier = Modifier.padding(16.dp).fillMaxSize()) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.active_operators_title),
            style = MaterialTheme.typography.titleLarge,
            color = palette.textPrimary,
          )
          Text(
            text = "${model.operators.size}",
            style = MaterialTheme.typography.labelMedium,
            color = palette.txOrange,
          )
        }
        Spacer(modifier = Modifier.height(12.dp))

        // Self Profile Card
        Surface(
          color = palette.surfaceElevated,
          shape = MaterialTheme.shapes.small,
          border = BorderStroke(1.dp, palette.hairlineStrong),
          modifier = Modifier.fillMaxWidth().clickable(onClick = onProfileClick),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OperatorAvatar(
              photoBase64 = draft.photoBase64,
              callSign = draft.callSign,
              size = 44.dp,
              ringColor = if (model.mode == TransceiverMode.TRANSMITTING) palette.txOrange else palette.standbyGreen,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = draft.callSign,
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "YOU · EDIT PROFILE",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
              )
            }
          }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(model.operators.filter { it.userId != currentUserId }, key = { it.userId }) { op ->
            val speaking = model.mode == TransceiverMode.RECEIVING && op.userId == model.activeSpeakerUid
            Surface(
              color = palette.surfaceRecessed,
              shape = MaterialTheme.shapes.small,
              border = BorderStroke(1.dp, if (speaking) palette.rxAmber.copy(alpha = 0.6f) else palette.hairline),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                OperatorAvatar(
                  photoBase64 = op.photoBase64,
                  callSign = op.callSign,
                  size = 38.dp,
                  ringColor = if (speaking) palette.rxAmber else null,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = op.callSign,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = if (speaking) "ON AIR" else op.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (speaking) palette.rxAmber else palette.textSecondary,
                  )
                }
              }
            }
          }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
          onClick = onShareInvite,
          modifier = Modifier.fillMaxWidth().height(48.dp),
          border = BorderStroke(1.dp, palette.hairlineStrong),
          shape = MaterialTheme.shapes.small,
        ) {
          Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(stringResource(R.string.invite_crew_cta).uppercase(), style = MaterialTheme.typography.labelLarge)
        }
      }
    }

    // Center Column: Primary Transceiver Deck
    Column(
      modifier = Modifier
        .weight(1.25f)
        .fillMaxHeight()
        .verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      if (!hasMicPermission) {
        MicrophonePermissionBanner(
          permanentlyDenied = permanentlyDenied,
          onRequestPermission = onRequestMicPermission,
        )
      }

      FrequencyStatusDeck(
        mode = model.mode,
        elapsedMs = elapsed,
        dbLevel = dbLevel,
        onlineCount = model.operators.size.coerceAtLeast(1),
      )

      ActiveSpeakerSpotlight(
        model = model,
        draft = draft,
      )

      OscilloscopeMeter(
        waveform = waveform,
        mode = model.mode,
      )

      Spacer(modifier = Modifier.height(4.dp))

      TacticalPttActuator(
        mode = model.mode,
        amplitude = amplitude,
        onPress = onPttPress,
        onRelease = onPttRelease,
        diameter = 168.dp,
      )

      Text(
        text = "HOLD PTT OR SPACEBAR TO BROADCAST",
        style = MaterialTheme.typography.labelSmall,
        color = palette.textDim,
      )
    }

    // Right Column: Transmission Log + Radio Controls
    Surface(
      modifier = Modifier.weight(1.05f).fillMaxHeight(),
      color = palette.surface,
      shape = MaterialTheme.shapes.medium,
      border = BorderStroke(1.dp, palette.hairline),
    ) {
      Column(
        modifier = Modifier
          .padding(16.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp),
      ) {
        TransmissionLogContent(
          transmissions = model.transmissions,
          replayingTxId = model.replayingTxId,
          onReplayClick = onReplayClick,
        )

        RadioControlsContent(
          settings = settings,
          dbLevel = dbLevel,
          hasMicPermission = hasMicPermission,
          onVolumeChange = onVolumeChange,
          onMuteToggle = onMuteToggle,
          onSfxToggle = onSfxToggle,
          onHapticsToggle = onHapticsToggle,
          onMicMonitorToggle = onMicMonitorToggle,
        )
      }
    }
  }
}

@Composable
private fun ActiveSpeakerSpotlight(
  model: TransceiverUiModel,
  draft: LocalOperatorDraft,
) {
  val palette = VoxLineTokens.palette
  val isTx = model.mode == TransceiverMode.TRANSMITTING
  val isRx = model.mode == TransceiverMode.RECEIVING
  val isBusy = model.mode == TransceiverMode.BUSY

  val spotlightName = when {
    isTx -> draft.callSign
    isRx -> model.activeSpeakerName.ifBlank { "Incoming Operator" }
    isBusy -> model.busyMessage ?: "Channel Busy"
    else -> draft.callSign
  }

  val spotlightPhoto = when {
    isRx -> model.activeSpeakerPhoto
    else -> draft.photoBase64
  }

  val subtitle = when {
    isTx -> "BROADCASTING LIVE ON 462.5625 MHz"
    isRx -> "RECEIVING AUDIO · OPEN FREQUENCY"
    isBusy -> "FLOOR LOCKED · WAIT FOR ROGER BEEP"
    else -> "MONITORING OPEN FREQUENCY · READY"
  }

  val accent = when {
    isTx -> palette.txOrange
    isRx -> palette.rxAmber
    isBusy -> palette.alertRed
    else -> palette.hairlineStrong
  }

  Surface(
    color = palette.surface,
    shape = MaterialTheme.shapes.medium,
    border = BorderStroke(1.dp, if (model.mode == TransceiverMode.STANDBY) palette.hairline else accent.copy(alpha = 0.55f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OperatorAvatar(
        photoBase64 = spotlightPhoto,
        callSign = spotlightName,
        size = 64.dp,
        ringColor = accent,
        ringWidth = 2.5.dp,
      )
      Spacer(modifier = Modifier.width(16.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = spotlightName,
          style = MaterialTheme.typography.headlineMedium,
          color = palette.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = if (model.mode == TransceiverMode.STANDBY) palette.textSecondary else accent,
        )
      }
    }
  }
}

@Composable
private fun OperatorChip(
  operator: OperatorPresence,
  isSelf: Boolean,
  isSpeaking: Boolean,
) {
  val palette = VoxLineTokens.palette
  val ringColor = when {
    isSpeaking && isSelf -> palette.txOrange
    isSpeaking -> palette.rxAmber
    operator.statusEnum() == OperatorStatus.TRANSMITTING -> palette.rxAmber
    else -> palette.standbyGreen.copy(alpha = 0.65f)
  }

  Surface(
    color = palette.surface,
    shape = MaterialTheme.shapes.small,
    border = BorderStroke(1.dp, if (isSpeaking) ringColor else palette.hairline),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp).width(78.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      OperatorAvatar(
        photoBase64 = operator.photoBase64,
        callSign = operator.callSign,
        size = 44.dp,
        ringColor = ringColor,
        ringWidth = 2.dp,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = if (isSelf) "${operator.callSign} (You)" else operator.callSign,
        style = MaterialTheme.typography.labelSmall,
        color = palette.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
