package com.voxline.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.voxline.app.R
import com.voxline.app.data.local.AvatarImageProcessor
import com.voxline.app.data.model.VoxLineConstants
import com.voxline.app.ui.components.OperatorAvatar
import com.voxline.app.ui.theme.MonoReadoutMedium
import com.voxline.app.ui.theme.VoxLineTokens
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
  defaultCallSign: String,
  initialPhotoBase64: String,
  isSubmitting: Boolean,
  errorMessage: String?,
  onSubmitProfile: (callSign: String, photoBase64: String) -> Unit,
  onSignOutClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = VoxLineTokens.palette
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  // Survive configuration changes (rotation, dark/light, font scale) so the operator does not
  // lose a typed call sign or a captured portrait mid-onboarding (H12).
  var callSign by rememberSaveable(defaultCallSign) {
    mutableStateOf(defaultCallSign.take(VoxLineConstants.MAX_CALL_SIGN_LEN))
  }
  var photoBase64 by rememberSaveable(initialPhotoBase64) { mutableStateOf(initialPhotoBase64) }
  var isProcessingPhoto by rememberSaveable { mutableStateOf(false) }
  var pendingCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    if (uri != null) {
      scope.launch {
        isProcessingPhoto = true
        AvatarImageProcessor.processUriToDataUri(context, uri)?.let { encoded ->
          photoBase64 = encoded
        }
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
        AvatarImageProcessor.processUriToDataUri(context, uri)?.let { encoded ->
          photoBase64 = encoded
        }
        isProcessingPhoto = false
      }
    }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(palette.canvas)
      .windowInsetsPadding(WindowInsets.safeDrawing)
      .padding(horizontal = 20.dp, vertical = 16.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 480.dp)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Rounded.Radio,
            contentDescription = null,
            tint = palette.txOrange,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.app_name).uppercase(),
            style = MaterialTheme.typography.titleLarge,
            color = palette.textPrimary,
          )
        }
        TextButton(
          onClick = onSignOutClick,
          modifier = Modifier.testTag("onboarding_sign_out_button"),
        ) {
          Text(
            text = stringResource(R.string.sign_out_cta),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
          )
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      Surface(
        shape = MaterialTheme.shapes.large,
        color = palette.surface,
        border = BorderStroke(1.dp, palette.hairline),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(22.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = stringResource(R.string.onboarding_title),
            style = MaterialTheme.typography.headlineMedium,
            color = palette.textPrimary,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = stringResource(R.string.open_frequency_mhz),
            style = MonoReadoutMedium,
            color = palette.txOrange,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = stringResource(R.string.onboarding_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
          )

          Spacer(modifier = Modifier.height(24.dp))

          // Portrait Preview
          Box(contentAlignment = Alignment.Center) {
            OperatorAvatar(
              photoBase64 = photoBase64,
              callSign = callSign.ifBlank { "VX" },
              size = 112.dp,
              ringColor = if (photoBase64.isNotBlank()) palette.txOrange else palette.hairlineStrong,
              ringWidth = 2.dp,
            )
            if (isProcessingPhoto) {
              CircularProgressIndicator(
                modifier = Modifier.size(36.dp),
                color = palette.txOrange,
                strokeWidth = 3.dp,
              )
            }
          }

          Spacer(modifier = Modifier.height(16.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            OutlinedButton(
              onClick = {
                val uri = AvatarImageProcessor.createTempCameraUri(context)
                pendingCameraUri = uri
                cameraLauncher.launch(uri)
              },
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("capture_photo_button"),
              border = BorderStroke(1.dp, palette.hairlineStrong),
              shape = MaterialTheme.shapes.small,
            ) {
              Icon(
                imageVector = Icons.Rounded.CameraAlt,
                contentDescription = null,
                tint = palette.textPrimary,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = stringResource(R.string.photo_capture_cta),
                color = palette.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
              )
            }

            OutlinedButton(
              onClick = {
                photoPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
              },
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("upload_photo_button"),
              border = BorderStroke(1.dp, palette.hairlineStrong),
              shape = MaterialTheme.shapes.small,
            ) {
              Icon(
                imageVector = Icons.Rounded.PhotoLibrary,
                contentDescription = null,
                tint = palette.textPrimary,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = stringResource(R.string.photo_upload_cta),
                color = palette.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
              )
            }
          }

          Spacer(modifier = Modifier.height(22.dp))

          Column(modifier = Modifier.fillMaxWidth()) {
            Text(
              text = stringResource(R.string.call_sign_label),
              style = MaterialTheme.typography.labelSmall,
              color = palette.textSecondary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
              value = callSign,
              onValueChange = { input ->
                if (input.length <= VoxLineConstants.MAX_CALL_SIGN_LEN) {
                  callSign = input
                }
              },
              singleLine = true,
              placeholder = {
                Text(
                  text = stringResource(R.string.call_sign_placeholder),
                  color = palette.textDim,
                )
              },
              modifier = Modifier
                .fillMaxWidth()
                .testTag("call_sign_input"),
              shape = MaterialTheme.shapes.small,
              colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = palette.txOrange,
                unfocusedBorderColor = palette.hairlineStrong,
                focusedTextColor = palette.textPrimary,
                unfocusedTextColor = palette.textPrimary,
                cursorColor = palette.txOrange,
                focusedContainerColor = palette.surfaceRecessed,
                unfocusedContainerColor = palette.surfaceRecessed,
              ),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = stringResource(R.string.call_sign_hint),
              style = MaterialTheme.typography.bodyMedium,
              color = palette.textDim,
            )
          }

          if (errorMessage != null) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
              color = palette.alertRedGlow,
              border = BorderStroke(1.dp, palette.alertRed.copy(alpha = 0.5f)),
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textPrimary,
                modifier = Modifier.padding(12.dp),
              )
            }
          }

          Spacer(modifier = Modifier.height(22.dp))

          val isValid = callSign.trim().length >= VoxLineConstants.MIN_CALL_SIGN_LEN
          Button(
            onClick = { onSubmitProfile(callSign, photoBase64) },
            enabled = isValid && !isSubmitting && !isProcessingPhoto,
            modifier = Modifier
              .fillMaxWidth()
              .height(54.dp)
              .testTag("join_frequency_button"),
            shape = MaterialTheme.shapes.small,
            colors = ButtonDefaults.buttonColors(
              containerColor = palette.txOrange,
              contentColor = palette.textPrimary,
              disabledContainerColor = palette.surfaceElevated,
              disabledContentColor = palette.textDim,
            ),
          ) {
            if (isSubmitting) {
              CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = palette.textPrimary,
                strokeWidth = 2.dp,
              )
              Spacer(modifier = Modifier.width(10.dp))
              Text("TUNING IN...", style = MaterialTheme.typography.labelLarge)
            } else {
              Text(
                text = stringResource(R.string.join_frequency_cta),
                style = MaterialTheme.typography.labelLarge,
              )
            }
          }
        }
      }
    }
  }
}
