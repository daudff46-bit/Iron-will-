package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ActivityLogEntity
import com.example.data.DisciplineRepository
import com.example.data.FinishDayResult
import com.example.data.HabitEntity
import com.example.data.LevelSystem
import com.example.ui.theme.AppleBlue
import com.example.ui.theme.AppleMutedGray
import com.example.ui.theme.AppleOrange
import com.example.ui.theme.AppleRed
import com.example.ui.theme.AppleWhite
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.MonoMetricLarge
import com.example.ui.theme.PillShape
import com.example.ui.theme.appleColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private object DateFormatters {
  val timeFormat =
    object : ThreadLocal<SimpleDateFormat>() {
      override fun initialValue(): SimpleDateFormat =
        SimpleDateFormat("h:mm a", Locale.getDefault())
    }

  val displayDateFormat =
    object : ThreadLocal<SimpleDateFormat>() {
      override fun initialValue(): SimpleDateFormat =
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    }
}

fun formatSignedXp(points: Int): String = if (points > 0) "+$points" else "$points"

fun formatDisplayDate(millis: Long): String =
  DateFormatters.displayDateFormat.get()!!.format(Date(millis))

fun formatDisplayTime(millis: Long): String =
  DateFormatters.timeFormat.get()!!.format(Date(millis))

@Immutable
data class SelectedPastDate(
  val localMiddayMillis: Long,
  val dateKey: String,
  val displayLabel: String,
  val targetHistoryDayId: Long? = null,
)

fun utcPickerMillisToSelectedPastDate(utcMillis: Long): SelectedPastDate {
  val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
  val localCal =
    Calendar.getInstance().apply {
      set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
      set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
      set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
      set(Calendar.HOUR_OF_DAY, 12)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
  val midday = localCal.timeInMillis
  return SelectedPastDate(
    localMiddayMillis = midday,
    dateKey = DisciplineRepository.formatDateKey(midday),
    displayLabel = formatDisplayDate(midday),
  )
}

@Composable
fun LivingFireFlame(
  isBurning: Boolean,
  modifier: Modifier = Modifier,
  size: Dp = 20.dp,
) {
  val outerPath = remember { Path() }
  val midPath = remember { Path() }
  val corePath = remember { Path() }
  val flameDesc = stringResource(R.string.cd_streak_icon)

  if (!isBurning) {
    Canvas(
      modifier =
        modifier.size(size).semantics {
          contentDescription = flameDesc
        }
    ) {
      val w = this.size.width
      val h = this.size.height
      outerPath.reset()
      outerPath.moveTo(w * 0.50f, h * 0.14f)
      outerPath.cubicTo(w * 0.72f, h * 0.36f, w * 0.84f, h * 0.56f, w * 0.76f, h * 0.78f)
      outerPath.cubicTo(w * 0.68f, h * 0.94f, w * 0.32f, h * 0.94f, w * 0.24f, h * 0.78f)
      outerPath.cubicTo(w * 0.16f, h * 0.56f, w * 0.30f, h * 0.38f, w * 0.50f, h * 0.14f)
      outerPath.close()
      drawPath(outerPath, color = AppleMutedGray)

      corePath.reset()
      corePath.moveTo(w * 0.50f, h * 0.48f)
      corePath.cubicTo(w * 0.60f, h * 0.62f, w * 0.64f, h * 0.76f, w * 0.50f, h * 0.84f)
      corePath.cubicTo(w * 0.36f, h * 0.76f, w * 0.40f, h * 0.62f, w * 0.50f, h * 0.48f)
      corePath.close()
      drawPath(corePath, color = AppleMutedGray.copy(alpha = 0.55f))
    }
    return
  }

  val infiniteTransition = rememberInfiniteTransition(label = "fire_flame")
  val flicker by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = (2f * PI).toFloat(),
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1350, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "flame_flicker",
    )
  val pulse by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 720, easing = LinearEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "flame_pulse",
    )

  Canvas(
    modifier =
      modifier.size(size).semantics {
        contentDescription = flameDesc
      }
  ) {
    val w = this.size.width
    val h = this.size.height
    val sway = sin(flicker) * w * 0.065f
    val secondarySway = cos(flicker * 2f) * w * 0.04f
    val lift = pulse * h * 0.05f

    drawCircle(
      color = Color(0xFFEA580C).copy(alpha = 0.24f + pulse * 0.12f),
      radius = w * (0.56f + pulse * 0.08f),
      center = Offset(w * 0.50f, h * 0.60f),
    )
    drawCircle(
      color = Color(0xFFF59E0B).copy(alpha = 0.22f + pulse * 0.12f),
      radius = w * (0.38f + pulse * 0.05f),
      center = Offset(w * 0.50f, h * 0.62f),
    )

    outerPath.reset()
    outerPath.moveTo(w * 0.50f + sway, h * (0.06f - lift * 0.4f))
    outerPath.cubicTo(
      w * 0.72f + secondarySway,
      h * 0.28f,
      w * 0.90f,
      h * 0.52f,
      w * 0.78f,
      h * 0.78f,
    )
    outerPath.cubicTo(
      w * 0.68f,
      h * 0.96f,
      w * 0.32f,
      h * 0.96f,
      w * 0.22f,
      h * 0.78f,
    )
    outerPath.cubicTo(
      w * 0.10f,
      h * 0.52f,
      w * 0.30f - secondarySway,
      h * 0.32f,
      w * 0.50f + sway,
      h * (0.06f - lift * 0.4f),
    )
    outerPath.close()
    drawPath(outerPath, color = Color(0xFFF97316))

    midPath.reset()
    midPath.moveTo(w * 0.50f - sway * 0.6f, h * (0.24f - lift * 0.3f))
    midPath.cubicTo(
      w * 0.68f,
      h * 0.42f,
      w * 0.76f,
      h * 0.62f,
      w * 0.68f,
      h * 0.80f,
    )
    midPath.cubicTo(
      w * 0.60f,
      h * 0.92f,
      w * 0.40f,
      h * 0.92f,
      w * 0.32f,
      h * 0.80f,
    )
    midPath.cubicTo(
      w * 0.24f,
      h * 0.62f,
      w * 0.34f,
      h * 0.44f,
      w * 0.50f - sway * 0.6f,
      h * (0.24f - lift * 0.3f),
    )
    midPath.close()
    drawPath(midPath, color = Color(0xFFFBBF24))

    corePath.reset()
    corePath.moveTo(w * 0.50f + sway * 0.35f, h * 0.48f)
    corePath.cubicTo(
      w * 0.62f,
      h * 0.62f,
      w * 0.62f,
      h * 0.78f,
      w * 0.50f,
      h * 0.86f,
    )
    corePath.cubicTo(
      w * 0.38f,
      h * 0.78f,
      w * 0.38f,
      h * 0.62f,
      w * 0.50f + sway * 0.35f,
      h * 0.48f,
    )
    corePath.close()
    drawPath(corePath, color = Color(0xFFFEF08A))

    val sparkProgress = (flicker / (2f * PI.toFloat()))
    val sparkY = h * (0.26f - sparkProgress * 0.20f)
    val sparkX = w * (0.50f + sin(flicker * 2f) * 0.14f)
    drawCircle(
      color = Color(0xFFFDE047).copy(alpha = (1f - sparkProgress).coerceIn(0f, 0.9f)),
      radius = w * 0.045f,
      center = Offset(sparkX, sparkY),
    )
  }
}

@Composable
fun DisciplineTopBar(
  currentStreak: Int,
  isPenaltyLocked: Boolean,
  onStreakClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isBurning = currentStreak > 0
  val extended = MaterialTheme.appleColors

  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Surface(
          shape = CircleShape,
          color = if (isPenaltyLocked) extended.negativeContainer else extended.accentSoftContainer,
          modifier = Modifier.size(34.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Filled.Shield,
              contentDescription = null,
              tint = if (isPenaltyLocked) extended.negativeAccent else AppleBlue,
              modifier = Modifier.size(19.dp),
            )
          }
        }
        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.onBackground,
        )
      }
      Text(
        text = stringResource(R.string.header_tagline),
        style = MaterialTheme.typography.bodySmall,
        color = extended.secondaryText,
      )
    }

    Box(
      modifier =
        Modifier.minimumInteractiveComponentSize()
          .clip(PillShape)
          .clickable(onClick = onStreakClick)
          .testTag("fire_streak_badge"),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        shape = PillShape,
        color = if (isBurning) extended.streakContainer else MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        border =
          BorderStroke(
            0.5.dp,
            if (isBurning) extended.streakAccent.copy(alpha = 0.45f) else extended.subtleDivider,
          ),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          LivingFireFlame(isBurning = isBurning, size = 18.dp)
          Text(
            text = stringResource(R.string.streak_days_format, currentStreak),
            style = MonoBadgeStyle,
            color = if (isBurning) extended.streakText else extended.secondaryText,
          )
        }
      }
    }
  }
}

@Composable
fun PenaltyLockBanner(
  remainingDays: Int,
  modifier: Modifier = Modifier,
) {
  val extended = MaterialTheme.appleColors
  val countdownText =
    if (remainingDays == 1) {
      stringResource(R.string.penalty_banner_days_single)
    } else {
      stringResource(R.string.penalty_banner_days_plural, remainingDays)
    }

  Surface(
    modifier = modifier.fillMaxWidth().testTag("penalty_lock_banner"),
    shape = MaterialTheme.shapes.large,
    color = extended.negativeContainer,
    shadowElevation = 2.dp,
    border = BorderStroke(0.5.dp, extended.negativeAccent.copy(alpha = 0.35f)),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.WarningAmber,
            contentDescription = stringResource(R.string.cd_penalty_warning),
            tint = extended.negativeAccent,
            modifier = Modifier.size(22.dp),
          )
          Text(
            text = stringResource(R.string.penalty_banner_title),
            style = MaterialTheme.typography.titleMedium,
            color = extended.negativeText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Surface(
          shape = PillShape,
          color = extended.negativeAccent,
        ) {
          Text(
            text = countdownText,
            style = MonoBadgeStyle,
            color = AppleWhite,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }

      Text(
        text = stringResource(R.string.penalty_banner_warning, remainingDays),
        style = MaterialTheme.typography.bodyMedium,
        color = extended.negativeText.copy(alpha = 0.90f),
      )
    }
  }
}

@Composable
fun ScoreHeroCard(
  todayScore: Int,
  isPenaltyLocked: Boolean,
  isTodayCompleted: Boolean,
  onFinishDayClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isPassing = todayScore >= 0
  val extended = MaterialTheme.appleColors

  Surface(
    modifier = modifier.fillMaxWidth().testTag("today_score_card"),
    shape = MaterialTheme.shapes.extraLarge,
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 4.dp,
    border = BorderStroke(0.5.dp, extended.subtleDivider),
  ) {
    Column(
      modifier = Modifier.padding(22.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.today_score_label),
          style = MaterialTheme.typography.labelMedium,
          color = extended.secondaryText,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )

        Surface(
          shape = PillShape,
          color = if (isPenaltyLocked) extended.negativeContainer else extended.accentSoftContainer,
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Icon(
              imageVector = if (isPenaltyLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
              contentDescription = null,
              tint = if (isPenaltyLocked) extended.negativeText else extended.accentText,
              modifier = Modifier.size(13.dp),
            )
            Text(
              text =
                if (isPenaltyLocked) {
                  stringResource(R.string.gaming_status_locked)
                } else {
                  stringResource(R.string.gaming_status_unlocked)
                },
              style = MaterialTheme.typography.labelSmall,
              color = if (isPenaltyLocked) extended.negativeText else extended.accentText,
            )
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "${formatSignedXp(todayScore)} XP",
          style = MonoMetricLarge,
          color = if (isPassing) MaterialTheme.colorScheme.onSurface else extended.negativeText,
        )
        Text(
          text =
            when {
              isTodayCompleted -> stringResource(R.string.score_today_completed_hint)
              isPassing -> stringResource(R.string.score_passing_hint)
              else -> stringResource(R.string.score_failing_hint)
            },
          style = MaterialTheme.typography.bodyMedium,
          color = if (isTodayCompleted) extended.positiveText else extended.secondaryText,
        )
      }

      Button(
        onClick = onFinishDayClick,
        enabled = !isTodayCompleted,
        modifier =
          Modifier.fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .testTag("finish_day_button"),
        shape = PillShape,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = if (isPassing) AppleBlue else AppleRed,
            contentColor = AppleWhite,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = extended.positiveText,
          ),
      ) {
        Icon(
          imageVector = if (isTodayCompleted) Icons.Filled.CheckCircle else Icons.Filled.Flag,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text =
            if (isTodayCompleted) stringResource(R.string.day_already_finished_button)
            else stringResource(R.string.finish_day_button),
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}

@Composable
fun HabitQuickTapCard(
  habit: HabitEntity,
  isCompletedToday: Boolean,
  onTap: () -> Unit,
  onEdit: () -> Unit,
  onRequestDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isPositive = habit.points >= 0
  val extended = MaterialTheme.appleColors

  val cardShape = remember { RoundedCornerShape(22.dp) }
  val cardBackground by
    animateColorAsState(
      targetValue =
        when {
          isCompletedToday && isPositive -> extended.accentSoftContainer
          isCompletedToday && !isPositive -> extended.negativeContainer
          else -> MaterialTheme.colorScheme.surface
        },
      animationSpec = tween(durationMillis = 180),
      label = "habit_card_bg",
    )
  val borderColor by
    animateColorAsState(
      targetValue =
        when {
          isCompletedToday && isPositive -> AppleBlue.copy(alpha = 0.45f)
          isCompletedToday -> AppleRed.copy(alpha = 0.45f)
          else -> extended.subtleDivider
        },
      animationSpec = tween(durationMillis = 180),
      label = "habit_card_border",
    )
  val circleFillColor by
    animateColorAsState(
      targetValue =
        when {
          isCompletedToday && isPositive -> AppleBlue
          isCompletedToday -> AppleRed
          isPositive -> extended.accentSoftContainer
          else -> extended.negativeContainer
        },
      animationSpec = tween(durationMillis = 180),
      label = "habit_circle_bg",
    )
  val circleBorderColor by
    animateColorAsState(
      targetValue =
        when {
          isCompletedToday && isPositive -> AppleBlue
          isCompletedToday -> AppleRed
          isPositive -> AppleBlue.copy(alpha = 0.35f)
          else -> AppleRed.copy(alpha = 0.35f)
        },
      animationSpec = tween(durationMillis = 180),
      label = "habit_circle_border",
    )

  var menuExpanded by remember { mutableStateOf(false) }
  val checkContentDesc =
    if (isCompletedToday) stringResource(R.string.cd_habit_checked)
    else stringResource(R.string.cd_check_habit)

  Surface(
    modifier = modifier.heightIn(min = 104.dp).testTag("habit_card_${habit.id}"),
    shape = cardShape,
    color = cardBackground,
    shadowElevation = if (isCompletedToday) 1.dp else 3.dp,
    border = BorderStroke(0.5.dp, borderColor),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 10.dp),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = PillShape,
          color =
            if (isPositive) {
              if (isCompletedToday) AppleBlue.copy(alpha = 0.16f) else extended.accentSoftContainer
            } else {
              extended.negativeContainer
            },
        ) {
          Text(
            text = "${formatSignedXp(habit.points)} XP",
            style = MonoBadgeStyle,
            color = if (isPositive) extended.accentText else extended.negativeText,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }

        Box {
          IconButton(
            onClick = { menuExpanded = true },
            modifier = Modifier.testTag("habit_menu_${habit.id}"),
          ) {
            Icon(
              imageVector = Icons.Filled.MoreVert,
              contentDescription = stringResource(R.string.cd_habit_options),
              tint = extended.mutedPlaceholder,
              modifier = Modifier.size(18.dp),
            )
          }

          if (menuExpanded) {
            DropdownMenu(
              expanded = true,
              onDismissRequest = { menuExpanded = false },
              containerColor = MaterialTheme.colorScheme.surface,
            ) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.edit_option), color = MaterialTheme.colorScheme.onSurface) },
                leadingIcon = {
                  Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = null,
                    tint = AppleBlue,
                  )
                },
                onClick = {
                  menuExpanded = false
                  onEdit()
                },
                modifier = Modifier.testTag("edit_habit_${habit.id}"),
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.delete_option), color = extended.negativeText) },
                leadingIcon = {
                  Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = null,
                    tint = extended.negativeText,
                  )
                },
                onClick = {
                  menuExpanded = false
                  onRequestDelete()
                },
                modifier = Modifier.testTag("delete_habit_${habit.id}"),
              )
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = habit.title,
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )

        IconButton(
          onClick = onTap,
          enabled = !isCompletedToday,
          modifier =
            Modifier.semantics { contentDescription = checkContentDesc }
              .testTag("habit_check_${habit.id}"),
        ) {
          Surface(
            modifier = Modifier.size(38.dp),
            shape = CircleShape,
            color = circleFillColor,
            border = BorderStroke(1.5.dp, circleBorderColor),
          ) {
            Box(contentAlignment = Alignment.Center) {
              if (isCompletedToday) {
                Icon(
                  imageVector = Icons.Filled.Check,
                  contentDescription = null,
                  tint = AppleWhite,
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

@Composable
fun ActivityLogRow(
  log: ActivityLogEntity,
  onUndo: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isPositive = log.points >= 0
  val extended = MaterialTheme.appleColors
  val formattedTime = remember(log.loggedAt) { formatDisplayTime(log.loggedAt) }

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 2.dp,
    border = BorderStroke(0.5.dp, extended.subtleDivider),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier =
            Modifier.size(8.dp)
              .clip(CircleShape)
              .background(if (isPositive) AppleBlue else AppleRed)
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = log.habitTitle,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = formattedTime,
            style = MaterialTheme.typography.bodySmall,
            color = extended.secondaryText,
          )
        }
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = "${formatSignedXp(log.points)} XP",
          style = MonoBadgeStyle,
          color = if (isPositive) extended.accentText else extended.negativeText,
        )
        IconButton(
          onClick = onUndo,
          modifier = Modifier.testTag("undo_log_${log.id}"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.Undo,
            contentDescription = stringResource(R.string.cd_undo_log),
            tint = extended.secondaryText,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
fun DayHistoryRow(
  entryWithLogs: HistoryDayWithLogs,
  onAddActivityToDay: () -> Unit,
  onEditPastActivity: (ActivityLogEntity) -> Unit,
  onDeletePastActivity: (ActivityLogEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  val entry = entryWithLogs.day
  val extended = MaterialTheme.appleColors
  val formattedDate = remember(entry.completedAt) { formatDisplayDate(entry.completedAt) }
  val accent = if (entry.isWin) extended.positiveText else extended.negativeText
  var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }

  Surface(
    modifier = modifier.fillMaxWidth().testTag("history_day_${entry.id}"),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 2.dp,
    border = BorderStroke(0.5.dp, extended.subtleDivider),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .clickable { expanded = !expanded }
            .defaultMinSize(minHeight = 56.dp)
            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector =
              if (entry.isWin) Icons.Filled.CheckCircle else Icons.Filled.RemoveCircleOutline,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(20.dp),
          )
          Column {
            Text(
              text = "Day #${entry.dayNumber} · $formattedDate",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            if (!entry.isWin && entry.penaltyDaysAssigned > 0) {
              Text(
                text = "${entry.penaltyDaysAssigned}-day lock triggered",
                style = MaterialTheme.typography.bodySmall,
                color = extended.negativeText,
              )
            } else if (entryWithLogs.activities.isNotEmpty()) {
              Text(
                text = "${entryWithLogs.activities.size} logged activity(s)",
                style = MaterialTheme.typography.bodySmall,
                color = extended.secondaryText,
              )
            }
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = "${formatSignedXp(entry.score)} XP",
            style = MonoBadgeStyle,
            color = accent,
          )
          Surface(
            shape = PillShape,
            color = if (entry.isWin) AppleBlue else extended.negativeContainer,
          ) {
            Text(
              text =
                if (entry.isWin) stringResource(R.string.verdict_win)
                else stringResource(R.string.verdict_penalty),
              style = MaterialTheme.typography.labelSmall,
              color = if (entry.isWin) AppleWhite else extended.negativeText,
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            )
          }
          Icon(
            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = stringResource(R.string.cd_expand_day),
            tint = extended.secondaryText,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      if (expanded) {
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
              .padding(horizontal = 12.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)

          if (entryWithLogs.activities.isEmpty()) {
            Text(
              text = stringResource(R.string.past_day_no_activities),
              style = MaterialTheme.typography.bodyMedium,
              color = extended.secondaryText,
              modifier = Modifier.padding(vertical = 4.dp),
            )
          } else {
            entryWithLogs.activities.forEach { log ->
              PastActivityItemRow(
                log = log,
                onEdit = { onEditPastActivity(log) },
                onDelete = { onDeletePastActivity(log) },
              )
            }
          }

          OutlinedButton(
            onClick = onAddActivityToDay,
            shape = PillShape,
            modifier =
              Modifier.fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("add_past_activity_${entry.id}"),
            border = BorderStroke(0.5.dp, extended.subtleDivider),
          ) {
            Icon(
              imageVector = Icons.Filled.Add,
              contentDescription = null,
              tint = AppleBlue,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.past_activity_add_to_day),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun PastActivityItemRow(
  log: ActivityLogEntity,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val isPositive = log.points >= 0
  val extended = MaterialTheme.appleColors
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(0.5.dp, extended.subtleDivider),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier =
            Modifier.size(7.dp)
              .clip(CircleShape)
              .background(if (isPositive) AppleBlue else AppleRed)
        )
        Text(
          text = log.habitTitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = "${formatSignedXp(log.points)} XP",
          style = MonoBadgeStyle,
          color = if (isPositive) extended.accentText else extended.negativeText,
        )
        IconButton(
          onClick = onEdit,
          modifier = Modifier.testTag("edit_past_activity_${log.id}"),
        ) {
          Icon(
            imageVector = Icons.Filled.Edit,
            contentDescription = stringResource(R.string.cd_edit_past_activity),
            tint = extended.secondaryText,
            modifier = Modifier.size(18.dp),
          )
        }
        IconButton(
          onClick = onDelete,
          modifier = Modifier.testTag("delete_past_activity_${log.id}"),
        ) {
          Icon(
            imageVector = Icons.Filled.DeleteOutline,
            contentDescription = stringResource(R.string.cd_delete_past_activity),
            tint = extended.negativeText,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
fun FireStreakDialog(
  currentStreak: Int,
  totalBonusXp: Int,
  nextMilestoneDays: Int,
  nextMilestoneXp: Int,
  onDismiss: () -> Unit,
) {
  val isBurning = currentStreak > 0
  val extended = MaterialTheme.appleColors
  val daysIntoWeek = currentStreak % 7
  val progress = if (currentStreak == 0) 0f else (if (daysIntoWeek == 0) 1f else daysIntoWeek / 7f)

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    textContentColor = extended.secondaryText,
    icon = {
      LivingFireFlame(isBurning = isBurning, size = 40.dp)
    },
    title = {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = stringResource(R.string.fire_streak_dialog_title),
          style = MaterialTheme.typography.titleLarge,
        )
        Surface(
          shape = PillShape,
          color = if (isBurning) extended.streakContainer else MaterialTheme.colorScheme.surfaceVariant,
        ) {
          Text(
            text =
              if (isBurning) stringResource(R.string.fire_streak_burning)
              else stringResource(R.string.fire_streak_extinguished),
            style = MaterialTheme.typography.labelSmall,
            color = if (isBurning) extended.streakText else extended.secondaryText,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
          )
        }
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = stringResource(R.string.fire_streak_days_progress, currentStreak, nextMilestoneDays),
          style = MonoBadgeStyle,
          color = if (isBurning) extended.streakText else MaterialTheme.colorScheme.onSurface,
        )
        LinearProgressIndicator(
          progress = { progress },
          modifier = Modifier.fillMaxWidth().height(8.dp).clip(PillShape),
          color = if (isBurning) AppleOrange else extended.mutedPlaceholder,
          trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Text(
          text = stringResource(R.string.fire_streak_next_reward, nextMilestoneDays, nextMilestoneXp),
          style = MaterialTheme.typography.bodyMedium,
          color = extended.accentText,
        )
        Text(
          text = stringResource(R.string.fire_streak_total_bonus, totalBonusXp),
          style = MonoBadgeStyle,
          color = MaterialTheme.colorScheme.onSurface,
        )
        HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)
        Text(
          text = stringResource(R.string.fire_streak_rule_summary),
          style = MaterialTheme.typography.bodyMedium,
          color = extended.secondaryText,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        shape = PillShape,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("close_fire_streak_button"),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = if (isBurning) AppleOrange else AppleBlue,
            contentColor = AppleWhite,
          ),
      ) {
        Text(stringResource(R.string.fire_streak_close), fontWeight = FontWeight.SemiBold)
      }
    },
  )
}

@Composable
fun WeeklyBonusMilestoneDialog(
  result: FinishDayResult,
  onDismiss: () -> Unit,
) {
  val weekNumber = (result.newStreak / 7).coerceAtLeast(1)
  val extended = MaterialTheme.appleColors
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    textContentColor = extended.secondaryText,
    icon = {
      LivingFireFlame(isBurning = true, size = 44.dp)
    },
    title = {
      Text(
        text = stringResource(R.string.fire_streak_milestone_title, weekNumber),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Text(
        text =
          stringResource(
            R.string.fire_streak_milestone_body,
            result.newStreak,
            result.weeklyBonusAwarded,
          ),
        style = MaterialTheme.typography.bodyLarge,
      )
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        shape = PillShape,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("acknowledge_bonus_button"),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = AppleOrange,
            contentColor = AppleWhite,
          ),
      ) {
        Text(stringResource(R.string.acknowledge_button), fontWeight = FontWeight.SemiBold)
      }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitEditorBottomSheet(
  initialHabit: HabitEntity?,
  onDismiss: () -> Unit,
  onSave: (title: String, pointsMagnitude: Int, isPositive: Boolean) -> Unit,
) {
  val isEdit = initialHabit != null
  val extended = MaterialTheme.appleColors
  var title by rememberSaveable(initialHabit?.id) { mutableStateOf(initialHabit?.title ?: "") }
  var pointsText by
    rememberSaveable(initialHabit?.id) {
      mutableStateOf(initialHabit?.let { abs(it.points).toString() } ?: "10")
    }
  var isPositive by
    rememberSaveable(initialHabit?.id) { mutableStateOf(initialHabit?.let { it.points >= 0 } ?: true) }

  val rawPoints = pointsText.toIntOrNull()
  val pointsError =
    when {
      pointsText.isNotEmpty() && (rawPoints == null || rawPoints <= 0) -> "Must be at least 1 XP"
      rawPoints != null && rawPoints > LevelSystem.MAX_ENTRY_XP ->
        "Max ${LevelSystem.MAX_ENTRY_XP} XP per entry"
      else -> null
    }
  val parsedPoints = rawPoints?.takeIf { it in 1..LevelSystem.MAX_ENTRY_XP }
  val canSave = title.trim().isNotEmpty() && parsedPoints != null

  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .imePadding()
          .verticalScroll(rememberScrollState())
          .navigationBarsPadding()
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(
        text =
          if (isEdit) stringResource(R.string.edit_habit_sheet_title)
          else stringResource(R.string.add_habit_sheet_title),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        FilterChip(
          selected = isPositive,
          onClick = { isPositive = true },
          shape = PillShape,
          label = {
            Text(
              text = stringResource(R.string.habit_type_positive),
              style = MaterialTheme.typography.labelLarge,
            )
          },
          modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("habit_type_positive"),
          colors =
            FilterChipDefaults.filterChipColors(
              selectedContainerColor = AppleBlue,
              selectedLabelColor = AppleWhite,
              containerColor = MaterialTheme.colorScheme.surfaceVariant,
              labelColor = extended.secondaryText,
            ),
          border = null,
        )
        FilterChip(
          selected = !isPositive,
          onClick = { isPositive = false },
          shape = PillShape,
          label = {
            Text(
              text = stringResource(R.string.habit_type_negative),
              style = MaterialTheme.typography.labelLarge,
            )
          },
          modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("habit_type_negative"),
          colors =
            FilterChipDefaults.filterChipColors(
              selectedContainerColor = AppleRed,
              selectedLabelColor = AppleWhite,
              containerColor = MaterialTheme.colorScheme.surfaceVariant,
              labelColor = extended.secondaryText,
            ),
          border = null,
        )
      }

      OutlinedTextField(
        value = title,
        onValueChange = { title = it.take(80) },
        label = { Text(stringResource(R.string.habit_name_label)) },
        placeholder = { Text(stringResource(R.string.habit_name_placeholder), color = extended.mutedPlaceholder) },
        singleLine = true,
        shape = PillShape,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth().testTag("habit_title_input"),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = if (isPositive) AppleBlue else AppleRed,
            unfocusedBorderColor = extended.subtleDivider,
          ),
      )

      OutlinedTextField(
        value = pointsText,
        onValueChange = { input ->
          if (input.length <= 3 && input.all { it.isDigit() }) {
            pointsText = input
          }
        },
        label = { Text(stringResource(R.string.habit_points_label)) },
        isError = pointsError != null,
        supportingText = pointsError?.let { { Text(it, color = extended.negativeText) } },
        prefix = {
          Text(
            text = if (isPositive) "+" else "-",
            style = MonoBadgeStyle,
            color = if (isPositive) extended.accentText else extended.negativeText,
          )
        },
        suffix = { Text("XP", style = MonoBadgeStyle, color = extended.secondaryText) },
        singleLine = true,
        shape = PillShape,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().testTag("habit_points_input"),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = if (isPositive) AppleBlue else AppleRed,
            unfocusedBorderColor = extended.subtleDivider,
          ),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        listOf(5, 10, 15, 20, 30).forEach { preset ->
          FilterChip(
            selected = pointsText == preset.toString(),
            onClick = { pointsText = preset.toString() },
            shape = PillShape,
            label = {
              Text(
                text = "${if (isPositive) "+" else "-"}$preset",
                style = MonoBadgeStyle,
              )
            },
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = if (isPositive) AppleBlue else AppleRed,
                selectedLabelColor = AppleWhite,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                labelColor = extended.secondaryText,
              ),
            border = null,
          )
        }
      }

      HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)

      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        OutlinedButton(
          onClick = onDismiss,
          shape = PillShape,
          modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
          border = BorderStroke(0.5.dp, extended.subtleDivider),
        ) {
          Text(
            text = stringResource(R.string.cancel_button),
            color = extended.secondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Button(
          onClick = {
            if (parsedPoints != null) {
              onSave(title, parsedPoints, isPositive)
            }
          },
          enabled = canSave,
          shape = PillShape,
          modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("save_habit_button"),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = if (isPositive) AppleBlue else AppleRed,
              contentColor = AppleWhite,
            ),
        ) {
          Icon(
            imageVector = if (isEdit) Icons.Filled.Edit else Icons.Filled.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text =
              if (isEdit) stringResource(R.string.save_changes_button)
              else stringResource(R.string.save_habit_button),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
fun DeleteHabitConfirmationDialog(
  habit: HabitEntity,
  onDismiss: () -> Unit,
  onConfirm: () -> Unit,
) {
  val extended = MaterialTheme.appleColors
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    textContentColor = extended.secondaryText,
    icon = {
      Icon(
        imageVector = Icons.Filled.DeleteOutline,
        contentDescription = null,
        tint = extended.negativeAccent,
        modifier = Modifier.size(30.dp),
      )
    },
    title = {
      Text(
        text = stringResource(R.string.delete_habit_dialog_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Text(
        text = stringResource(R.string.delete_habit_dialog_body, habit.title, formatSignedXp(habit.points)),
        style = MaterialTheme.typography.bodyLarge,
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        shape = PillShape,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("confirm_delete_habit_button"),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = AppleRed,
            contentColor = AppleWhite,
          ),
      ) {
        Text(stringResource(R.string.delete_button), fontWeight = FontWeight.SemiBold)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
      ) {
        Text(stringResource(R.string.cancel_button), color = extended.secondaryText)
      }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PastDatePickerModal(
  onDismiss: () -> Unit,
  onDateSelected: (SelectedPastDate) -> Unit,
) {
  val extended = MaterialTheme.appleColors
  val todayUtcMidnight = remember {
    val local = Calendar.getInstance()
    Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
      set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
      set(Calendar.MILLISECOND, 0)
    }.timeInMillis
  }
  val yesterdayUtcMidnight = remember(todayUtcMidnight) { todayUtcMidnight - 86_400_000L }
  val currentYear = remember { Calendar.getInstance().get(Calendar.YEAR) }

  val datePickerState =
    rememberDatePickerState(
      initialSelectedDateMillis = yesterdayUtcMidnight,
      selectableDates =
        object : SelectableDates {
          override fun isSelectableDate(utcTimeMillis: Long): Boolean {
            return utcTimeMillis < todayUtcMidnight
          }

          override fun isSelectableYear(year: Int): Boolean {
            return year <= currentYear
          }
        },
    )

  DatePickerDialog(
    onDismissRequest = onDismiss,
    colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    confirmButton = {
      Button(
        onClick = {
          val picked = datePickerState.selectedDateMillis ?: yesterdayUtcMidnight
          onDateSelected(utcPickerMillisToSelectedPastDate(picked))
        },
        shape = PillShape,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("confirm_past_date_button"),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = AppleBlue,
            contentColor = AppleWhite,
          ),
      ) {
        Text(stringResource(R.string.date_picker_confirm), fontWeight = FontWeight.SemiBold)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
      ) {
        Text(stringResource(R.string.cancel_button), color = extended.secondaryText)
      }
    },
  ) {
    DatePicker(
      state = datePickerState,
      colors =
        DatePickerDefaults.colors(
          containerColor = MaterialTheme.colorScheme.surface,
          titleContentColor = MaterialTheme.colorScheme.onSurface,
          headlineContentColor = AppleBlue,
          weekdayContentColor = extended.secondaryText,
          dayContentColor = MaterialTheme.colorScheme.onSurface,
          disabledDayContentColor = extended.mutedPlaceholder.copy(alpha = 0.45f),
          selectedDayContainerColor = AppleBlue,
          selectedDayContentColor = AppleWhite,
          todayContentColor = AppleBlue,
          todayDateBorderColor = AppleBlue,
        ),
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PastActivityBottomSheet(
  dateLabel: String,
  existingHabits: List<HabitEntity>,
  initialLog: ActivityLogEntity?,
  onDismiss: () -> Unit,
  onSubmit: (title: String, pointsMagnitude: Int, isPositive: Boolean) -> Unit,
) {
  val isEdit = initialLog != null
  val extended = MaterialTheme.appleColors
  var title by rememberSaveable(initialLog?.id) { mutableStateOf(initialLog?.habitTitle ?: "") }
  var pointsText by
    rememberSaveable(initialLog?.id) {
      mutableStateOf(initialLog?.let { abs(it.points).toString() } ?: "10")
    }
  var isPositive by
    rememberSaveable(initialLog?.id) { mutableStateOf(initialLog?.let { it.points >= 0 } ?: true) }

  val rawPoints = pointsText.toIntOrNull()
  val pointsError =
    when {
      pointsText.isNotEmpty() && (rawPoints == null || rawPoints <= 0) -> "Must be at least 1 XP"
      rawPoints != null && rawPoints > LevelSystem.MAX_ENTRY_XP ->
        "Max ${LevelSystem.MAX_ENTRY_XP} XP per entry"
      else -> null
    }
  val parsedPoints = rawPoints?.takeIf { it in 1..LevelSystem.MAX_ENTRY_XP }
  val canSave = title.trim().isNotEmpty() && parsedPoints != null

  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .imePadding()
          .verticalScroll(rememberScrollState())
          .navigationBarsPadding()
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text =
            if (isEdit) stringResource(R.string.past_activity_edit_title)
            else stringResource(R.string.past_activity_add_title),
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Surface(
          shape = PillShape,
          color = extended.accentSoftContainer,
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.CalendarMonth,
              contentDescription = null,
              tint = AppleBlue,
              modifier = Modifier.size(14.dp),
            )
            Text(
              text = dateLabel,
              style = MonoBadgeStyle,
              color = extended.accentText,
            )
          }
        }
      }

      if (!isEdit && existingHabits.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = stringResource(R.string.past_activity_quick_fill),
            style = MaterialTheme.typography.labelSmall,
            color = extended.secondaryText,
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(
              items = existingHabits,
              key = { it.id },
              contentType = { "quick_fill_habit" },
            ) { habit ->
              val positive = habit.points >= 0
              FilterChip(
                selected = title == habit.title && pointsText == abs(habit.points).toString() && isPositive == positive,
                onClick = {
                  title = habit.title.take(80)
                  pointsText = abs(habit.points).toString()
                  isPositive = positive
                },
                shape = PillShape,
                label = {
                  Text(
                    text = "${habit.title} (${formatSignedXp(habit.points)})",
                    style = MaterialTheme.typography.bodyMedium,
                  )
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = if (positive) AppleBlue else AppleRed,
                    selectedLabelColor = AppleWhite,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    labelColor = MaterialTheme.colorScheme.onSurface,
                  ),
                border = null,
              )
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        FilterChip(
          selected = isPositive,
          onClick = { isPositive = true },
          shape = PillShape,
          label = {
            Text(
              text = stringResource(R.string.habit_type_positive),
              style = MaterialTheme.typography.labelLarge,
            )
          },
          modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
          colors =
            FilterChipDefaults.filterChipColors(
              selectedContainerColor = AppleBlue,
              selectedLabelColor = AppleWhite,
              containerColor = MaterialTheme.colorScheme.surfaceVariant,
              labelColor = extended.secondaryText,
            ),
          border = null,
        )
        FilterChip(
          selected = !isPositive,
          onClick = { isPositive = false },
          shape = PillShape,
          label = {
            Text(
              text = stringResource(R.string.habit_type_negative),
              style = MaterialTheme.typography.labelLarge,
            )
          },
          modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
          colors =
            FilterChipDefaults.filterChipColors(
              selectedContainerColor = AppleRed,
              selectedLabelColor = AppleWhite,
              containerColor = MaterialTheme.colorScheme.surfaceVariant,
              labelColor = extended.secondaryText,
            ),
          border = null,
        )
      }

      OutlinedTextField(
        value = title,
        onValueChange = { title = it.take(80) },
        label = { Text(stringResource(R.string.habit_name_label)) },
        placeholder = { Text(stringResource(R.string.habit_name_placeholder), color = extended.mutedPlaceholder) },
        singleLine = true,
        shape = PillShape,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth().testTag("past_activity_title_input"),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = if (isPositive) AppleBlue else AppleRed,
            unfocusedBorderColor = extended.subtleDivider,
          ),
      )

      OutlinedTextField(
        value = pointsText,
        onValueChange = { input ->
          if (input.length <= 3 && input.all { it.isDigit() }) {
            pointsText = input
          }
        },
        label = { Text(stringResource(R.string.habit_points_label)) },
        isError = pointsError != null,
        supportingText = pointsError?.let { { Text(it, color = extended.negativeText) } },
        prefix = {
          Text(
            text = if (isPositive) "+" else "-",
            style = MonoBadgeStyle,
            color = if (isPositive) extended.accentText else extended.negativeText,
          )
        },
        suffix = { Text("XP", style = MonoBadgeStyle, color = extended.secondaryText) },
        singleLine = true,
        shape = PillShape,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().testTag("past_activity_points_input"),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = if (isPositive) AppleBlue else AppleRed,
            unfocusedBorderColor = extended.subtleDivider,
          ),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        listOf(5, 10, 15, 20, 30).forEach { preset ->
          FilterChip(
            selected = pointsText == preset.toString(),
            onClick = { pointsText = preset.toString() },
            shape = PillShape,
            label = {
              Text(
                text = "${if (isPositive) "+" else "-"}$preset",
                style = MonoBadgeStyle,
              )
            },
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = if (isPositive) AppleBlue else AppleRed,
                selectedLabelColor = AppleWhite,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                labelColor = extended.secondaryText,
              ),
            border = null,
          )
        }
      }

      Text(
        text = stringResource(R.string.past_activity_recalc_hint),
        style = MaterialTheme.typography.bodySmall,
        color = extended.secondaryText,
      )

      HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)

      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        OutlinedButton(
          onClick = onDismiss,
          shape = PillShape,
          modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
          border = BorderStroke(0.5.dp, extended.subtleDivider),
        ) {
          Text(
            text = stringResource(R.string.cancel_button),
            color = extended.secondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Button(
          onClick = {
            if (parsedPoints != null) {
              onSubmit(title, parsedPoints, isPositive)
            }
          },
          enabled = canSave,
          shape = PillShape,
          modifier =
            Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("save_past_activity_button"),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = if (isPositive) AppleBlue else AppleRed,
              contentColor = AppleWhite,
            ),
        ) {
          Text(
            text =
              if (isEdit) stringResource(R.string.save_changes_button)
              else stringResource(R.string.save_habit_button),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
fun EditPastActivityConfirmationDialog(
  title: String,
  signedPoints: Int,
  dateLabel: String,
  onDismiss: () -> Unit,
  onConfirm: () -> Unit,
) {
  val extended = MaterialTheme.appleColors
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    textContentColor = extended.secondaryText,
    icon = {
      Icon(
        imageVector = Icons.Filled.Edit,
        contentDescription = null,
        tint = AppleBlue,
        modifier = Modifier.size(30.dp),
      )
    },
    title = {
      Text(
        text = stringResource(R.string.edit_past_activity_confirm_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Text(
        text =
          stringResource(
            R.string.edit_past_activity_confirm_body,
            title,
            formatSignedXp(signedPoints),
            dateLabel,
          ),
        style = MaterialTheme.typography.bodyLarge,
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        shape = PillShape,
        modifier =
          Modifier.defaultMinSize(minHeight = 48.dp).testTag("confirm_edit_past_activity_button"),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = AppleBlue,
            contentColor = AppleWhite,
          ),
      ) {
        Text(stringResource(R.string.save_changes_button), fontWeight = FontWeight.SemiBold)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
      ) {
        Text(stringResource(R.string.cancel_button), color = extended.secondaryText)
      }
    },
  )
}

@Composable
fun DeletePastActivityConfirmationDialog(
  log: ActivityLogEntity,
  dateLabel: String,
  onDismiss: () -> Unit,
  onConfirm: () -> Unit,
) {
  val extended = MaterialTheme.appleColors
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    textContentColor = extended.secondaryText,
    icon = {
      Icon(
        imageVector = Icons.Filled.DeleteOutline,
        contentDescription = null,
        tint = extended.negativeAccent,
        modifier = Modifier.size(30.dp),
      )
    },
    title = {
      Text(
        text = stringResource(R.string.delete_past_activity_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Text(
        text =
          stringResource(
            R.string.delete_past_activity_body,
            log.habitTitle,
            formatSignedXp(log.points),
            dateLabel,
          ),
        style = MaterialTheme.typography.bodyLarge,
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        shape = PillShape,
        modifier =
          Modifier.defaultMinSize(minHeight = 48.dp).testTag("confirm_delete_past_activity_button"),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = AppleRed,
            contentColor = AppleWhite,
          ),
      ) {
        Text(stringResource(R.string.delete_button), fontWeight = FontWeight.SemiBold)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
      ) {
        Text(stringResource(R.string.cancel_button), color = extended.secondaryText)
      }
    },
  )
}

@Composable
fun FinishDayConfirmationDialog(
  todayScore: Int,
  remainingPenaltyDays: Int,
  projectedPenaltyDays: Int,
  onDismiss: () -> Unit,
  onConfirm: () -> Unit,
) {
  val isWin = todayScore >= 0
  val extended = MaterialTheme.appleColors
  val formattedScore = formatSignedXp(todayScore)

  val bodyText =
    when {
      isWin && remainingPenaltyDays > 0 ->
        stringResource(R.string.finish_dialog_penalty_recover_body, formattedScore)
      isWin -> stringResource(R.string.finish_dialog_win_body, formattedScore)
      else ->
        stringResource(R.string.finish_dialog_penalty_body, formattedScore, projectedPenaltyDays)
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    textContentColor = extended.secondaryText,
    icon = {
      Icon(
        imageVector = if (isWin) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
        contentDescription = null,
        tint = if (isWin) AppleBlue else AppleRed,
        modifier = Modifier.size(32.dp),
      )
    },
    title = {
      Text(
        text = stringResource(R.string.finish_dialog_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Text(text = bodyText, style = MaterialTheme.typography.bodyLarge)
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        shape = PillShape,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("confirm_finish_day_button"),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = if (isWin) AppleBlue else AppleRed,
            contentColor = AppleWhite,
          ),
      ) {
        Text(stringResource(R.string.confirm_finish_day), fontWeight = FontWeight.SemiBold)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
      ) {
        Text(stringResource(R.string.cancel_button), color = extended.secondaryText)
      }
    },
  )
}

@Composable
fun PenaltyTriggeredDialog(
  result: FinishDayResult,
  onDismiss: () -> Unit,
) {
  val extended = MaterialTheme.appleColors
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    titleContentColor = extended.negativeText,
    textContentColor = MaterialTheme.colorScheme.onSurface,
    icon = {
      Icon(
        imageVector = Icons.Filled.Lock,
        contentDescription = null,
        tint = AppleRed,
        modifier = Modifier.size(36.dp),
      )
    },
    title = {
      Text(
        text = stringResource(R.string.penalty_triggered_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Text(
        text = stringResource(R.string.penalty_triggered_body, result.remainingPenaltyDays),
        style = MaterialTheme.typography.bodyLarge,
      )
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        shape = PillShape,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("acknowledge_penalty_button"),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = AppleRed,
            contentColor = AppleWhite,
          ),
      ) {
        Text(stringResource(R.string.acknowledge_button), fontWeight = FontWeight.SemiBold)
      }
    },
  )
}
