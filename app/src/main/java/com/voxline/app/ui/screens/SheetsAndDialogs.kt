package com.voxline.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.voxline.app.R
import com.voxline.app.data.local.AvatarImageProcessor
import com.voxline.app.data.model.RadioSettings
import com.voxline.app.data.model.TransmissionRecord
import com.voxline.app.data.model.VoxLineConstants
import com.voxline.app.ui.components.OperatorAvatar
import com.voxline.app.ui.components.formatBurstShort
import com.voxline.app.ui.theme.MonoReadoutMedium
import com.voxline.app.ui.theme.VoxLineTokens
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RadioControlsContent(
  settings: RadioSettings,
  dbLevel: Float,
  hasMicPermission: Boolean,
  onVolumeChange: (Float) -> Unit,
  onMuteToggle: (Boolean) -> Unit,
  onSfxToggle: (Boolean) -> Unit,
  onHapticsToggle: (Boolean) -> Unit,
  onMicMonitorToggle: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = VoxLineTokens.palette

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Text(
      text = stringResource(R.string.radio_controls_title),
      style = MaterialTheme.typography.titleLarge,
      color = palette.textPrimary,
    )

    // Speaker Volume + Mute
    Surface(
      color = palette.surfaceElevated,
      shape = MaterialTheme.shapes.small,
      border = BorderStroke(1.dp, palette.hairline),
    ) {
      Column(modifier = Modifier.padding(14.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = { onMuteToggle(!settings.isMuted) },
              modifier = Modifier.size(48.dp).testTag("mute_speaker_button"),
            ) {
              Icon(
                imageVector = if (settings.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = if (settings.isMuted) "Unmute speaker" else "Mute speaker",
                tint = if (settings.isMuted) palette.alertRed else palette.textPrimary,
              )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = if (settings.isMuted) "Speaker Muted" else "Speaker Gain",
              style = MaterialTheme.typography.titleMedium,
              color = palette.textPrimary,
            )
          }
          Text(
            text = if (settings.isMuted) "0%" else "${(settings.outputVolume * 100).toInt()}%",
            style = MonoReadoutMedium,
            color = palette.textSecondary,
          )
        }
        Slider(
          value = if (settings.isMuted) 0f else settings.outputVolume,
          onValueChange = {
            if (settings.isMuted && it > 0.02f) onMuteToggle(false)
            onVolumeChange(it)
          },
          colors = SliderDefaults.colors(
            thumbColor = palette.txOrange,
            activeTrackColor = palette.txOrange,
            inactiveTrackColor = palette.surfaceRecessed,
          ),
          modifier = Modifier.fillMaxWidth().testTag("volume_slider"),
        )
      }
    }

    // Squelch & Roger Beep
    ControlToggleRow(
      icon = {
        Icon(
          imageVector = Icons.Rounded.GraphicEq,
          contentDescription = null,
          tint = palette.txOrange,
        )
      },
      title = "Squelch & Roger Beep",
      subtitle = "Synthesized key-up static and VHF end chirp",
      checked = settings.sfxEnabled,
      onCheckedChange = onSfxToggle,
      testTag = "sfx_toggle",
    )

    // Hardware Haptics
    ControlToggleRow(
      icon = {
        Icon(
          imageVector = Icons.Rounded.Vibration,
          contentDescription = null,
          tint = palette.rxAmber,
        )
      },
      title = "Tactile PTT Haptics",
      subtitle = "Mechanical key-up detent & busy rejection pulse",
      checked = settings.hapticsEnabled,
      onCheckedChange = onHapticsToggle,
      testTag = "haptics_toggle",
    )

    // Live Mic Input Check
    Surface(
      color = palette.surfaceElevated,
      shape = MaterialTheme.shapes.small,
      border = BorderStroke(
        1.dp,
        if (settings.micMonitorEnabled) palette.txOrange.copy(alpha = 0.55f) else palette.hairline,
      ),
    ) {
      Column(modifier = Modifier.padding(14.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Mic,
              contentDescription = null,
              tint = if (settings.micMonitorEnabled) palette.txOrange else palette.textSecondary,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
              Text(
                text = "Microphone Input Check",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
              )
              Text(
                text = if (hasMicPermission) "Local radio loopback · ${dbLevel.toInt()} dBFS" else "Requires microphone permission",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
              )
            }
          }
          Switch(
            checked = settings.micMonitorEnabled,
            onCheckedChange = onMicMonitorToggle,
            colors = SwitchDefaults.colors(
              checkedThumbColor = palette.textPrimary,
              checkedTrackColor = palette.txOrange,
            ),
            modifier = Modifier.testTag("mic_monitor_toggle"),
          )
        }
      }
    }
  }
}

@Composable
private fun ControlToggleRow(
  icon: @Composable () -> Unit,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  val palette = VoxLineTokens.palette
  Surface(
    color = palette.surfaceElevated,
    shape = MaterialTheme.shapes.small,
    border = BorderStroke(1.dp, palette.hairline),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        modifier = Modifier.weight(1f).padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        icon()
        Spacer(modifier = Modifier.width(12.dp))
        Column {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.textPrimary,
          )
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
          )
        }
      }
      Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
          checkedThumbColor = palette.textPrimary,
          checkedTrackColor = palette.txOrange,
        ),
        modifier = Modifier.testTag(testTag),
      )
    }
  }
}

@Composable
fun TransmissionLogContent(
  transmissions: List<TransmissionRecord>,
  replayingTxId: String?,
  onReplayClick: (TransmissionRecord) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = VoxLineTokens.palette
  val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.transmission_log_title),
        style = MaterialTheme.typography.titleLarge,
        color = palette.textPrimary,
      )
      Text(
        text = "${transmissions.size} BURSTS",
        style = MaterialTheme.typography.labelSmall,
        color = palette.textSecondary,
      )
    }
    Spacer(modifier = Modifier.height(10.dp))

    if (transmissions.isEmpty()) {
      Surface(
        color = palette.surfaceRecessed,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, palette.hairline),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = stringResource(R.string.transmissions_empty),
          style = MaterialTheme.typography.bodyMedium,
          color = palette.textSecondary,
          modifier = Modifier.padding(16.dp),
        )
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(transmissions, key = { it.id }) { tx ->
          val isReplaying = replayingTxId == tx.id
          val hasAudio = tx.audioPreviewBase64.isNotBlank()
          val timestampText = remember(tx.startedAt) {
            val date = tx.startedAt?.toDate() ?: Date()
            timeFormat.format(date)
          }

          Surface(
            color = palette.surfaceElevated,
            shape = MaterialTheme.shapes.small,
            border = BorderStroke(
              1.dp,
              if (isReplaying) palette.rxAmber.copy(alpha = 0.6f) else palette.hairline,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .then(
                if (hasAudio) {
                  Modifier.clickable { onReplayClick(tx) }
                } else Modifier
              ),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OperatorAvatar(
                photoBase64 = tx.speakerPhoto,
                callSign = tx.speakerName,
                size = 38.dp,
                ringColor = if (isReplaying) palette.rxAmber else null,
              )
              Spacer(modifier = Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = tx.speakerName.ifBlank { "Operator" },
                  style = MaterialTheme.typography.titleMedium,
                  color = palette.textPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "$timestampText · ${formatBurstShort(tx.durationMs)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = palette.textSecondary,
                )
              }
              if (hasAudio) {
                Box(
                  modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (isReplaying) palette.rxAmberGlow else palette.surfaceRecessed),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = if (isReplaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.cd_replay_transmission),
                    tint = if (isReplaying) palette.rxAmber else palette.textPrimary,
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun OperatorProfileContent(
  initialCallSign: String,
  initialPhotoBase64: String,
  isSaving: Boolean,
  onSaveProfile: (callSign: String, photoBase64: String) -> Unit,
  onSignOut: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = VoxLineTokens.palette
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var callSign by remember(initialCallSign) { mutableStateOf(initialCallSign) }
  var photoBase64 by remember(initialPhotoBase64) { mutableStateOf(initialPhotoBase64) }
  var isProcessingPhoto by remember { mutableStateOf(false) }
  var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    if (uri != null) {
      scope.launch {
        isProcessingPhoto = true
        AvatarImageProcessor.processUriToDataUri(context, uri)?.let { photoBase64 = it }
        isProcessingPhoto = false
      }
    }
  }

  val cameraLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.TakePicture()
  ) { success ->
    val uri = pendingCameraUri
    if (success && uri != null) {
      scope.launch {
        isProcessingPhoto = true
        AvatarImageProcessor.processUriToDataUri(context, uri)?.let { photoBase64 = it }
        isProcessingPhoto = false
      }
    }
  }

  Column(
    modifier = modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(
      text = stringResource(R.string.profile_sheet_title),
      style = MaterialTheme.typography.titleLarge,
      color = palette.textPrimary,
      modifier = Modifier.align(Alignment.Start),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Box(contentAlignment = Alignment.Center) {
      OperatorAvatar(
        photoBase64 = photoBase64,
        callSign = callSign.ifBlank { "VX" },
        size = 92.dp,
        ringColor = palette.txOrange,
      )
      if (isProcessingPhoto) {
        CircularProgressIndicator(
          modifier = Modifier.size(30.dp),
          color = palette.txOrange,
        )
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      OutlinedButton(
        onClick = {
          val uri = AvatarImageProcessor.createTempCameraUri(context)
          pendingCameraUri = uri
          cameraLauncher.launch(uri)
        },
        modifier = Modifier.weight(1f).height(48.dp),
        border = BorderStroke(1.dp, palette.hairlineStrong),
        shape = MaterialTheme.shapes.small,
      ) {
        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.photo_capture_cta))
      }

      OutlinedButton(
        onClick = {
          photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
          )
        },
        modifier = Modifier.weight(1f).height(48.dp),
        border = BorderStroke(1.dp, palette.hairlineStrong),
        shape = MaterialTheme.shapes.small,
      ) {
        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.photo_upload_cta))
      }
    }

    Spacer(modifier = Modifier.height(16.dp))

    OutlinedTextField(
      value = callSign,
      onValueChange = { if (it.length <= VoxLineConstants.MAX_CALL_SIGN_LEN) callSign = it },
      label = { Text(stringResource(R.string.call_sign_label)) },
      singleLine = true,
      modifier = Modifier.fillMaxWidth().testTag("profile_call_sign_input"),
      shape = MaterialTheme.shapes.small,
      colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.txOrange,
        unfocusedBorderColor = palette.hairlineStrong,
        focusedTextColor = palette.textPrimary,
        unfocusedTextColor = palette.textPrimary,
        cursorColor = palette.txOrange,
      ),
    )

    Spacer(modifier = Modifier.height(18.dp))

    Button(
      onClick = { onSaveProfile(callSign, photoBase64) },
      enabled = callSign.trim().length >= VoxLineConstants.MIN_CALL_SIGN_LEN && !isSaving && !isProcessingPhoto,
      modifier = Modifier.fillMaxWidth().height(50.dp).testTag("save_profile_button"),
      shape = MaterialTheme.shapes.small,
      colors = ButtonDefaults.buttonColors(
        containerColor = palette.txOrange,
        contentColor = palette.textPrimary,
      ),
    ) {
      Text(
        text = if (isSaving) "UPDATING..." else stringResource(R.string.save_profile_cta),
        style = MaterialTheme.typography.labelLarge,
      )
    }

    Spacer(modifier = Modifier.height(12.dp))
    HorizontalDivider(color = palette.hairline)
    Spacer(modifier = Modifier.height(8.dp))

    TextButton(
      onClick = onSignOut,
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sign_out_button"),
    ) {
      Text(
        text = stringResource(R.string.sign_out_cta).uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = palette.alertRed,
      )
    }
  }
}

@Composable
fun MicrophonePermissionBanner(
  permanentlyDenied: Boolean,
  onRequestPermission: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = VoxLineTokens.palette
  val context = LocalContext.current

  Surface(
    modifier = modifier.fillMaxWidth(),
    color = palette.surfaceElevated,
    shape = MaterialTheme.shapes.medium,
    border = BorderStroke(1.dp, palette.rxAmber.copy(alpha = 0.55f)),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Rounded.Mic,
          contentDescription = null,
          tint = palette.rxAmber,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.mic_permission_title),
          style = MaterialTheme.typography.titleMedium,
          color = palette.textPrimary,
        )
      }
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = stringResource(R.string.mic_permission_body),
        style = MaterialTheme.typography.bodyMedium,
        color = palette.textSecondary,
      )
      Spacer(modifier = Modifier.height(10.dp))
      Button(
        onClick = {
          if (permanentlyDenied) {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
              data = Uri.fromParts("package", context.packageName, null)
            }
            context.startActivity(intent)
          } else {
            onRequestPermission()
          }
        },
        modifier = Modifier.height(44.dp).testTag("grant_mic_permission_button"),
        shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.buttonColors(
          containerColor = palette.rxAmber,
          contentColor = palette.canvas,
        ),
      ) {
        if (permanentlyDenied) {
          Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.mic_permission_settings), style = MaterialTheme.typography.labelLarge)
        } else {
          Text(stringResource(R.string.mic_permission_grant), style = MaterialTheme.typography.labelLarge)
        }
      }
    }
  }
}
