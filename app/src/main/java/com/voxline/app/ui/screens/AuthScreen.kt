package com.voxline.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.voxline.app.R
import com.voxline.app.auth.attemptAutoSignIn
import com.voxline.app.auth.onGoogleSignInClicked
import com.voxline.app.auth.signInAnonymously
import com.voxline.app.ui.theme.MonoReadoutMedium
import com.voxline.app.ui.theme.VoxLineTokens

@Composable
fun AuthScreen(
  onAuthSuccess: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = VoxLineTokens.palette
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  var isCheckingAutoSignIn by remember { mutableStateOf(true) }
  var isSigningIn by remember { mutableStateOf(false) }
  var authError by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(Unit) {
    attemptAutoSignIn(
      context = context,
      credentialManager = credentialManager,
      onAuthSuccess = {
        isCheckingAutoSignIn = false
        onAuthSuccess()
      },
      onUnauthenticated = {
        isCheckingAutoSignIn = false
      },
      scope = scope,
    )
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(
        Brush.verticalGradient(
          colors = listOf(palette.canvas, palette.surfaceRecessed, palette.canvas)
        )
      )
      .windowInsetsPadding(WindowInsets.safeDrawing)
      .padding(horizontal = 24.dp, vertical = 20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      // Tactical RF Reticle Emblem
      Box(
        modifier = Modifier.size(116.dp),
        contentAlignment = Alignment.Center,
      ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
          val center = Offset(size.width / 2f, size.height / 2f)
          drawCircle(
            color = palette.hairlineStrong,
            radius = size.minDimension / 2f,
            center = center,
            style = Stroke(width = 1.5.dp.toPx()),
          )
          drawCircle(
            color = palette.txOrange.copy(alpha = 0.35f),
            radius = size.minDimension / 2.7f,
            center = center,
            style = Stroke(width = 1.5.dp.toPx()),
          )
        }
        Box(
          modifier = Modifier
            .size(66.dp)
            .clip(CircleShape)
            .background(palette.txOrange),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.Radio,
            contentDescription = null,
            tint = palette.textPrimary,
            modifier = Modifier.size(34.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(24.dp))

      Text(
        text = stringResource(R.string.app_name).uppercase(),
        style = MaterialTheme.typography.displayLarge,
        color = palette.textPrimary,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = stringResource(R.string.open_frequency_label),
        style = MonoReadoutMedium,
        color = palette.txOrange,
      )

      Spacer(modifier = Modifier.height(20.dp))

      Surface(
        shape = MaterialTheme.shapes.medium,
        color = palette.surface,
        border = BorderStroke(1.dp, palette.hairline),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(20.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = stringResource(R.string.sign_in_headline),
            style = MaterialTheme.typography.headlineMedium,
            color = palette.textPrimary,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = stringResource(R.string.sign_in_subheadline),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
          )

          Spacer(modifier = Modifier.height(20.dp))

          // Primary entry: anonymous — a call sign + photo with no Google wall (C3).
          Button(
            onClick = {
              authError = null
              isSigningIn = true
              signInAnonymously(
                onAuthSuccess = {
                  isSigningIn = false
                  onAuthSuccess()
                },
                onAuthError = { msg ->
                  isSigningIn = false
                  authError = msg
                },
                scope = scope,
              )
            },
            enabled = !isSigningIn && !isCheckingAutoSignIn,
            modifier = Modifier
              .fillMaxWidth()
              .height(54.dp)
              .testTag("enter_net_button"),
            shape = MaterialTheme.shapes.small,
            colors = ButtonDefaults.buttonColors(
              containerColor = palette.txOrange,
              contentColor = palette.textPrimary,
              disabledContainerColor = palette.surfaceElevated,
              disabledContentColor = palette.textSecondary,
            ),
          ) {
            if (isSigningIn || isCheckingAutoSignIn) {
              CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = palette.textPrimary,
                strokeWidth = 2.dp,
              )
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = if (isCheckingAutoSignIn) "VERIFYING LINK..." else stringResource(R.string.entering_net),
                style = MaterialTheme.typography.labelLarge,
              )
            } else {
              Icon(
                imageVector = Icons.Rounded.Radio,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = stringResource(R.string.enter_anonymous_cta).uppercase(),
                style = MaterialTheme.typography.labelLarge,
              )
            }
          }

          Spacer(modifier = Modifier.height(6.dp))

          // Optional stronger identity: Google sign-in.
          TextButton(
            onClick = {
              authError = null
              isSigningIn = true
              onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                  isSigningIn = false
                  onAuthSuccess()
                },
                onAuthError = { msg ->
                  isSigningIn = false
                  authError = msg
                },
                scope = scope,
                onAuthCancelled = { isSigningIn = false },
              )
            },
            enabled = !isSigningIn && !isCheckingAutoSignIn,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("google_sign_in_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Lock,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
              tint = palette.textSecondary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.sign_in_google_optional),
              style = MaterialTheme.typography.labelLarge,
              color = palette.textSecondary,
            )
          }

          if (authError != null) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
              color = palette.alertRedGlow,
              border = BorderStroke(1.dp, palette.alertRed.copy(alpha = 0.5f)),
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = authError ?: "",
                  style = MaterialTheme.typography.bodyMedium,
                  color = palette.textPrimary,
                )
              }
            }
          }
        }
      }
    }
  }
}
