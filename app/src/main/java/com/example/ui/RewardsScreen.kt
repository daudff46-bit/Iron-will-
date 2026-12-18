package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.LevelSystem
import com.example.data.RankSystem
import com.example.data.RankTier
import com.example.data.RewardEntity
import com.example.ui.theme.AppleBlue
import com.example.ui.theme.AppleDarkSurface
import com.example.ui.theme.AppleRed
import com.example.ui.theme.AppleWhite
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.PillShape
import com.example.ui.theme.appleColors
import java.io.File

private val REWARD_CATEGORIES = listOf("General", "Treat", "Break", "Entertainment", "Gear")

@Composable
fun RewardsScreen(
  data: DisciplineDashboardData,
  onAddCustomReward: (title: String, description: String, requiredLevel: Int, category: String, customImageUri: Uri?) -> Unit,
  onUpdateReward: (reward: RewardEntity, title: String, description: String, requiredLevel: Int, category: String, customImageUri: Uri?) -> Unit,
  onDeleteReward: (rewardId: Long) -> Unit,
  onToggleRewardCompleted: (rewardId: Long, isCompleted: Boolean) -> Unit,
  onUploadRewardImageOnce: (rewardId: Long, uri: Uri) -> Unit,
  onSeeAllRanksClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val extended = MaterialTheme.appleColors
  var showAddSheet by rememberSaveable { mutableStateOf(false) }
  var editingReward by remember { mutableStateOf<RewardEntity?>(null) }
  var deletingReward by remember { mutableStateOf<RewardEntity?>(null) }
  var pendingImageRewardId by rememberSaveable { mutableStateOf<Long?>(null) }

  val cardPhotoPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      val targetId = pendingImageRewardId
      pendingImageRewardId = null
      if (uri != null && targetId != null) {
        onUploadRewardImageOnce(targetId, uri)
      }
    }

  val customRewards = remember(data.rewards) { data.rewards.filter { !it.isMilestone } }
  val milestoneRewards = remember(data.rewards) { data.rewards.filter { it.isMilestone } }
  val rankInfo = data.rankInfo

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item(key = "rewards_hero", contentType = "rewards_hero") {
        RankDashboardCard(
          rankInfo = rankInfo,
          compact = false,
          unlockedRewardsCount = data.unlockedRewardsCount,
          totalRewardsCount = data.totalRewardsCount,
          onSeeAllRanksClick = onSeeAllRanksClick,
        )
      }

      item(key = "custom_rewards_header", contentType = "section_header") {
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "CUSTOM REWARDS",
            style = MaterialTheme.typography.labelMedium,
            color = extended.accentText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          OutlinedButton(
            onClick = { showAddSheet = true },
            shape = PillShape,
            modifier =
              Modifier.defaultMinSize(minHeight = 48.dp).testTag("add_custom_reward_button"),
            border = BorderStroke(0.5.dp, AppleBlue.copy(alpha = 0.55f)),
          ) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = AppleBlue, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Add Reward", style = MaterialTheme.typography.labelLarge, color = AppleBlue)
          }
        }
      }

      if (customRewards.isEmpty()) {
        item(key = "custom_rewards_empty", contentType = "empty_card") {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 2.dp,
            border = BorderStroke(0.5.dp, extended.subtleDivider),
          ) {
            Text(
              text =
                "No custom rewards yet. Add your own real-life rewards and choose the rank that unlocks them automatically.",
              style = MaterialTheme.typography.bodyMedium,
              color = extended.secondaryText,
              modifier = Modifier.padding(18.dp),
            )
          }
        }
      } else {
        items(
          items = customRewards,
          key = { "custom_${it.id}" },
          contentType = { "custom_reward" },
        ) { reward ->
          val onEditCallback = remember(reward) { { editingReward = reward } }
          val onDeleteCallback = remember(reward) { { deletingReward = reward } }
          val onUploadImageCallback =
            remember(reward.id) {
              {
                pendingImageRewardId = reward.id
                cardPhotoPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
              }
            }
          val onToggleCompletedCallback =
            remember(reward.id, onToggleRewardCompleted) {
              { checked: Boolean -> onToggleRewardCompleted(reward.id, checked) }
            }
          RewardCard(
            reward = reward,
            currentRankPoints = rankInfo.totalRankPoints,
            onEdit = onEditCallback,
            onDelete = onDeleteCallback,
            onUploadImageOnce = onUploadImageCallback,
            onToggleCompleted = onToggleCompletedCallback,
          )
        }
      }

      item(key = "milestone_rewards_header", contentType = "section_header") {
        Text(
          text = "MILESTONE REWARDS (${milestoneRewards.size} RANKS)",
          style = MaterialTheme.typography.labelMedium,
          color = extended.secondaryText,
          modifier = Modifier.padding(top = 8.dp),
        )
      }

      items(
        items = milestoneRewards,
        key = { "milestone_${it.id}" },
        contentType = { "milestone_reward" },
      ) { reward ->
        val onEditCallback = remember(reward) { { editingReward = reward } }
        val onDeleteCallback = remember(reward) { { deletingReward = reward } }
        val onUploadImageCallback =
          remember(reward.id) {
            {
              pendingImageRewardId = reward.id
              cardPhotoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              )
            }
          }
        val onToggleCompletedCallback =
          remember(reward.id, onToggleRewardCompleted) {
            { checked: Boolean -> onToggleRewardCompleted(reward.id, checked) }
          }
        RewardCard(
          reward = reward,
          currentRankPoints = rankInfo.totalRankPoints,
          onEdit = onEditCallback,
          onDelete = onDeleteCallback,
          onUploadImageOnce = onUploadImageCallback,
          onToggleCompleted = onToggleCompletedCallback,
        )
      }

      item(key = "rewards_bottom_spacer", contentType = "spacer") {
        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }

  if (showAddSheet) {
    RewardEditorBottomSheet(
      initialReward = null,
      currentTierNumber = rankInfo.tier.tierNumber,
      onDismiss = { showAddSheet = false },
      onSave = { title, desc, rankTier, category, imageUri ->
        onAddCustomReward(title, desc, rankTier, category, imageUri)
        showAddSheet = false
      },
      onRequestDelete = null,
    )
  }

  val activeEdit = editingReward
  if (activeEdit != null && !activeEdit.hasBeenEdited) {
    RewardEditorBottomSheet(
      initialReward = activeEdit,
      currentTierNumber = rankInfo.tier.tierNumber,
      onDismiss = { editingReward = null },
      onSave = { title, desc, rankTier, category, imageUri ->
        onUpdateReward(activeEdit, title, desc, rankTier, category, imageUri)
        editingReward = null
      },
      onRequestDelete = {
        editingReward = null
        deletingReward = activeEdit
      },
    )
  }

  val activeDelete = deletingReward
  if (activeDelete != null) {
    val rankLabel = RankSystem.rewardRankName(activeDelete.requiredLevel)
    AlertDialog(
      onDismissRequest = { deletingReward = null },
      containerColor = MaterialTheme.colorScheme.surface,
      title = {
        Text(
          text = if (activeDelete.isMilestone) "Delete Milestone Reward?" else "Delete Custom Reward?",
          color = MaterialTheme.colorScheme.onSurface,
        )
      },
      text = {
        Text(
          text = "Remove \"${activeDelete.title}\" ($rankLabel Rank)?",
          color = extended.secondaryText,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onDeleteReward(activeDelete.id)
            deletingReward = null
          },
          shape = PillShape,
          modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("confirm_delete_reward_button"),
          colors = ButtonDefaults.buttonColors(containerColor = AppleRed, contentColor = AppleWhite),
        ) {
          Text("Delete", fontWeight = FontWeight.SemiBold)
        }
      },
      dismissButton = {
        TextButton(
          onClick = { deletingReward = null },
          modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
          Text("Cancel", color = extended.secondaryText)
        }
      },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RewardCard(
  reward: RewardEntity,
  currentRankPoints: Int,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
  onUploadImageOnce: () -> Unit,
  onToggleCompleted: (Boolean) -> Unit,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val extended = MaterialTheme.appleColors
  val unlocked = reward.isUnlocked
  val completed = reward.isCompleted && unlocked
  val hasCustomImage = !reward.customImagePath.isNullOrBlank()
  val requiredRankTier = RankTier.fromTierNumber(reward.requiredLevel)
  val requiredRankName = requiredRankTier.displayName
  val pointsAway =
    (RankSystem.floorPointsForTierNumber(reward.requiredLevel) - currentRankPoints).coerceAtLeast(0)
  val rankPalette = rankVisualStyle(requiredRankTier)

  Surface(
    modifier = Modifier.fillMaxWidth().testTag("reward_card_${reward.id}"),
    shape = MaterialTheme.shapes.large,
    color =
      when {
        completed -> extended.positiveContainer
        unlocked -> extended.accentSoftContainer.copy(alpha = 0.72f)
        else -> MaterialTheme.colorScheme.surface
      },
    shadowElevation = 3.dp,
    border =
      BorderStroke(
        0.5.dp,
        when {
          completed -> extended.positiveAccent.copy(alpha = 0.55f)
          unlocked -> AppleBlue.copy(alpha = 0.45f)
          else -> extended.subtleDivider
        },
      ),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (unlocked) extended.accentSoftContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.5.dp, if (unlocked) AppleBlue.copy(alpha = 0.4f) else extended.subtleDivider),
        modifier =
          Modifier.size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .then(
              if (!hasCustomImage) {
                Modifier.testTag("upload_reward_image_${reward.id}")
                  .clickable(onClick = onUploadImageOnce)
              } else {
                Modifier
              }
            ),
      ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          if (hasCustomImage) {
            AsyncImage(
              model = File(reward.customImagePath!!),
              contentDescription = "${reward.title} custom image",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
            if (!unlocked) {
              Box(
                modifier =
                  Modifier.align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(AppleDarkSurface.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Filled.Lock,
                  contentDescription = "Locked reward",
                  tint = AppleWhite,
                  modifier = Modifier.size(10.dp),
                )
              }
            }
          } else {
            Icon(
              imageVector =
                when {
                  unlocked && reward.isMilestone -> Icons.Filled.MilitaryTech
                  unlocked -> Icons.Filled.EmojiEvents
                  else -> Icons.Filled.Lock
                },
              contentDescription =
                if (unlocked) "Unlocked reward, tap to upload custom image once"
                else "Locked reward, tap to upload custom image once",
              tint = if (unlocked) AppleBlue else extended.mutedPlaceholder,
              modifier = Modifier.size(22.dp),
            )
            Box(
              modifier =
                Modifier.align(Alignment.BottomEnd)
                  .padding(3.dp)
                  .size(15.dp)
                  .clip(CircleShape)
                  .background(AppleBlue),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Filled.AddPhotoAlternate,
                contentDescription = null,
                tint = AppleWhite,
                modifier = Modifier.size(9.dp),
              )
            }
          }
        }
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(
          verticalArrangement = Arrangement.spacedBy(4.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Surface(
            shape = PillShape,
            color = if (unlocked) AppleBlue else rankPalette.container,
          ) {
            Text(
              text = requiredRankName.uppercase(),
              style = MonoBadgeStyle,
              color = if (unlocked) AppleWhite else rankPalette.highlight,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
          }
          if (reward.category.isNotBlank() &&
            (!reward.isMilestone || !reward.category.equals("General", ignoreCase = true))
          ) {
            Surface(
              shape = PillShape,
              color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
              Text(
                text = reward.category.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = extended.secondaryText,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
          }
          Text(
            text =
              if (unlocked) "UNLOCKED"
              else if (pointsAway > 0) "$pointsAway RP to $requiredRankName"
              else "Unlocks at $requiredRankName",
            style = MaterialTheme.typography.labelSmall,
            color = if (unlocked) extended.accentText else extended.secondaryText,
            modifier = Modifier.align(Alignment.CenterVertically),
          )
          if (completed) {
            Surface(
              shape = PillShape,
              color = extended.positiveContainer,
            ) {
              Text(
                text = "COMPLETED",
                style = MaterialTheme.typography.labelSmall,
                color = extended.positiveText,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
          }
        }

        Text(
          text = reward.title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        if (reward.description.isNotBlank()) {
          Text(
            text = reward.description,
            style = MaterialTheme.typography.bodyMedium,
            color = extended.secondaryText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        Box {
          IconButton(
            onClick = { menuExpanded = true },
            modifier = Modifier.testTag("reward_menu_${reward.id}"),
          ) {
            Icon(
              imageVector = Icons.Filled.MoreVert,
              contentDescription = "Reward options",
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
              if (!reward.hasBeenEdited) {
                DropdownMenuItem(
                  text = { Text("Edit (Once)", color = MaterialTheme.colorScheme.onSurface) },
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
                  modifier = Modifier.testTag("edit_reward_${reward.id}"),
                )
              } else {
                DropdownMenuItem(
                  text = { Text("Edit used (1/1)", color = extended.mutedPlaceholder) },
                  leadingIcon = {
                    Icon(
                      imageVector = Icons.Filled.Lock,
                      contentDescription = null,
                      tint = extended.mutedPlaceholder,
                    )
                  },
                  enabled = false,
                  onClick = { menuExpanded = false },
                  modifier = Modifier.testTag("edit_locked_reward_${reward.id}"),
                )
              }
              DropdownMenuItem(
                text = { Text("Delete", color = extended.negativeText) },
                leadingIcon = {
                  Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = null,
                    tint = extended.negativeText,
                  )
                },
                onClick = {
                  menuExpanded = false
                  onDelete()
                },
                modifier = Modifier.testTag("delete_reward_${reward.id}"),
              )
            }
          }
        }

        if (unlocked) {
          Box(
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            contentAlignment = Alignment.Center,
          ) {
            Checkbox(
              checked = completed,
              onCheckedChange = { checked -> onToggleCompleted(checked) },
              colors =
                CheckboxDefaults.colors(
                  checkedColor = AppleBlue,
                  uncheckedColor = extended.mutedPlaceholder,
                  checkmarkColor = AppleWhite,
                ),
              modifier =
                Modifier.testTag("reward_completed_checkbox_${reward.id}")
                  .semantics {
                    contentDescription =
                      if (completed) "Mark ${reward.title} as not completed"
                      else "Mark ${reward.title} as completed"
                  },
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RewardEditorBottomSheet(
  initialReward: RewardEntity?,
  currentTierNumber: Int,
  onDismiss: () -> Unit,
  onSave: (title: String, description: String, requiredRankTier: Int, category: String, customImageUri: Uri?) -> Unit,
  onRequestDelete: (() -> Unit)?,
) {
  val isEdit = initialReward != null
  val extended = MaterialTheme.appleColors
  var title by rememberSaveable(initialReward?.id) { mutableStateOf(initialReward?.title ?: "") }
  var description by
    rememberSaveable(initialReward?.id) { mutableStateOf(initialReward?.description ?: "") }
  var selectedTierNumber by
    rememberSaveable(initialReward?.id) {
      mutableStateOf(
        initialReward?.requiredLevel?.coerceIn(1, LevelSystem.MAX_REWARD_LEVEL)
          ?: (currentTierNumber + 1).coerceIn(1, LevelSystem.MAX_REWARD_LEVEL)
      )
    }
  var category by
    rememberSaveable(initialReward?.id) {
      mutableStateOf(initialReward?.category?.ifBlank { "General" } ?: "General")
    }
  var pickedImageUriString by rememberSaveable(initialReward?.id) { mutableStateOf<String?>(null) }

  val sheetPhotoPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        pickedImageUriString = uri.toString()
      }
    }

  val existingImagePath = initialReward?.customImagePath?.takeIf { it.isNotBlank() }
  val parsedPickedUri = pickedImageUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
  val canSave = title.trim().isNotEmpty()

  ModalBottomSheet(
    onDismissRequest = onDismiss,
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
      Text(
        text =
          when {
            initialReward == null -> "New Custom Reward"
            initialReward.isMilestone -> "Edit Milestone Reward"
            else -> "Edit Custom Reward"
          },
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )

      if (isEdit) {
        Text(
          text = "One-time edit: you can change this reward's details once.",
          style = MaterialTheme.typography.bodySmall,
          color = extended.accentText,
        )
      }

      OutlinedTextField(
        value = title,
        onValueChange = { title = it.take(80) },
        label = { Text("Reward title") },
        placeholder = { Text("e.g., Buy new mechanical keyboard", color = extended.mutedPlaceholder) },
        singleLine = true,
        shape = PillShape,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth().testTag("reward_title_input"),
        colors = OutlinedTextFieldDefaults.colors(
          focusedBorderColor = AppleBlue,
          unfocusedBorderColor = extended.subtleDivider,
        ),
      )

      OutlinedTextField(
        value = description,
        onValueChange = { description = it.take(240) },
        label = { Text("Description (optional)") },
        placeholder = { Text("What makes this milestone worth reaching?", color = extended.mutedPlaceholder) },
        maxLines = 2,
        shape = RoundedCornerShape(20.dp),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth().testTag("reward_description_input"),
        colors = OutlinedTextFieldDefaults.colors(
          focusedBorderColor = AppleBlue,
          unfocusedBorderColor = extended.subtleDivider,
        ),
      )

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = "Reward category",
          style = MaterialTheme.typography.labelMedium,
          color = extended.secondaryText,
        )
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          REWARD_CATEGORIES.forEach { cat ->
            val selected = category.equals(cat, ignoreCase = true)
            FilterChip(
              selected = selected,
              onClick = { category = cat },
              shape = PillShape,
              label = { Text(cat) },
              modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("reward_category_${cat.lowercase()}"),
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = AppleBlue,
                  selectedLabelColor = AppleWhite,
                  containerColor = MaterialTheme.colorScheme.surfaceVariant,
                  labelColor = extended.secondaryText,
                ),
              border = null,
            )
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = "Unlock Rank (${RankSystem.rewardRankName(1)} – ${RankSystem.rewardRankName(LevelSystem.MAX_REWARD_LEVEL)})",
          style = MaterialTheme.typography.labelMedium,
          color = extended.secondaryText,
        )
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          for (tierNum in 1..LevelSystem.MAX_REWARD_LEVEL) {
            val tier = RankTier.fromTierNumber(tierNum)
            val palette = rankVisualStyle(tier)
            val selected = selectedTierNumber == tierNum
            FilterChip(
              selected = selected,
              onClick = { selectedTierNumber = tierNum },
              shape = PillShape,
              label = { Text(tier.displayName, style = MonoBadgeStyle) },
              modifier =
                Modifier.defaultMinSize(minHeight = 48.dp)
                  .testTag("reward_rank_chip_${tier.displayName.lowercase()}"),
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = palette.container,
                  selectedLabelColor = palette.highlight,
                  containerColor = MaterialTheme.colorScheme.surfaceVariant,
                  labelColor = extended.secondaryText,
                ),
              border = null,
            )
          }
        }
        Text(
          text =
            "Unlocks automatically at ${RankSystem.rewardRankName(selectedTierNumber)} III (${RankSystem.floorPointsForTierNumber(selectedTierNumber)} RP).",
          style = MaterialTheme.typography.bodySmall,
          color = extended.accentText,
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Custom Reward Image (One-Time Upload)",
          style = MaterialTheme.typography.labelMedium,
          color = extended.secondaryText,
        )
        when {
          existingImagePath != null -> {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              AsyncImage(
                model = File(existingImagePath),
                contentDescription = "Uploaded reward image",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
              )
              Text(
                text = "Custom image locked (already uploaded once).",
                style = MaterialTheme.typography.bodySmall,
                color = extended.secondaryText,
                modifier = Modifier.weight(1f),
              )
            }
          }
          parsedPickedUri != null -> {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              AsyncImage(
                model = parsedPickedUri,
                contentDescription = "Selected reward image",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
              )
              Text(
                text = "Image selected (locks after saving).",
                style = MaterialTheme.typography.bodySmall,
                color = extended.positiveText,
                modifier = Modifier.weight(1f),
              )
              TextButton(
                onClick = { pickedImageUriString = null },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
              ) {
                Text("Remove", color = extended.secondaryText)
              }
            }
          }
          else -> {
            OutlinedButton(
              onClick = {
                sheetPhotoPicker.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
              },
              shape = PillShape,
              modifier =
                Modifier.fillMaxWidth()
                  .defaultMinSize(minHeight = 48.dp)
                  .testTag("sheet_upload_reward_image_button"),
              border = BorderStroke(0.5.dp, extended.subtleDivider),
            ) {
              Icon(
                imageVector = Icons.Filled.AddPhotoAlternate,
                contentDescription = null,
                tint = AppleBlue,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Upload Custom Image (Once)", color = MaterialTheme.colorScheme.onSurface)
            }
          }
        }
      }

      if (isEdit && onRequestDelete != null) {
        TextButton(
          onClick = onRequestDelete,
          modifier =
            Modifier.align(Alignment.End)
              .defaultMinSize(minHeight = 48.dp)
              .testTag("sheet_delete_reward_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.DeleteOutline,
            contentDescription = null,
            tint = extended.negativeText,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Delete Reward", color = extended.negativeText)
        }
      }

      HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)

      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        OutlinedButton(
          onClick = onDismiss,
          shape = PillShape,
          modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
          border = BorderStroke(0.5.dp, extended.subtleDivider),
        ) {
          Text("Cancel", color = extended.secondaryText)
        }
        Button(
          onClick = {
            onSave(title, description, selectedTierNumber, category, parsedPickedUri)
          },
          enabled = canSave,
          shape = PillShape,
          modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("save_reward_button"),
          colors = ButtonDefaults.buttonColors(containerColor = AppleBlue, contentColor = AppleWhite),
        ) {
          Text(
            text = if (isEdit) "Save Changes" else "Save Reward",
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
