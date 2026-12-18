package com.example.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.RankTransitionEvent
import com.example.ui.theme.AppleBlue
import com.example.ui.theme.AppleBlueBright
import com.example.ui.theme.AppleDarkSurface
import com.example.ui.theme.AppleMutedGray
import com.example.ui.theme.AppleOffWhite
import com.example.ui.theme.AppleRed
import com.example.ui.theme.AppleWhite
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.PillShape
import com.example.ui.theme.appleColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private suspend fun playRankUpFanfareSafe() =
  withContext(Dispatchers.Default) {
    runCatching {
      val sampleRate = 44_100
      val notesHz = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f)
      val noteDurationsSec = floatArrayOf(0.11f, 0.11f, 0.12f, 0.34f)
      val totalSamples = (noteDurationsSec.sum() * sampleRate).toInt()
      val pcm = ShortArray(totalSamples)

      var sampleOffset = 0
      for (n in notesHz.indices) {
        val freq = notesHz[n]
        val count = (noteDurationsSec[n] * sampleRate).toInt()
        for (i in 0 until count) {
          val t = i.toFloat() / sampleRate
          val attack = (i / (sampleRate * 0.012f)).coerceIn(0f, 1f)
          val decay = exp((-3.4f * t / noteDurationsSec[n]).toDouble()).toFloat()
          val fundamental = sin(2.0 * PI * freq * t).toFloat()
          val harmonic = 0.28f * sin(2.0 * PI * (freq * 2f) * t).toFloat()
          val sampleVal = ((fundamental + harmonic) * attack * decay * 0.30f * Short.MAX_VALUE)
          if (sampleOffset + i < totalSamples) {
            pcm[sampleOffset + i] = sampleVal.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
          }
        }
        sampleOffset += count
      }

      val track =
        AudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_GAME)
              .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
              .build()
          )
          .setAudioFormat(
            AudioFormat.Builder()
              .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
              .setSampleRate(sampleRate)
              .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
              .build()
          )
          .setBufferSizeInBytes(pcm.size * 2)
          .setTransferMode(AudioTrack.MODE_STATIC)
          .build()

      try {
        track.write(pcm, 0, pcm.size)
        track.play()
        delay(720L)
      } finally {
        runCatching { track.stop() }
        runCatching { track.release() }
      }
    }
  }

@Composable
fun RankUpAnimationOverlay(
  event: RankTransitionEvent.RankUp,
  onFinished: () -> Unit,
) {
  BackHandler { onFinished() }
  val currentOnFinished by rememberUpdatedState(onFinished)

  val masterAlpha = remember(event.id) { Animatable(0f) }
  val oldBadgeProgress = remember(event.id) { Animatable(0f) }
  val burstProgress = remember(event.id) { Animatable(0f) }
  val newBadgeProgress = remember(event.id) { Animatable(0f) }
  val titleProgress = remember(event.id) { Animatable(0f) }
  var dismissing by remember(event.id) { mutableStateOf(false) }

  val oldPalette = rankVisualStyle(event.previousRank.tier)
  val newPalette = rankVisualStyle(event.newRank.tier)

  LaunchedEffect(event.id) {
    launch { masterAlpha.animateTo(1f, tween(280, easing = FastOutSlowInEasing)) }
    oldBadgeProgress.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
    delay(180L)
    launch { playRankUpFanfareSafe() }
    launch { burstProgress.animateTo(1f, tween(950, easing = FastOutSlowInEasing)) }
    launch {
      delay(160L)
      newBadgeProgress.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
    }
    delay(380L)
    titleProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    delay(1900L)
    if (!dismissing) {
      dismissing = true
      masterAlpha.animateTo(0f, tween(340, easing = FastOutSlowInEasing))
      currentOnFinished()
    }
  }

  val morphFraction = burstProgress.value
  val showNewBadge = morphFraction >= 0.32f
  val isDark = MaterialTheme.appleColors.isDark
  val bgColors =
    if (isDark) listOf(Color(0xFF0A2A4F), AppleDarkSurface, Color(0xFF141416))
    else listOf(Color(0xFFEAF3FF), AppleOffWhite, AppleWhite)

  Box(
    modifier =
      Modifier.fillMaxSize()
        .zIndex(90f)
        .graphicsLayer { alpha = masterAlpha.value }
        .background(Brush.radialGradient(colors = bgColors))
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .testTag("rank_up_overlay"),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val cx = size.width / 2f
      val cy = size.height * 0.41f
      val baseRadius = minOf(size.width, size.height) * 0.24f

      val auraAlpha = (0.20f + 0.24f * morphFraction).coerceIn(0f, 0.50f)
      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              listOf(
                (if (showNewBadge) AppleBlue else oldPalette.glow).copy(alpha = auraAlpha),
                newPalette.glow.copy(alpha = auraAlpha * 0.35f),
                Color.Transparent,
              ),
            center = Offset(cx, cy),
            radius = baseRadius * (1.25f + morphFraction * 1.15f),
          ),
        radius = baseRadius * (1.25f + morphFraction * 1.15f),
        center = Offset(cx, cy),
      )

      if (morphFraction > 0.02f && morphFraction < 0.98f) {
        val ringRadius = baseRadius * (0.4f + morphFraction * 1.85f)
        drawCircle(
          brush =
            Brush.sweepGradient(
              colors =
                listOf(
                  AppleBlue.copy(alpha = (1f - morphFraction) * 0.85f),
                  AppleBlueBright.copy(alpha = (1f - morphFraction) * 0.85f),
                  AppleWhite.copy(alpha = (1f - morphFraction) * 0.7f),
                  AppleBlue.copy(alpha = (1f - morphFraction) * 0.85f),
                ),
              center = Offset(cx, cy),
            ),
          radius = ringRadius,
          center = Offset(cx, cy),
          style = Stroke(width = (10f * (1f - morphFraction)).coerceAtLeast(1.5f)),
        )
      }

      if (morphFraction > 0.05f) {
        val count = 28
        val particleFade =
          if (morphFraction < 0.7f) 1f else ((1f - morphFraction) / 0.3f).coerceIn(0f, 1f)
        for (i in 0 until count) {
          val angle = (i.toFloat() / count) * 2f * PI.toFloat() + (i % 3) * 0.14f
          val speedScale = 0.65f + (i % 5) * 0.24f
          val dist = baseRadius * (0.35f + morphFraction * 1.75f * speedScale)
          val px = cx + cos(angle) * dist
          val py = cy + sin(angle) * dist
          val radius = (3f + (i % 4) * 1.8f) * (1f - morphFraction * 0.4f)
          val color =
            when (i % 4) {
              0 -> AppleBlue
              1 -> AppleBlueBright
              2 -> newPalette.highlight
              else -> if (isDark) AppleWhite else AppleDarkSurface
            }
          drawCircle(
            color = color.copy(alpha = 0.85f * particleFade),
            radius = radius,
            center = Offset(px, py),
          )
        }
      }
    }

    Column(
      modifier =
        Modifier.fillMaxWidth()
          .widthIn(max = 520.dp)
          .padding(horizontal = 24.dp, vertical = 20.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Box(
        modifier = Modifier.size(164.dp),
        contentAlignment = Alignment.Center,
      ) {
        val oldFadeOut = (1f - (morphFraction / 0.38f)).coerceIn(0f, 1f)
        val oldScale = (0.75f + 0.25f * oldBadgeProgress.value) * (1f + morphFraction * 0.35f)
        if (oldFadeOut > 0.01f) {
          RankBadge(
            tier = event.previousRank.tier,
            division = event.previousRank.division,
            size = 132.dp,
            modifier =
              Modifier.graphicsLayer {
                alpha = oldBadgeProgress.value * oldFadeOut
                scaleX = oldScale
                scaleY = oldScale
              },
          )
        }

        val newReveal = newBadgeProgress.value
        if (newReveal > 0.01f) {
          val overshootScale =
            if (newReveal < 0.72f) {
              0.45f + (newReveal / 0.72f) * 0.72f
            } else {
              1.17f - ((newReveal - 0.72f) / 0.28f) * 0.17f
            }
          RankBadge(
            tier = event.newRank.tier,
            division = event.newRank.division,
            size = 148.dp,
            modifier =
              Modifier.graphicsLayer {
                alpha = newReveal.coerceIn(0f, 1f)
                scaleX = overshootScale
                scaleY = overshootScale
              },
          )
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      Column(
        modifier =
          Modifier.fillMaxWidth().graphicsLayer {
            alpha = titleProgress.value
            translationY = (1f - titleProgress.value) * 28f
          },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "RANK UP!",
          style =
            MaterialTheme.typography.displayMedium.copy(
              fontWeight = FontWeight.Black,
              letterSpacing = 2.sp,
            ),
          color = AppleBlue,
          textAlign = TextAlign.Center,
        )

        Text(
          text = event.newRank.fullRankTitle,
          style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
          color = MaterialTheme.colorScheme.onBackground,
          textAlign = TextAlign.Center,
        )

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = event.previousRank.fullRankTitle,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.appleColors.secondaryText,
          )
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = AppleBlue,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = event.newRank.fullRankTitle,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = AppleBlue,
          )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (event.xpDelta > 0) {
            Surface(
              shape = PillShape,
              color = MaterialTheme.appleColors.positiveContainer,
            ) {
              Text(
                text = "+${event.xpDelta} XP EARNED",
                style = MonoBadgeStyle,
                color = MaterialTheme.appleColors.positiveText,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
              )
            }
          }
          Surface(
            shape = PillShape,
            color = MaterialTheme.appleColors.accentSoftContainer,
          ) {
            Text(
              text = "${event.newRank.totalRankPoints} RP",
              style = MonoBadgeStyle,
              color = MaterialTheme.appleColors.accentText,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
          }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Button(
          onClick = {
            if (!dismissing) {
              dismissing = true
              onFinished()
            }
          },
          shape = PillShape,
          modifier = Modifier.defaultMinSize(minHeight = 50.dp).testTag("rank_up_continue_button"),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = AppleBlue,
              contentColor = AppleWhite,
            ),
        ) {
          Text(
            text = "Continue",
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 24.dp),
          )
        }
      }
    }
  }
}

@Composable
fun RankDownNotificationOverlay(
  event: RankTransitionEvent.RankDown,
  onDismiss: () -> Unit,
) {
  val currentOnDismiss by rememberUpdatedState(onDismiss)
  val enterAlpha = remember(event.id) { Animatable(0f) }
  val shakeOffset = remember(event.id) { Animatable(0f) }

  LaunchedEffect(event.id) {
    launch { enterAlpha.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
    launch {
      shakeOffset.animateTo(-10f, tween(65, easing = LinearEasing))
      shakeOffset.animateTo(10f, tween(65, easing = LinearEasing))
      shakeOffset.animateTo(-6f, tween(65, easing = LinearEasing))
      shakeOffset.animateTo(0f, tween(85, easing = FastOutSlowInEasing))
    }
    delay(4_200L)
    enterAlpha.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
    currentOnDismiss()
  }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .zIndex(85f)
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 16.dp, vertical = 14.dp),
    contentAlignment = Alignment.TopCenter,
  ) {
    Surface(
      modifier =
        Modifier.fillMaxWidth()
          .widthIn(max = 560.dp)
          .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
          .graphicsLayer { alpha = enterAlpha.value }
          .testTag("rank_down_overlay"),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(0.8.dp, AppleRed.copy(alpha = 0.55f)),
      shadowElevation = 10.dp,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        RankBadge(
          tier = event.newRank.tier,
          division = event.newRank.division,
          size = 48.dp,
        )

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Surface(
              shape = PillShape,
              color = MaterialTheme.appleColors.negativeContainer,
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.TrendingDown,
                  contentDescription = null,
                  tint = MaterialTheme.appleColors.negativeText,
                  modifier = Modifier.size(13.dp),
                )
                Text(
                  text = "RANK DOWN",
                  style = MonoBadgeStyle.copy(fontSize = 10.sp),
                  color = MaterialTheme.appleColors.negativeText,
                )
              }
            }
            if (event.xpDelta < 0) {
              Text(
                text = "${event.xpDelta} XP",
                style = MonoBadgeStyle,
                color = MaterialTheme.appleColors.negativeText,
              )
            }
          }

          Text(
            text = "${event.previousRank.fullRankTitle} → ${event.newRank.fullRankTitle}",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Current Rank Points: ${event.newRank.totalRankPoints} RP",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.appleColors.secondaryText,
          )
        }

        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("rank_down_dismiss_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = "Dismiss rank demotion alert",
            tint = AppleMutedGray,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}
