package com.voxline.app.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.voxline.app.R
import com.voxline.app.data.model.TransceiverMode
import com.voxline.app.ui.theme.MonoReadoutLarge
import com.voxline.app.ui.theme.MonoReadoutMedium
import com.voxline.app.ui.theme.VoxLineTokens
import java.util.Locale

@Composable
fun OperatorAvatar(
  photoBase64: String,
  callSign: String,
  size: Dp,
  modifier: Modifier = Modifier,
  ringColor: Color? = null,
  ringWidth: Dp = 2.dp,
) {
  val palette = VoxLineTokens.palette
  val decodedBitmap = remember(photoBase64) {
    if (photoBase64.startsWith("data:image/")) {
      runCatching {
        val b64 = photoBase64.substringAfter("base64,", "")
        if (b64.isNotBlank()) {
          val bytes = Base64.decode(b64, Base64.DEFAULT)
          BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } else null
      }.getOrNull()
    } else null
  }

  val initials = remember(callSign) {
    val parts = callSign.trim().split(Regex("[\\s\\-_]+")).filter { it.isNotBlank() }
    when {
      parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
      parts.size == 1 -> parts[0].take(2).uppercase(Locale.US)
      else -> "VX"
    }
  }

  Box(
    modifier = modifier
      .size(size)
      .then(
        if (ringColor != null) {
          Modifier.border(ringWidth, ringColor, CircleShape).padding(3.dp)
        } else {
          Modifier.border(1.dp, palette.hairlineStrong, CircleShape)
        }
      )
      .clip(CircleShape)
      .background(palette.surfaceElevated),
    contentAlignment = Alignment.Center,
  ) {
    if (decodedBitmap != null) {
      Image(
        bitmap = decodedBitmap,
        contentDescription = stringResource(R.string.cd_operator_avatar),
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
      )
    } else {
      Text(
        text = initials,
        style = MaterialTheme.typography.titleLarge,
        color = palette.textPrimary,
      )
    }
  }
}

@Composable
fun FrequencyStatusDeck(
  mode: TransceiverMode,
  elapsedMs: Long,
  dbLevel: Float,
  onlineCount: Int,
  modifier: Modifier = Modifier,
) {
  val palette = VoxLineTokens.palette
  val accentColor by animateColorAsState(
    targetValue = when (mode) {
      TransceiverMode.TRANSMITTING -> palette.txOrange
      TransceiverMode.RECEIVING -> palette.rxAmber
      TransceiverMode.BUSY -> palette.alertRed
      TransceiverMode.STANDBY -> palette.standbyGreen
    },
    animationSpec = tween(180),
    label = "statusAccent",
  )

  val statusText = when (mode) {
    TransceiverMode.STANDBY -> stringResource(R.string.status_standby)
    TransceiverMode.TRANSMITTING -> stringResource(R.string.status_transmitting)
    TransceiverMode.RECEIVING -> stringResource(R.string.status_receiving)
    TransceiverMode.BUSY -> stringResource(R.string.status_busy)
  }

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = palette.surface,
    border = BorderStroke(1.dp, if (mode == TransceiverMode.STANDBY) palette.hairline else accentColor.copy(alpha = 0.45f)),
  ) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier = Modifier
              .size(8.dp)
              .clip(CircleShape)
              .background(accentColor)
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = statusText,
            style = MaterialTheme.typography.labelLarge,
            color = accentColor,
          )
        }
        Text(
          text = "CH 01 · $onlineCount LIVE",
          style = MaterialTheme.typography.labelSmall,
          color = palette.textSecondary,
        )
      }

      Spacer(modifier = Modifier.height(6.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
      ) {
        Text(
          text = stringResource(R.string.open_frequency_mhz),
          style = MonoReadoutLarge,
          color = palette.textPrimary,
          maxLines = 1,
        )

        Column(horizontalAlignment = Alignment.End) {
          val timerText = formatDurationTenths(elapsedMs)
          Text(
            text = if (mode == TransceiverMode.TRANSMITTING || mode == TransceiverMode.RECEIVING) timerText else "00:00.0",
            style = MonoReadoutMedium,
            color = if (mode == TransceiverMode.STANDBY) palette.textDim else accentColor,
          )
          Text(
            text = "${dbLevel.toInt()} dBFS",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary,
          )
        }
      }
    }
  }
}

@Composable
fun OscilloscopeMeter(
  waveform: List<Float>,
  mode: TransceiverMode,
  modifier: Modifier = Modifier,
) {
  val palette = VoxLineTokens.palette
  val barColor by animateColorAsState(
    targetValue = when (mode) {
      TransceiverMode.TRANSMITTING -> palette.txOrange
      TransceiverMode.RECEIVING -> palette.rxAmber
      TransceiverMode.BUSY -> palette.alertRed
      TransceiverMode.STANDBY -> palette.steelIdleColor()
    },
    animationSpec = tween(150),
    label = "waveColor",
  )

  Canvas(
    modifier = modifier
      .fillMaxWidth()
      .height(52.dp)
      .clip(RoundedCornerShape(10.dp))
      .background(palette.surfaceRecessed)
      .border(1.dp, palette.hairline, RoundedCornerShape(10.dp))
      .padding(horizontal = 12.dp, vertical = 10.dp)
  ) {
    val count = waveform.size.coerceAtLeast(1)
    val gap = 4.dp.toPx()
    val totalGap = gap * (count - 1)
    val barWidth = ((size.width - totalGap) / count).coerceAtLeast(2f)
    val centerY = size.height / 2f

    waveform.forEachIndexed { idx, rawAmp ->
      val amp = rawAmp.coerceIn(0.06f, 1f)
      val barHeight = (size.height * amp).coerceAtLeast(4.dp.toPx())
      val x = idx * (barWidth + gap)
      val topY = centerY - barHeight / 2f
      drawRoundRect(
        color = if (amp > 0.12f) barColor else barColor.copy(alpha = 0.35f),
        topLeft = Offset(x, topY),
        size = Size(barWidth, barHeight),
        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
      )
    }
  }
}

@Composable
private fun com.voxline.app.ui.theme.TacticalPalette.steelIdleColor(): Color = this.textDim

@Composable
fun TacticalPttActuator(
  mode: TransceiverMode,
  amplitude: Float,
  onPress: () -> Unit,
  onRelease: () -> Unit,
  modifier: Modifier = Modifier,
  diameter: Dp = 156.dp,
) {
  val palette = VoxLineTokens.palette
  var isPointerDown by remember { mutableStateOf(false) }

  // The gesture detector is keyed on Unit (so it survives recomposition); without this the
  // onPress/onRelease lambdas would be the ones captured at first composition and would read a
  // stale hasMicPermission after the user grants the mic. rememberUpdatedState keeps them current (H1).
  val currentOnPress by rememberUpdatedState(onPress)
  val currentOnRelease by rememberUpdatedState(onRelease)

  val isTransmitting = mode == TransceiverMode.TRANSMITTING
  val isReceiving = mode == TransceiverMode.RECEIVING
  val isBusy = mode == TransceiverMode.BUSY

  val depressionScale by animateFloatAsState(
    targetValue = if (isPointerDown || isTransmitting) 0.94f else 1f,
    animationSpec = spring(stiffness = Spring.StiffnessHigh, dampingRatio = Spring.DampingRatioNoBouncy),
    label = "pttScale",
  )

  val ringPulseScale by animateFloatAsState(
    targetValue = if (isTransmitting || isReceiving) 1f + (amplitude * 0.28f) else 1f,
    animationSpec = tween(90),
    label = "ringPulse",
  )

  val coreColor by animateColorAsState(
    targetValue = when {
      isTransmitting -> palette.txOrange
      isBusy -> palette.alertRed
      isReceiving -> palette.surfaceElevated
      else -> palette.txOrange.copy(alpha = 0.92f)
    },
    animationSpec = tween(120),
    label = "coreColor",
  )

  val outerGlowColor = when {
    isTransmitting -> palette.txOrangeGlow
    isReceiving -> palette.rxAmberGlow
    isBusy -> palette.alertRedGlow
    else -> Color.Transparent
  }

  val pttDesc = stringResource(R.string.cd_ptt_button)
  val pttState = when {
    isTransmitting -> stringResource(R.string.ptt_state_transmitting)
    isReceiving -> stringResource(R.string.ptt_state_receiving)
    isBusy -> stringResource(R.string.ptt_state_busy)
    else -> stringResource(R.string.ptt_state_idle)
  }

  Box(
    modifier = modifier
      .size(diameter + 36.dp)
      .semantics {
        contentDescription = pttDesc
        role = Role.Button
        stateDescription = pttState
      }
      .testTag("ptt_actuator_button")
      .pointerInput(Unit) {
        awaitEachGesture {
          awaitFirstDown(requireUnconsumed = false)
          isPointerDown = true
          currentOnPress()
          waitForUpOrCancellation()
          isPointerDown = false
          currentOnRelease()
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    // Acoustic amplitude ring
    Box(
      modifier = Modifier
        .size(diameter + 24.dp)
        .scale(ringPulseScale)
        .clip(CircleShape)
        .background(outerGlowColor)
    )

    // Machined recessed bezel
    Box(
      modifier = Modifier
        .size(diameter + 12.dp)
        .clip(CircleShape)
        .background(palette.surfaceRecessed)
        .border(1.5.dp, palette.hairlineStrong, CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      // Tactile PTT actuator cap
      Box(
        modifier = Modifier
          .size(diameter)
          .scale(depressionScale)
          .clip(CircleShape)
          .background(
            Brush.verticalGradient(
              colors = listOf(
                coreColor,
                if (isReceiving) palette.surface else coreColor.copy(alpha = 0.80f),
              )
            )
          )
          .border(
            width = 1.5.dp,
            color = if (isTransmitting) Color.White.copy(alpha = 0.45f) else palette.hairlineStrong,
            shape = CircleShape,
          ),
        contentAlignment = Alignment.Center,
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
          modifier = Modifier.padding(12.dp),
        ) {
          Icon(
            imageVector = when {
              isBusy -> Icons.Rounded.Lock
              isReceiving -> Icons.Rounded.GraphicEq
              isTransmitting -> Icons.Rounded.Radio
              else -> Icons.Rounded.Mic
            },
            contentDescription = null,
            tint = if (isReceiving) palette.rxAmber else palette.textPrimary,
            modifier = Modifier.size(34.dp),
          )
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = when {
              isTransmitting -> stringResource(R.string.ptt_live_label)
              isBusy || isReceiving -> stringResource(R.string.ptt_busy_label)
              else -> stringResource(R.string.ptt_hold_label)
            },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (isReceiving) palette.rxAmber else palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

fun formatDurationTenths(ms: Long): String {
  val clamped = ms.coerceAtLeast(0L)
  val totalSeconds = clamped / 1000L
  val minutes = totalSeconds / 60L
  val seconds = totalSeconds % 60L
  val tenths = (clamped % 1000L) / 100L
  return String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
}

fun formatBurstShort(ms: Long): String {
  val secs = (ms / 1000f).coerceAtLeast(0.1f)
  return String.format(Locale.US, "%.1fs", secs)
}
