package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AppleBlue
import com.example.ui.theme.AppleBlueBright
import com.example.ui.theme.AppleDarkCard
import com.example.ui.theme.AppleDarkSurface
import com.example.ui.theme.AppleWhite
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.appleColors
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

const val IRONWILL_INTRO_DURATION_MS = 3350

private fun segment(
  t: Float,
  start: Float,
  end: Float,
  easing: Easing = FastOutSlowInEasing,
): Float {
  if (t <= start) return 0f
  if (t >= end) return 1f
  val normalized = ((t - start) / (end - start)).coerceIn(0f, 1f)
  return easing.transform(normalized)
}

private class ShieldGeometryCache {
  var lastWidth = -1f
  var lastHeight = -1f
  val shieldPath = Path()
  val leftFacetPath = Path()
  val rightFacetPath = Path()
  val emblemPath = Path()
  val partialShieldPath = Path()
  val partialEmblemPath = Path()
  val shieldMeasure = PathMeasure()
  val emblemMeasure = PathMeasure()
  var shieldLength = 0f
  var emblemLength = 0f

  fun ensureBuilt(width: Float, height: Float) {
    if (width == lastWidth && height == lastHeight) return
    lastWidth = width
    lastHeight = height

    val cx = width * 0.5f

    shieldPath.reset()
    shieldPath.moveTo(cx, height * 0.08f)
    shieldPath.lineTo(width * 0.88f, height * 0.22f)
    shieldPath.cubicTo(
      width * 0.89f,
      height * 0.54f,
      width * 0.74f,
      height * 0.79f,
      cx,
      height * 0.93f,
    )
    shieldPath.cubicTo(
      width * 0.26f,
      height * 0.79f,
      width * 0.11f,
      height * 0.54f,
      width * 0.12f,
      height * 0.22f,
    )
    shieldPath.close()

    leftFacetPath.reset()
    leftFacetPath.moveTo(cx, height * 0.08f)
    leftFacetPath.lineTo(cx, height * 0.93f)
    leftFacetPath.cubicTo(
      width * 0.26f,
      height * 0.79f,
      width * 0.11f,
      height * 0.54f,
      width * 0.12f,
      height * 0.22f,
    )
    leftFacetPath.close()

    rightFacetPath.reset()
    rightFacetPath.moveTo(cx, height * 0.08f)
    rightFacetPath.lineTo(width * 0.88f, height * 0.22f)
    rightFacetPath.cubicTo(
      width * 0.89f,
      height * 0.54f,
      width * 0.74f,
      height * 0.79f,
      cx,
      height * 0.93f,
    )
    rightFacetPath.close()

    emblemPath.reset()
    emblemPath.moveTo(width * 0.31f, height * 0.50f)
    emblemPath.lineTo(width * 0.45f, height * 0.64f)
    emblemPath.lineTo(width * 0.70f, height * 0.36f)

    shieldMeasure.setPath(shieldPath, false)
    shieldLength = shieldMeasure.length

    emblemMeasure.setPath(emblemPath, false)
    emblemLength = emblemMeasure.length
  }
}

@Composable
fun IronWillStartupIntro(
  onFinished: () -> Unit,
  modifier: Modifier = Modifier,
  durationMillis: Int = IRONWILL_INTRO_DURATION_MS,
) {
  val extended = MaterialTheme.appleColors
  val isDark = extended.isDark
  val bgColor = MaterialTheme.colorScheme.background
  val titleColor = MaterialTheme.colorScheme.onBackground
  val leftFacetColor = if (isDark) AppleDarkCard else AppleDarkSurface
  val rightFacetColor = if (isDark) AppleDarkSurface else Color(0xFF2C2C2E)

  val timeline = remember { Animatable(0f) }
  val geometry = remember { ShieldGeometryCache() }

  LaunchedEffect(Unit) {
    try {
      timeline.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = durationMillis, easing = LinearEasing),
      )
    } catch (c: CancellationException) {
      throw c
    } catch (_: Throwable) {
      // Fallback: proceed cleanly into Home if device graphics/animation fails
    }
    onFinished()
  }

  val t = timeline.value
  val auraFadeIn = segment(t, 0.00f, 0.28f)
  val ringProgress = segment(t, 0.05f, 0.45f)
  val ringFade = 1f - segment(t, 0.48f, 0.74f) * 0.55f
  val shieldStrokeProgress = segment(t, 0.10f, 0.45f)
  val shieldFillAlpha = segment(t, 0.26f, 0.50f)
  val emblemProgress = segment(t, 0.34f, 0.56f)
  val shimmerProgress = segment(t, 0.42f, 0.68f, easing = LinearEasing)
  val brandReveal = segment(t, 0.38f, 0.64f)
  val dividerReveal = segment(t, 0.48f, 0.70f)
  val taglineReveal = segment(t, 0.54f, 0.76f)
  val pulseWave = sin(PI * segment(t, 0.64f, 0.84f, easing = LinearEasing)).toFloat()
  val exitFade = segment(t, 0.82f, 1.00f)

  val settleScale =
    when {
      t < 0.46f -> 0.76f + 0.28f * segment(t, 0.10f, 0.46f)
      t < 0.62f -> 1.04f - 0.04f * segment(t, 0.46f, 0.62f)
      else -> 1.00f + 0.05f * exitFade
    }

  val overlayAlpha = (1f - exitFade).coerceIn(0f, 1f)
  val brandName = stringResource(R.string.app_name)
  val tagline = stringResource(R.string.header_tagline)

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .graphicsLayer { alpha = overlayAlpha }
        .background(bgColor)
        .pointerInput(Unit) {
          awaitPointerEventScope {
            while (true) {
              awaitPointerEvent()
            }
          }
        }
        .semantics { contentDescription = "$brandName $tagline" }
        .testTag("ironwill_startup_intro"),
    contentAlignment = Alignment.Center,
  ) {
    // Subtle Apple Blue atmospheric ambient glow
    Canvas(modifier = Modifier.fillMaxSize()) {
      val minDim = min(size.width, size.height)
      val center = Offset(size.width * 0.5f, size.height * 0.44f)

      val blueAlpha = (0.16f * auraFadeIn + 0.08f * pulseWave).coerceIn(0f, 0.26f)
      if (blueAlpha > 0.005f) {
        val blueRadius = (minDim * (0.46f + 0.08f * auraFadeIn)).coerceAtLeast(1f)
        drawCircle(
          brush =
            Brush.radialGradient(
              colors =
                listOf(
                  AppleBlue.copy(alpha = blueAlpha),
                  AppleBlueBright.copy(alpha = blueAlpha * 0.45f),
                  Color.Transparent,
                ),
              center = center,
              radius = blueRadius,
            ),
          radius = blueRadius,
          center = center,
        )
      }

      if (ringProgress > 0.01f) {
        val ringDiameter = minDim * 0.44f
        val ringTopLeft = Offset(center.x - ringDiameter * 0.5f, center.y - ringDiameter * 0.5f)
        drawArc(
          brush =
            Brush.sweepGradient(
              colors =
                listOf(
                  Color.Transparent,
                  AppleBlue.copy(alpha = 0.80f * ringFade),
                  AppleBlueBright.copy(alpha = 0.55f * ringFade),
                  Color.Transparent,
                ),
              center = center,
            ),
          startAngle = -90f + 90f * (1f - ringProgress),
          sweepAngle = 360f * ringProgress,
          useCenter = false,
          topLeft = ringTopLeft,
          size = androidx.compose.ui.geometry.Size(ringDiameter, ringDiameter),
          style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
      }
    }

    // Centered emblem, IronWill title, and DAILY DISCIPLINE LEDGER tagline
    Column(
      modifier =
        Modifier
          .safeDrawingPadding()
          .padding(horizontal = 24.dp)
          .graphicsLayer {
            scaleX = settleScale
            scaleY = settleScale
          },
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Canvas(
        modifier =
          Modifier
            .size(132.dp)
            .testTag("intro_shield_logo"),
      ) {
        geometry.ensureBuilt(size.width, size.height)

        if (shieldFillAlpha > 0.01f) {
          drawPath(
            path = geometry.leftFacetPath,
            color = leftFacetColor.copy(alpha = shieldFillAlpha * 0.96f),
          )
          drawPath(
            path = geometry.rightFacetPath,
            color = rightFacetColor.copy(alpha = shieldFillAlpha * 0.96f),
          )

          drawLine(
            color = AppleWhite.copy(alpha = 0.22f * shieldFillAlpha),
            start = Offset(size.width * 0.5f, size.height * 0.11f),
            end = Offset(size.width * 0.5f, size.height * 0.89f),
            strokeWidth = 1.25.dp.toPx(),
          )
        }

        if (shimmerProgress > 0.01f && shimmerProgress < 0.99f && shieldFillAlpha > 0.1f) {
          val sweepX = (-0.5f + shimmerProgress * 2.0f) * size.width
          clipPath(geometry.shieldPath) {
            drawRect(
              brush =
                Brush.linearGradient(
                  colors =
                    listOf(
                      Color.Transparent,
                      AppleBlue.copy(alpha = 0.26f),
                      AppleWhite.copy(alpha = 0.30f),
                      Color.Transparent,
                    ),
                  start = Offset(sweepX - size.width * 0.28f, 0f),
                  end = Offset(sweepX + size.width * 0.28f, size.height),
                ),
            )
          }
        }

        if (shieldStrokeProgress > 0.005f) {
          geometry.partialShieldPath.reset()
          geometry.shieldMeasure.getSegment(
            0f,
            geometry.shieldLength * shieldStrokeProgress,
            geometry.partialShieldPath,
            true,
          )
          drawPath(
            path = geometry.partialShieldPath,
            color = AppleBlue.copy(alpha = 0.28f + 0.12f * pulseWave),
            style =
              Stroke(
                width = 8.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
              ),
          )
          drawPath(
            path = geometry.partialShieldPath,
            brush =
              Brush.linearGradient(
                colors =
                  listOf(
                    AppleBlue,
                    AppleBlueBright,
                    AppleWhite.copy(alpha = 0.85f),
                  ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height),
              ),
            style =
              Stroke(
                width = 3.2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
              ),
          )
        }

        if (emblemProgress > 0.01f) {
          geometry.partialEmblemPath.reset()
          geometry.emblemMeasure.getSegment(
            0f,
            geometry.emblemLength * emblemProgress,
            geometry.partialEmblemPath,
            true,
          )
          drawPath(
            path = geometry.partialEmblemPath,
            color = AppleBlue.copy(alpha = 0.38f * emblemProgress),
            style =
              Stroke(
                width = 11.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
              ),
          )
          drawPath(
            path = geometry.partialEmblemPath,
            color = AppleWhite.copy(alpha = emblemProgress),
            style =
              Stroke(
                width = 5.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
              ),
          )
        }
      }

      Spacer(modifier = Modifier.height(22.dp))

      Text(
        text = brandName,
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        lineHeight = 42.sp,
        letterSpacing = (2.4f - 2.2f * brandReveal).sp,
        color = titleColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier =
          Modifier
            .graphicsLayer {
              alpha = brandReveal
              translationY = (1f - brandReveal) * 18.dp.toPx()
            }
            .testTag("intro_brand_title"),
      )

      Spacer(modifier = Modifier.height(10.dp))

      Box(
        modifier =
          Modifier
            .width((88f * dividerReveal).dp)
            .height(2.5.dp)
            .clip(RoundedCornerShape(999.dp))
            .graphicsLayer { alpha = dividerReveal }
            .background(
              Brush.horizontalGradient(
                colors =
                  listOf(
                    AppleBlue,
                    AppleBlueBright,
                  ),
              )
            ),
      )

      Spacer(modifier = Modifier.height(12.dp))

      Text(
        text = tagline,
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 2.2.sp,
        color = AppleBlue,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier =
          Modifier
            .graphicsLayer {
              alpha = taglineReveal
              translationY = (1f - taglineReveal) * 10.dp.toPx()
            }
            .testTag("intro_tagline"),
      )
    }
  }
}
