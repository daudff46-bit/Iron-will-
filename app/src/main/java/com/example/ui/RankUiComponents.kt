package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.RankDivision
import com.example.data.RankProgressInfo
import com.example.data.RankSystem
import com.example.data.RankTier
import com.example.data.XpDeltaNotice
import com.example.ui.theme.AppleBlue
import com.example.ui.theme.AppleBlueBright
import com.example.ui.theme.AppleBlueSubtleTintGradient
import com.example.ui.theme.AppleDarkSurface
import com.example.ui.theme.AppleMutedGray
import com.example.ui.theme.AppleWhite
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.PillShape
import com.example.ui.theme.appleColors
import kotlin.math.cos
import kotlin.math.sin

@Immutable
data class RankVisualStyle(
  val primary: Color,
  val secondary: Color,
  val highlight: Color,
  val glow: Color,
  val container: Color,
)

fun rankVisualStyle(tier: RankTier): RankVisualStyle {
  return when (tier) {
    RankTier.BRONZE ->
      RankVisualStyle(
        primary = Color(0xFFD98A4E),
        secondary = Color(0xFF7B431E),
        highlight = Color(0xFFF6BE8E),
        glow = Color(0xFFD98A4E),
        container = Color(0xFF2B1C14),
      )
    RankTier.SILVER ->
      RankVisualStyle(
        primary = Color(0xFFCBD5E1),
        secondary = Color(0xFF64748B),
        highlight = AppleWhite,
        glow = Color(0xFF94A3B8),
        container = Color(0xFF334155),
      )
    RankTier.GOLD ->
      RankVisualStyle(
        primary = Color(0xFFF59E0B),
        secondary = Color(0xFF925E0A),
        highlight = Color(0xFFFEF08A),
        glow = Color(0xFFF59E0B),
        container = Color(0xFF3B2809),
      )
    RankTier.PLATINUM ->
      RankVisualStyle(
        primary = Color(0xFF38BDF8),
        secondary = Color(0xFF0369A1),
        highlight = Color(0xFFE0F2FE),
        glow = Color(0xFF38BDF8),
        container = Color(0xFF0C3654),
      )
    RankTier.DIAMOND ->
      RankVisualStyle(
        primary = AppleBlue,
        secondary = Color(0xFF0047AB),
        highlight = AppleBlueBright,
        glow = AppleBlue,
        container = Color(0xFF0A2A5E),
      )
    RankTier.HEROIC ->
      RankVisualStyle(
        primary = Color(0xFFFF3B30),
        secondary = Color(0xFF8E1B16),
        highlight = Color(0xFFFFB4AF),
        glow = Color(0xFFFF3B30),
        container = Color(0xFF471212),
      )
    RankTier.MASTER ->
      RankVisualStyle(
        primary = Color(0xFF5856D6),
        secondary = Color(0xFF2E2C8A),
        highlight = Color(0xFFD0CFFF),
        glow = Color(0xFF5856D6),
        container = Color(0xFF201F5C),
      )
    RankTier.GRANDMASTER ->
      RankVisualStyle(
        primary = AppleBlue,
        secondary = AppleDarkSurface,
        highlight = AppleWhite,
        glow = AppleBlueBright,
        container = AppleDarkSurface,
      )
  }
}

@Composable
fun RankBadge(
  tier: RankTier,
  division: RankDivision?,
  modifier: Modifier = Modifier,
  size: Dp = 52.dp,
  showDivisionPill: Boolean = true,
) {
  val palette = rankVisualStyle(tier)
  val desc =
    if (division != null) "${tier.displayName} ${division.roman} rank badge"
    else "${tier.displayName} rank badge"

  Box(
    modifier = modifier.size(size).semantics { contentDescription = desc },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.matchParentSize()) {
      val w = this.size.width
      val h = this.size.height
      val cx = w / 2f
      val cy = h * 0.47f
      val r = minOf(w, h) * 0.42f

      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(palette.glow.copy(alpha = 0.24f), Color.Transparent),
            center = Offset(cx, cy),
            radius = r * 1.32f,
          ),
        radius = r * 1.32f,
        center = Offset(cx, cy),
      )

      if (tier.tierNumber >= 2) {
        val wingReach = r * (0.98f + (tier.tierNumber - 2) * 0.04f)
        val wingPath =
          Path().apply {
            moveTo(cx - r * 0.56f, cy - r * 0.16f)
            lineTo(cx - wingReach, cy - r * 0.42f)
            lineTo(cx - wingReach * 0.85f, cy + r * 0.08f)
            lineTo(cx - r * 0.50f, cy + r * 0.24f)
            close()

            moveTo(cx + r * 0.56f, cy - r * 0.16f)
            lineTo(cx + wingReach, cy - r * 0.42f)
            lineTo(cx + wingReach * 0.85f, cy + r * 0.08f)
            lineTo(cx + r * 0.50f, cy + r * 0.24f)
            close()
          }
        drawPath(
          path = wingPath,
          brush = Brush.verticalGradient(listOf(palette.highlight, palette.secondary)),
        )
      }

      if (tier.tierNumber == 3 || tier.tierNumber >= 6) {
        val crownPath =
          Path().apply {
            moveTo(cx - r * 0.42f, cy - r * 0.62f)
            lineTo(cx - r * 0.26f, cy - r * 1.02f)
            lineTo(cx - r * 0.08f, cy - r * 0.78f)
            lineTo(cx, cy - r * 1.12f)
            lineTo(cx + r * 0.08f, cy - r * 0.78f)
            lineTo(cx + r * 0.26f, cy - r * 1.02f)
            lineTo(cx + r * 0.42f, cy - r * 0.62f)
            close()
          }
        drawPath(
          path = crownPath,
          brush = Brush.verticalGradient(listOf(palette.highlight, palette.primary)),
        )
      }

      val crestPath =
        when (tier) {
          RankTier.BRONZE,
          RankTier.SILVER ->
            Path().apply {
              moveTo(cx, cy - r * 0.88f)
              lineTo(cx + r * 0.72f, cy - r * 0.58f)
              lineTo(cx + r * 0.58f, cy + r * 0.34f)
              lineTo(cx, cy + r * 0.88f)
              lineTo(cx - r * 0.58f, cy + r * 0.34f)
              lineTo(cx - r * 0.72f, cy - r * 0.58f)
              close()
            }
          RankTier.GOLD,
          RankTier.PLATINUM ->
            Path().apply {
              moveTo(cx, cy - r * 0.92f)
              lineTo(cx + r * 0.78f, cy - r * 0.46f)
              lineTo(cx + r * 0.78f, cy + r * 0.24f)
              lineTo(cx, cy + r * 0.92f)
              lineTo(cx - r * 0.78f, cy + r * 0.24f)
              lineTo(cx - r * 0.78f, cy - r * 0.46f)
              close()
            }
          RankTier.DIAMOND ->
            Path().apply {
              moveTo(cx, cy - r * 0.96f)
              lineTo(cx + r * 0.54f, cy - r * 0.68f)
              lineTo(cx + r * 0.86f, cy - r * 0.08f)
              lineTo(cx + r * 0.52f, cy + r * 0.56f)
              lineTo(cx, cy + r * 0.95f)
              lineTo(cx - r * 0.52f, cy + r * 0.56f)
              lineTo(cx - r * 0.86f, cy - r * 0.08f)
              lineTo(cx - r * 0.54f, cy - r * 0.68f)
              close()
            }
          RankTier.HEROIC,
          RankTier.MASTER,
          RankTier.GRANDMASTER ->
            Path().apply {
              moveTo(cx, cy - r * 0.94f)
              lineTo(cx + r * 0.76f, cy - r * 0.52f)
              lineTo(cx + r * 0.64f, cy + r * 0.28f)
              lineTo(cx, cy + r * 0.96f)
              lineTo(cx - r * 0.64f, cy + r * 0.28f)
              lineTo(cx - r * 0.76f, cy - r * 0.52f)
              close()
            }
        }

      drawPath(
        path = crestPath,
        brush =
          Brush.linearGradient(
            colors = listOf(palette.primary, palette.secondary),
            start = Offset(cx - r, cy - r),
            end = Offset(cx + r, cy + r),
          ),
      )
      drawPath(
        path = crestPath,
        color = palette.highlight.copy(alpha = 0.88f),
        style = Stroke(width = (r * 0.11f).coerceAtLeast(1.5f), join = StrokeJoin.Round),
      )

      val innerCrest =
        Path().apply {
          moveTo(cx, cy - r * 0.64f)
          lineTo(cx + r * 0.48f, cy - r * 0.36f)
          lineTo(cx + r * 0.40f, cy + r * 0.20f)
          lineTo(cx, cy + r * 0.64f)
          lineTo(cx - r * 0.40f, cy + r * 0.20f)
          lineTo(cx - r * 0.48f, cy - r * 0.36f)
          close()
        }
      drawPath(path = innerCrest, color = AppleDarkSurface.copy(alpha = 0.86f))

      when {
        tier.tierNumber <= 3 -> {
          val count = tier.tierNumber
          for (i in 0 until count) {
            val offsetY = (i - (count - 1) / 2f) * r * 0.22f
            val chev =
              Path().apply {
                moveTo(cx - r * 0.24f, cy + offsetY + r * 0.08f)
                lineTo(cx, cy + offsetY - r * 0.12f)
                lineTo(cx + r * 0.24f, cy + offsetY + r * 0.08f)
              }
            drawPath(
              path = chev,
              color = palette.highlight,
              style = Stroke(width = (r * 0.10f).coerceAtLeast(1.5f), cap = StrokeCap.Round),
            )
          }
        }
        tier == RankTier.PLATINUM || tier == RankTier.DIAMOND -> {
          val gem =
            Path().apply {
              moveTo(cx, cy - r * 0.38f)
              lineTo(cx + r * 0.28f, cy)
              lineTo(cx, cy + r * 0.38f)
              lineTo(cx - r * 0.28f, cy)
              close()
            }
          drawPath(
            path = gem,
            brush = Brush.verticalGradient(listOf(palette.highlight, palette.primary)),
          )
        }
        else -> {
          val star = Path()
          val points = 6
          for (i in 0 until points * 2) {
            val angle = (i * Math.PI / points) - Math.PI / 2.0
            val rad = if (i % 2 == 0) r * 0.38f else r * 0.17f
            val px = cx + (cos(angle) * rad).toFloat()
            val py = cy + (sin(angle) * rad).toFloat()
            if (i == 0) star.moveTo(px, py) else star.lineTo(px, py)
          }
          star.close()
          drawPath(
            path = star,
            brush =
              Brush.radialGradient(
                colors = listOf(palette.highlight, palette.primary),
                center = Offset(cx, cy),
                radius = r * 0.42f,
              ),
          )
        }
      }
    }

    if (showDivisionPill && division != null) {
      Surface(
        modifier = Modifier.align(Alignment.BottomCenter),
        shape = PillShape,
        color = palette.container,
        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.85f)),
      ) {
        Text(
          text = division.roman,
          style = MonoBadgeStyle.copy(fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.ExtraBold),
          color = palette.highlight,
          modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
      }
    }
  }
}

@Composable
fun RankDashboardCard(
  rankInfo: RankProgressInfo,
  modifier: Modifier = Modifier,
  compact: Boolean = true,
  xpDeltaNotice: XpDeltaNotice? = null,
  unlockedRewardsCount: Int = 0,
  totalRewardsCount: Int = 0,
  onClick: (() -> Unit)? = null,
  onSeeAllRanksClick: (() -> Unit)? = null,
) {
  val animatedProgress by
    animateFloatAsState(
      targetValue = rankInfo.progressFraction,
      animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
      label = "rank_progress_bar",
    )

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .then(if (compact) Modifier.padding(horizontal = 16.dp, vertical = 8.dp) else Modifier)
        .clip(if (compact) MaterialTheme.shapes.large else MaterialTheme.shapes.extraLarge)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .testTag(if (compact) "persistent_total_xp_bar" else "rewards_hero_card"),
    shape = if (compact) MaterialTheme.shapes.large else MaterialTheme.shapes.extraLarge,
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = if (compact) 4.dp else 5.dp,
    border = BorderStroke(0.5.dp, MaterialTheme.appleColors.subtleDivider),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(
            horizontal = if (compact) 14.dp else 20.dp,
            vertical = if (compact) 12.dp else 18.dp,
          ),
      verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        RankBadge(
          tier = rankInfo.tier,
          division = rankInfo.division,
          size = if (compact) 46.dp else 64.dp,
        )

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = rankInfo.fullRankTitle,
              style =
                if (compact) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            DivisionPips(
              activeDivision = rankInfo.division,
              activeColor = AppleBlue,
            )
          }

          Text(
            text =
              if (compact) "${rankInfo.totalRankPoints} RP · ${rankInfo.totalXp} Total XP"
              else "Tier ${rankInfo.tier.tierNumber} / ${RankTier.entries.size} · ${rankInfo.tier.crestSubtitle}",
            style = MaterialTheme.typography.labelMedium,
            color = if (compact) MaterialTheme.appleColors.secondaryText else AppleBlue,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Column(
          horizontalAlignment = Alignment.End,
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Surface(
            shape = PillShape,
            color = MaterialTheme.appleColors.accentSoftContainer,
          ) {
            Text(
              text = "${rankInfo.totalRankPoints} RP",
              style = MonoBadgeStyle,
              color = MaterialTheme.appleColors.accentText,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }

          AnimatedVisibility(
            visible = xpDeltaNotice != null && xpDeltaNotice.deltaXp != 0,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(240)),
          ) {
            val delta = xpDeltaNotice?.deltaXp ?: 0
            val gain = delta >= 0
            Surface(
              shape = PillShape,
              color =
                if (gain) MaterialTheme.appleColors.positiveContainer
                else MaterialTheme.appleColors.negativeContainer,
            ) {
              Text(
                text = if (gain) "+$delta XP" else "$delta XP",
                style = MonoBadgeStyle.copy(fontSize = 10.sp),
                color =
                  if (gain) MaterialTheme.appleColors.positiveText
                  else MaterialTheme.appleColors.negativeText,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
          }
        }
      }

      // Smooth Apple Blue progress bar
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(if (compact) 7.dp else 9.dp)
            .clip(PillShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
      ) {
        val barFraction = animatedProgress.coerceIn(0f, 1f)
        if (barFraction > 0f) {
          Box(
            modifier =
              Modifier.fillMaxWidth(barFraction)
                .fillMaxHeight()
                .clip(PillShape)
                .background(AppleBlueSubtleTintGradient),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text =
            if (rankInfo.isMaxRank) {
              "MAX RANK ACHIEVED · ${rankInfo.totalRankPoints} RP"
            } else {
              "${rankInfo.pointsIntoCurrentDivision} / ${rankInfo.pointsRequiredForNextDivision} RP to ${rankInfo.nextRankTitle}"
            },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.appleColors.secondaryText,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )

        if (!compact && totalRewardsCount > 0) {
          Text(
            text = "$unlockedRewardsCount / $totalRewardsCount Unlocked",
            style = MonoBadgeStyle,
            color = MaterialTheme.appleColors.accentText,
            maxLines = 1,
          )
        } else if (!rankInfo.isMaxRank) {
          Text(
            text = "${rankInfo.pointsRemainingToNextRank} RP left",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = AppleBlue,
            maxLines = 1,
          )
        }
      }

      if (onSeeAllRanksClick != null) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "8 Ranks · 24 Divisions",
            style = MaterialTheme.typography.labelSmall,
            color = AppleMutedGray,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )

          Surface(
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .clip(PillShape)
                .clickable(onClick = onSeeAllRanksClick)
                .testTag(if (compact) "home_see_all_ranks_button" else "rewards_see_all_ranks_button"),
            shape = PillShape,
            color = MaterialTheme.appleColors.accentSoftContainer,
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.EmojiEvents,
                contentDescription = null,
                tint = AppleBlue,
                modifier = Modifier.size(13.dp),
              )
              Text(
                text = "See All Ranks",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.appleColors.accentText,
              )
              Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.appleColors.accentText,
                modifier = Modifier.size(14.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun DivisionPips(
  activeDivision: RankDivision,
  activeColor: Color,
) {
  val activeCount = activeDivision.stepOrder + 1
  Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
    repeat(3) { index ->
      val lit = index < activeCount
      Box(
        modifier =
          Modifier.width(if (lit) 10.dp else 6.dp)
            .height(4.dp)
            .clip(CircleShape)
            .background(if (lit) activeColor else AppleMutedGray.copy(alpha = 0.4f)),
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllRanksBottomSheet(
  rankInfo: RankProgressInfo,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
    modifier = Modifier.testTag("all_ranks_sheet"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        RankBadge(
          tier = rankInfo.tier,
          division = rankInfo.division,
          size = 44.dp,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "All Ranks & XP Ladder",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Current: ${rankInfo.fullRankTitle} · ${rankInfo.totalRankPoints} XP",
            style = MonoBadgeStyle,
            color = AppleBlue,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("close_all_ranks_sheet_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = "Close all ranks sheet",
            tint = MaterialTheme.appleColors.secondaryText,
          )
        }
      }

      HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.appleColors.subtleDivider)

      LazyColumn(
        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        items(
          items = RankTier.entries,
          key = { it.tierNumber },
          contentType = { "rank_tier_card" },
        ) { tier ->
          val palette = rankVisualStyle(tier)
          val tierDivisions = RankSystem.allDivisions.filter { it.tier == tier }
          val tierFloorXp = tierDivisions.firstOrNull()?.floorPoints ?: 0
          val isCurrentTier = rankInfo.tier == tier
          val isTierUnlocked = rankInfo.totalRankPoints >= tierFloorXp

          Surface(
            modifier = Modifier.fillMaxWidth().testTag("rank_tier_item_${tier.displayName.lowercase()}"),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = if (isCurrentTier) 4.dp else 2.dp,
            border =
              BorderStroke(
                width = if (isCurrentTier) 1.5.dp else 0.5.dp,
                color =
                  when {
                    isCurrentTier -> AppleBlue
                    isTierUnlocked -> AppleBlue.copy(alpha = 0.35f)
                    else -> MaterialTheme.appleColors.subtleDivider
                  },
              ),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                RankBadge(
                  tier = tier,
                  division = null,
                  size = 46.dp,
                  showDivisionPill = false,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = "${tier.tierNumber}. ${tier.displayName}",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = tier.crestSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.appleColors.secondaryText,
                  )
                }
                Surface(
                  shape = PillShape,
                  color =
                    if (isTierUnlocked) MaterialTheme.appleColors.accentSoftContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                  Text(
                    text = "$tierFloorXp XP+",
                    style = MonoBadgeStyle,
                    color =
                      if (isTierUnlocked) MaterialTheme.appleColors.accentText
                      else MaterialTheme.appleColors.secondaryText,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                  )
                }
              }

              HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.appleColors.subtleDivider)

              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tierDivisions.forEach { spec ->
                  val isCurrentDiv = spec.globalIndex == rankInfo.globalRankIndex
                  val isDivUnlocked = rankInfo.totalRankPoints >= spec.floorPoints
                  val xpNeeded = (spec.floorPoints - rankInfo.totalRankPoints).coerceAtLeast(0)

                  Surface(
                    shape = RoundedCornerShape(14.dp),
                    color =
                      when {
                        isCurrentDiv -> MaterialTheme.appleColors.accentSoftContainer
                        isDivUnlocked -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        else -> MaterialTheme.colorScheme.background
                      },
                    border =
                      BorderStroke(
                        if (isCurrentDiv) 1.dp else 0.5.dp,
                        when {
                          isCurrentDiv -> AppleBlue
                          else -> MaterialTheme.appleColors.subtleDivider
                        },
                      ),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Surface(
                        shape = PillShape,
                        color = palette.container,
                      ) {
                        Text(
                          text = spec.division.roman,
                          style = MonoBadgeStyle,
                          color = palette.highlight,
                          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                      }

                      Text(
                        text = spec.fullTitle,
                        style = MaterialTheme.typography.bodyMedium.copy(
                          fontWeight = if (isCurrentDiv) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color =
                          if (isDivUnlocked) MaterialTheme.colorScheme.onSurface
                          else MaterialTheme.appleColors.secondaryText,
                        modifier = Modifier.weight(1f),
                      )

                      Text(
                        text = "${spec.floorPoints} XP",
                        style = MonoBadgeStyle,
                        color = if (isDivUnlocked) AppleBlue else AppleMutedGray,
                      )

                      when {
                        isCurrentDiv -> {
                          Surface(
                            shape = PillShape,
                            color = AppleBlue,
                          ) {
                            Text(
                              text = "CURRENT",
                              style = MonoBadgeStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.ExtraBold),
                              color = AppleWhite,
                              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                          }
                        }
                        isDivUnlocked -> {
                          Surface(
                            shape = PillShape,
                            color = MaterialTheme.appleColors.positiveContainer,
                          ) {
                            Row(
                              modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                              verticalAlignment = Alignment.CenterVertically,
                              horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                              Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = MaterialTheme.appleColors.positiveText,
                                modifier = Modifier.size(11.dp),
                              )
                              Text(
                                text = "UNLOCKED",
                                style = MonoBadgeStyle.copy(fontSize = 9.sp),
                                color = MaterialTheme.appleColors.positiveText,
                              )
                            }
                          }
                        }
                        else -> {
                          Text(
                            text = "+$xpNeeded XP",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppleMutedGray,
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
      }
    }
  }
}
