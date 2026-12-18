package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.ConnectionStatus
import com.example.ai.GeminiConfigSnapshot
import com.example.ai.GeminiModelOption
import com.example.data.ChatMessageEntity
import com.example.data.ChatSessionEntity
import com.example.ui.theme.AppleBlue
import com.example.ui.theme.AppleDarkSurface
import com.example.ui.theme.AppleMutedGray
import com.example.ui.theme.AppleWhite
import com.example.ui.theme.PillShape
import com.example.ui.theme.appleColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatModeContent(
  geminiConfig: GeminiConfigSnapshot,
  geminiConnectionStatus: ConnectionStatus,
  geminiKeyTestState: GeminiKeyTestUiState,
  geminiModelNotice: String? = null,
  isRefreshingModels: Boolean = false,
  sessions: List<ChatSessionEntity>,
  activeSessionId: Long?,
  messages: List<ChatMessageEntity>,
  chatTurnStatus: ChatTurnStatus,
  getSavedKeyForEditing: () -> String,
  onTestGeminiKey: (String, String) -> Unit,
  onSaveGeminiKey: (String, String) -> Boolean,
  onRemoveGeminiKey: () -> Unit,
  onRefreshModels: (String) -> Unit = {},
  onDismissModelNotice: () -> Unit = {},
  onResetGeminiTestState: () -> Unit,
  onSelectModel: (String) -> Unit,
  onNewChat: () -> Unit,
  onSelectSession: (Long) -> Unit,
  onRenameSession: (Long, String) -> Unit,
  onDeleteSession: (Long) -> Unit,
  onSendMessage: (String) -> Unit,
  onRetry: () -> Unit,
  onSwitchModelAndRetry: (String) -> Unit = {},
  onDismissError: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val extended = MaterialTheme.appleColors
  val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
  val scope = rememberCoroutineScope()
  val listState = rememberLazyListState()

  var setupExpanded by rememberSaveable(geminiConfig.hasKey) { mutableStateOf(!geminiConfig.hasKey) }
  var keyInput by remember { mutableStateOf("") }
  var keyVisible by remember { mutableStateOf(false) }
  var selectedModelDraft by rememberSaveable(geminiConfig.selectedModelId) {
    mutableStateOf(geminiConfig.selectedModelId)
  }
  var modelMenuExpanded by remember { mutableStateOf(false) }

  var renamingSession by remember { mutableStateOf<ChatSessionEntity?>(null) }
  var deletingSession by remember { mutableStateOf<ChatSessionEntity?>(null) }

  LaunchedEffect(geminiConfig.hasKey) {
    if (!geminiConfig.hasKey) {
      keyInput = ""
    }
  }

  BackHandler(enabled = drawerState.isOpen) {
    scope.launch { drawerState.close() }
  }

  ModalNavigationDrawer(
    modifier = modifier,
    drawerState = drawerState,
    drawerContent = {
      ModalDrawerSheet(
        modifier = Modifier.widthIn(max = 310.dp),
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        drawerContentColor = MaterialTheme.colorScheme.onSurface,
      ) {
        ChatHistoryDrawerContent(
          sessions = sessions,
          activeSessionId = activeSessionId,
          onNewChat = {
            onNewChat()
            scope.launch { drawerState.close() }
          },
          onSelectSession = { sessionId ->
            onSelectSession(sessionId)
            scope.launch { drawerState.close() }
          },
          onRequestRename = { session -> renamingSession = session },
          onRequestDelete = { session -> deletingSession = session },
        )
      }
    },
  ) {
    Column(
      modifier = Modifier.fillMaxSize().imePadding(),
    ) {
      // Chat Mode Toolbar: History, New Chat, Model, Gemini Setup Toggle + Connection Status
      Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            IconButton(
              onClick = { scope.launch { drawerState.open() } },
              modifier = Modifier.testTag("chat_history_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.History,
                contentDescription = stringResource(R.string.chat_mode_history_cd),
                tint = MaterialTheme.colorScheme.onSurface,
              )
            }

            IconButton(
              onClick = onNewChat,
              modifier = Modifier.testTag("chat_new_chat_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.AddComment,
                contentDescription = stringResource(R.string.chat_mode_new_chat_cd),
                tint = AppleBlue,
              )
            }

            // Pill Model Picker Badge
            Box(modifier = Modifier.weight(1f)) {
              val activeOption = geminiConfig.optionFor(geminiConfig.selectedModelId)
              val badgeLabel =
                when {
                  activeOption != null -> activeOption.displayName
                  geminiConfig.hasKey -> geminiConfig.selectedModelId
                  else -> "Select Key First"
                }
              Surface(
                modifier =
                  Modifier.defaultMinSize(minHeight = 48.dp)
                    .clip(PillShape)
                    .clickable { modelMenuExpanded = true }
                    .testTag("chat_model_selector_button"),
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(0.5.dp, extended.subtleDivider),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                  )
                  Icon(
                    imageVector = Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = extended.secondaryText,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }

              DropdownMenu(
                expanded = modelMenuExpanded,
                onDismissRequest = { modelMenuExpanded = false },
                modifier = Modifier.widthIn(min = 240.dp, max = 320.dp).background(MaterialTheme.colorScheme.surface),
              ) {
                val options = geminiConfig.selectableModelOptions
                if (options.isEmpty()) {
                  DropdownMenuItem(
                    text = {
                      Text(
                        text = stringResource(R.string.chat_models_unloaded_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = extended.secondaryText,
                      )
                    },
                    onClick = {
                      modelMenuExpanded = false
                      setupExpanded = true
                    },
                  )
                } else {
                  options.forEach { option ->
                    val isSelected = option.id == geminiConfig.selectedModelId
                    DropdownMenuItem(
                      text = {
                        GeminiModelDropdownItemContent(option = option, isSelected = isSelected)
                      },
                      onClick = {
                        selectedModelDraft = option.id
                        onSelectModel(option.id)
                        modelMenuExpanded = false
                      },
                    )
                  }
                }
                if (geminiConfig.hasKey || keyInput.isNotBlank()) {
                  HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)
                  DropdownMenuItem(
                    text = {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                      ) {
                        Icon(
                          imageVector = Icons.Filled.Refresh,
                          contentDescription = null,
                          tint = AppleBlue,
                          modifier = Modifier.size(16.dp),
                        )
                        Text(
                          text =
                            if (isRefreshingModels) stringResource(R.string.chat_refreshing_models)
                            else stringResource(R.string.chat_refresh_models),
                          style = MaterialTheme.typography.labelLarge,
                          color = AppleBlue,
                        )
                      }
                    },
                    enabled = !isRefreshingModels,
                    onClick = {
                      onRefreshModels(keyInput)
                      modelMenuExpanded = false
                    },
                  )
                }
              }
            }

            Surface(
              modifier =
                Modifier.defaultMinSize(minHeight = 48.dp)
                  .clip(PillShape)
                  .clickable { setupExpanded = !setupExpanded }
                  .testTag("toggle_gemini_setup_button"),
              shape = PillShape,
              color = MaterialTheme.colorScheme.surfaceVariant,
              border = BorderStroke(0.5.dp, extended.subtleDivider),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.Key,
                  contentDescription = null,
                  tint = if (geminiConfig.hasKey) AppleBlue else extended.mutedPlaceholder,
                  modifier = Modifier.size(16.dp),
                )
                ConnectionStatusBadge(status = geminiConnectionStatus)
                Icon(
                  imageVector = if (setupExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                  contentDescription = null,
                  tint = extended.secondaryText,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
          HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)
        }
      }

      // Main Content Stage
      BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
        val stageMaxHeight = maxHeight
        Column(modifier = Modifier.fillMaxSize()) {
          if (setupExpanded) {
            Box(
              modifier =
                Modifier.fillMaxWidth()
                  .heightIn(max = stageMaxHeight * 0.8f)
                  .verticalScroll(rememberScrollState()),
            ) {
              GeminiSetupCard(
                geminiConfig = geminiConfig,
                connectionStatus = geminiConnectionStatus,
                testState = geminiKeyTestState,
                isRefreshingModels = isRefreshingModels,
                keyInput = keyInput,
                keyVisible = keyVisible,
                selectedModelId = selectedModelDraft,
                onKeyInputChange = {
                  keyInput = it
                  if (geminiKeyTestState !is GeminiKeyTestUiState.Idle) {
                    onResetGeminiTestState()
                  }
                },
                onToggleKeyVisible = { keyVisible = !keyVisible },
                onSelectModel = {
                  selectedModelDraft = it
                  onSelectModel(it)
                  if (geminiKeyTestState is GeminiKeyTestUiState.Error) {
                    onResetGeminiTestState()
                  }
                },
                onRefreshModels = { onRefreshModels(keyInput) },
                onTestKey = { onTestGeminiKey(keyInput, selectedModelDraft) },
                onSaveKey = {
                  if (onSaveGeminiKey(keyInput, selectedModelDraft)) {
                    keyInput = ""
                    keyVisible = false
                    setupExpanded = false
                  }
                },
                onRemoveKey = {
                  keyInput = ""
                  onRemoveGeminiKey()
                },
              )
            }
          }

          if (!geminiModelNotice.isNullOrBlank()) {
            Surface(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
              shape = MaterialTheme.shapes.medium,
              color = extended.accentSoftContainer,
              border = BorderStroke(0.5.dp, AppleBlue.copy(alpha = 0.35f)),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = geminiModelNotice,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.weight(1f),
                )
                TextButton(
                  onClick = onDismissModelNotice,
                  modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                  Text(stringResource(R.string.chat_dismiss), color = AppleBlue)
                }
              }
            }
          }

          // Messages / Empty / Key-Required Area
          Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (!geminiConfig.hasKey) {
              Column(
                modifier = Modifier.fillMaxSize().padding(20.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Surface(
                  modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
                  shape = MaterialTheme.shapes.extraLarge,
                  color = MaterialTheme.colorScheme.surface,
                  shadowElevation = 4.dp,
                  border = BorderStroke(0.5.dp, extended.subtleDivider),
                ) {
                  Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Surface(
                      shape = CircleShape,
                      color = extended.accentSoftContainer,
                      modifier = Modifier.size(56.dp),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        Icon(
                          imageVector = Icons.Filled.Key,
                          contentDescription = null,
                          tint = AppleBlue,
                          modifier = Modifier.size(28.dp),
                        )
                      }
                    }
                    Text(
                      text = stringResource(R.string.chat_setup_required_title),
                      style = MaterialTheme.typography.titleLarge,
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                      text = stringResource(R.string.chat_setup_required_body),
                      style = MaterialTheme.typography.bodyMedium,
                      color = extended.secondaryText,
                    )
                    if (!setupExpanded) {
                      Button(
                        onClick = { setupExpanded = true },
                        shape = PillShape,
                        modifier =
                          Modifier.fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("open_gemini_setup_cta"),
                        colors = ButtonDefaults.buttonColors(containerColor = AppleBlue, contentColor = AppleWhite),
                      ) {
                        Text(stringResource(R.string.chat_setup_title), fontWeight = FontWeight.SemiBold)
                      }
                    }
                  }
                }
              }
            } else if (messages.isEmpty() && chatTurnStatus is ChatTurnStatus.Idle) {
              LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                item(key = "chat_empty_intro", contentType = "chat_empty_intro") {
                  Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 3.dp,
                    border = BorderStroke(0.5.dp, extended.subtleDivider),
                  ) {
                    Column(
                      modifier = Modifier.padding(20.dp),
                      verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                      ) {
                        Surface(
                          shape = CircleShape,
                          color = extended.accentSoftContainer,
                          modifier = Modifier.size(36.dp),
                        ) {
                          Box(contentAlignment = Alignment.Center) {
                            Icon(
                              imageVector = Icons.Filled.SmartToy,
                              contentDescription = null,
                              tint = AppleBlue,
                              modifier = Modifier.size(20.dp),
                            )
                          }
                        }
                        Text(
                          text = stringResource(R.string.chat_empty_title),
                          style = MaterialTheme.typography.titleMedium,
                          color = MaterialTheme.colorScheme.onSurface,
                        )
                      }
                      Text(
                        text = stringResource(R.string.chat_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = extended.secondaryText,
                      )
                    }
                  }
                }

                item(key = "chat_quick_prompts", contentType = "chat_quick_prompts") {
                  val prompts =
                    listOf(
                      stringResource(R.string.chat_prompt_1),
                      stringResource(R.string.chat_prompt_2),
                      stringResource(R.string.chat_prompt_3),
                      stringResource(R.string.chat_prompt_4),
                    )
                  FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    prompts.forEachIndexed { idx, prompt ->
                      OutlinedButton(
                        onClick = { onSendMessage(prompt) },
                        shape = PillShape,
                        modifier =
                          Modifier.defaultMinSize(minHeight = 48.dp)
                            .testTag("chat_quick_prompt_$idx"),
                        border = BorderStroke(0.5.dp, extended.subtleDivider),
                      ) {
                        Text(
                          text = prompt,
                          style = MaterialTheme.typography.bodyMedium,
                          color = MaterialTheme.colorScheme.onSurface,
                        )
                      }
                    }
                  }
                }
              }
            } else {
              ChatMessagesList(
                listState = listState,
                messages = messages,
                chatTurnStatus = chatTurnStatus,
              )
            }
          }
        }
      }

      // Chat Error Banner
      if (chatTurnStatus is ChatTurnStatus.Error) {
        Surface(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
          shape = MaterialTheme.shapes.medium,
          color = extended.negativeContainer,
          border = BorderStroke(0.5.dp, extended.negativeAccent.copy(alpha = 0.4f)),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = chatTurnStatus.message,
              style = MaterialTheme.typography.bodyMedium,
              color = extended.negativeText,
            )
            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              if (chatTurnStatus.isKeyIssue) {
                TextButton(
                  onClick = { setupExpanded = true },
                  modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                  Text(stringResource(R.string.chat_setup_title), color = AppleBlue)
                }
              }
              if (chatTurnStatus.suggestedModelId != null) {
                TextButton(
                  onClick = { onSwitchModelAndRetry(chatTurnStatus.suggestedModelId) },
                  modifier =
                    Modifier.defaultMinSize(minHeight = 48.dp)
                      .testTag("chat_switch_retry_button"),
                ) {
                  Text(stringResource(R.string.chat_switch_and_retry), color = AppleBlue)
                }
              }
              TextButton(
                onClick = onDismissError,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
              ) {
                Text(stringResource(R.string.chat_dismiss), color = extended.negativeText)
              }
              TextButton(
                onClick = onRetry,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("chat_retry_button"),
              ) {
                Icon(
                  imageVector = Icons.Filled.Refresh,
                  contentDescription = null,
                  tint = AppleBlue,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.chat_retry), color = AppleBlue)
              }
            }
          }
        }
      }

      // Message Composer
      val isBusy = chatTurnStatus is ChatTurnStatus.Loading || chatTurnStatus is ChatTurnStatus.Streaming
      ChatComposerBar(
        hasGeminiKey = geminiConfig.hasKey,
        isBusy = isBusy,
        onSendMessage = onSendMessage,
      )
    }
  }

  val activeRename = renamingSession
  if (activeRename != null) {
    var titleDraft by rememberSaveable(activeRename.id) { mutableStateOf(activeRename.title) }
    AlertDialog(
      onDismissRequest = { renamingSession = null },
      containerColor = MaterialTheme.colorScheme.surface,
      title = { Text(stringResource(R.string.chat_mode_rename_title), color = MaterialTheme.colorScheme.onSurface) },
      text = {
        OutlinedTextField(
          value = titleDraft,
          onValueChange = { titleDraft = it.take(60) },
          label = { Text(stringResource(R.string.chat_mode_rename_label)) },
          singleLine = true,
          shape = PillShape,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onRenameSession(activeRename.id, titleDraft)
            renamingSession = null
          },
          shape = PillShape,
          modifier = Modifier.defaultMinSize(minHeight = 48.dp),
          colors = ButtonDefaults.buttonColors(containerColor = AppleBlue, contentColor = AppleWhite),
        ) {
          Text(stringResource(R.string.chat_mode_rename_save))
        }
      },
      dismissButton = {
        TextButton(
          onClick = { renamingSession = null },
          modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
          Text(stringResource(R.string.cancel_button_label), color = extended.secondaryText)
        }
      },
    )
  }

  val activeDelete = deletingSession
  if (activeDelete != null) {
    AlertDialog(
      onDismissRequest = { deletingSession = null },
      containerColor = MaterialTheme.colorScheme.surface,
      title = { Text(stringResource(R.string.chat_mode_delete_title), color = MaterialTheme.colorScheme.onSurface) },
      text = {
        Text(
          text = stringResource(R.string.chat_mode_delete_body, activeDelete.title),
          color = extended.secondaryText,
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteSession(activeDelete.id)
            deletingSession = null
          },
          modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
          Text(stringResource(R.string.chat_mode_delete_confirm), color = extended.negativeText)
        }
      },
      dismissButton = {
        TextButton(
          onClick = { deletingSession = null },
          modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
          Text(stringResource(R.string.cancel_button_label), color = extended.secondaryText)
        }
      },
    )
  }
}

@Composable
private fun GeminiSetupCard(
  geminiConfig: GeminiConfigSnapshot,
  connectionStatus: ConnectionStatus,
  testState: GeminiKeyTestUiState,
  isRefreshingModels: Boolean,
  keyInput: String,
  keyVisible: Boolean,
  selectedModelId: String,
  onKeyInputChange: (String) -> Unit,
  onToggleKeyVisible: () -> Unit,
  onSelectModel: (String) -> Unit,
  onRefreshModels: () -> Unit,
  onTestKey: () -> Unit,
  onSaveKey: () -> Unit,
  onRemoveKey: () -> Unit,
) {
  var modelDropdownExpanded by remember { mutableStateOf(false) }
  val extended = MaterialTheme.appleColors

  Surface(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 4.dp,
    border = BorderStroke(0.5.dp, extended.subtleDivider),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = stringResource(R.string.chat_setup_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        ConnectionStatusBadge(status = connectionStatus)
      }

      Text(
        text = stringResource(R.string.chat_setup_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = extended.secondaryText,
      )

      if (geminiConfig.hasKey) {
        Text(
          text = "Saved key: ${geminiConfig.maskedKey}",
          style = MaterialTheme.typography.labelMedium,
          color = extended.positiveText,
        )
      }

      OutlinedTextField(
        value = keyInput,
        onValueChange = { onKeyInputChange(it.take(256)) },
        modifier = Modifier.fillMaxWidth().testTag("gemini_api_key_input"),
        shape = PillShape,
        label = { Text(stringResource(R.string.chat_setup_key_label)) },
        placeholder = {
          Text(
            text =
              if (geminiConfig.hasKey) "Saved (${geminiConfig.maskedKey}) — paste to replace"
              else stringResource(R.string.chat_setup_key_placeholder),
            color = extended.mutedPlaceholder,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        singleLine = true,
        visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
          IconButton(
            onClick = onToggleKeyVisible,
            modifier = Modifier.testTag("gemini_key_visibility_toggle"),
          ) {
            Icon(
              imageVector = if (keyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
              contentDescription =
                if (keyVisible) stringResource(R.string.key_hide_cd)
                else stringResource(R.string.key_show_cd),
              tint = extended.secondaryText,
            )
          }
        },
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AppleBlue,
            unfocusedBorderColor = extended.subtleDivider,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
          ),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(modifier = Modifier.weight(1f)) {
          val selectedOption = geminiConfig.optionFor(selectedModelId)
          OutlinedButton(
            onClick = { modelDropdownExpanded = true },
            shape = PillShape,
            modifier =
              Modifier.fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("gemini_setup_model_dropdown"),
            border = BorderStroke(0.5.dp, extended.subtleDivider),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = selectedOption?.displayName ?: selectedModelId,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (selectedOption != null && selectedOption.capabilitySummary.isNotBlank()) {
                  Text(
                    text = selectedOption.capabilitySummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = extended.secondaryText,
              )
            }
          }

          DropdownMenu(
            expanded = modelDropdownExpanded,
            onDismissRequest = { modelDropdownExpanded = false },
            modifier = Modifier.widthIn(min = 240.dp, max = 340.dp).background(MaterialTheme.colorScheme.surface),
          ) {
            val options = geminiConfig.selectableModelOptions
            if (options.isEmpty()) {
              DropdownMenuItem(
                text = {
                  Text(
                    text = stringResource(R.string.chat_models_unloaded_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = extended.secondaryText,
                  )
                },
                onClick = { modelDropdownExpanded = false },
              )
            } else {
              options.forEach { option ->
                DropdownMenuItem(
                  text = {
                    GeminiModelDropdownItemContent(
                      option = option,
                      isSelected = option.id == selectedModelId,
                    )
                  },
                  onClick = {
                    onSelectModel(option.id)
                    modelDropdownExpanded = false
                  },
                )
              }
            }
          }
        }

        OutlinedButton(
          onClick = onRefreshModels,
          enabled = !isRefreshingModels && (keyInput.isNotBlank() || geminiConfig.hasKey),
          shape = PillShape,
          modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("gemini_refresh_models_button"),
          border = BorderStroke(0.5.dp, extended.subtleDivider),
          contentPadding = PaddingValues(horizontal = 12.dp),
        ) {
          if (isRefreshingModels) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AppleBlue)
          } else {
            Icon(
              imageVector = Icons.Filled.Refresh,
              contentDescription = stringResource(R.string.chat_refresh_models),
              tint = AppleBlue,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      when (testState) {
        is GeminiKeyTestUiState.Testing -> {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AppleBlue)
            Text(
              text = stringResource(R.string.chat_setup_testing),
              style = MaterialTheme.typography.bodyMedium,
              color = extended.secondaryText,
            )
          }
        }
        is GeminiKeyTestUiState.Success -> {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = extended.positiveContainer,
          ) {
            Text(
              text = "Connected using ${testState.verifiedModel}.",
              style = MaterialTheme.typography.bodyMedium,
              color = extended.positiveText,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
        is GeminiKeyTestUiState.Error -> {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = extended.negativeContainer,
          ) {
            Text(
              text = testState.message,
              style = MaterialTheme.typography.bodyMedium,
              color = extended.negativeText,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
        GeminiKeyTestUiState.Idle -> Unit
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onTestKey,
          enabled = testState !is GeminiKeyTestUiState.Testing,
          shape = PillShape,
          modifier =
            Modifier.weight(1f)
              .defaultMinSize(minHeight = 48.dp)
              .testTag("gemini_test_key_button"),
          border = BorderStroke(0.5.dp, extended.subtleDivider),
        ) {
          Text(
            text = stringResource(R.string.chat_setup_test_key),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Button(
          onClick = onSaveKey,
          enabled = testState !is GeminiKeyTestUiState.Testing,
          shape = PillShape,
          modifier =
            Modifier.weight(1f)
              .defaultMinSize(minHeight = 48.dp)
              .testTag("gemini_save_key_button"),
          colors = ButtonDefaults.buttonColors(containerColor = AppleBlue, contentColor = AppleWhite),
        ) {
          Text(
            text = stringResource(R.string.chat_setup_save_key),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (geminiConfig.hasKey) {
        TextButton(
          onClick = onRemoveKey,
          modifier =
            Modifier.align(Alignment.End)
              .defaultMinSize(minHeight = 48.dp)
              .testTag("gemini_remove_key_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.DeleteOutline,
            contentDescription = null,
            tint = extended.negativeText,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.chat_setup_remove_key), color = extended.negativeText)
        }
      }
    }
  }
}

@Composable
private fun GeminiModelDropdownItemContent(
  option: GeminiModelOption,
  isSelected: Boolean,
) {
  val extended = MaterialTheme.appleColors
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(
      text = option.displayName,
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
      color = if (isSelected) AppleBlue else MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    if (option.description.isNotBlank()) {
      Text(
        text = option.description,
        style = MaterialTheme.typography.bodySmall,
        color = extended.secondaryText,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (option.capabilitySummary.isNotBlank()) {
      Text(
        text = option.capabilitySummary,
        style = MaterialTheme.typography.labelSmall,
        color = extended.accentText,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun ChatHistoryDrawerContent(
  sessions: List<ChatSessionEntity>,
  activeSessionId: Long?,
  onNewChat: () -> Unit,
  onSelectSession: (Long) -> Unit,
  onRequestRename: (ChatSessionEntity) -> Unit,
  onRequestDelete: (ChatSessionEntity) -> Unit,
) {
  val extended = MaterialTheme.appleColors
  Column(
    modifier = Modifier.fillMaxSize().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = stringResource(R.string.chat_mode_sessions_title),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      OutlinedButton(
        onClick = onNewChat,
        shape = PillShape,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("drawer_new_chat_button"),
        border = BorderStroke(0.5.dp, extended.subtleDivider),
      ) {
        Icon(
          imageVector = Icons.Filled.AddComment,
          contentDescription = null,
          tint = AppleBlue,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text("New", color = AppleBlue, fontWeight = FontWeight.SemiBold)
      }
    }

    HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)

    if (sessions.isEmpty()) {
      Text(
        text = stringResource(R.string.chat_mode_no_sessions),
        style = MaterialTheme.typography.bodyMedium,
        color = extended.secondaryText,
      )
    } else {
      LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(
          items = sessions,
          key = { it.id },
          contentType = { "chat_session" },
        ) { session ->
          val isSelected = session.id == activeSessionId
          var menuOpen by remember { mutableStateOf(false) }

          Surface(
            modifier =
              Modifier.fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(MaterialTheme.shapes.small)
                .clickable { onSelectSession(session.id) },
            shape = MaterialTheme.shapes.small,
            color = if (isSelected) extended.accentSoftContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            border = BorderStroke(0.5.dp, if (isSelected) AppleBlue.copy(alpha = 0.5f) else extended.subtleDivider),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = session.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isSelected) extended.accentText else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              Box {
                IconButton(onClick = { menuOpen = true }) {
                  Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.chat_mode_session_options_cd),
                    tint = extended.secondaryText,
                  )
                }
                DropdownMenu(
                  expanded = menuOpen,
                  onDismissRequest = { menuOpen = false },
                  modifier = Modifier.background(MaterialTheme.colorScheme.surface),
                ) {
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.chat_mode_rename_option), color = MaterialTheme.colorScheme.onSurface) },
                    leadingIcon = {
                      Icon(Icons.Filled.Edit, contentDescription = null, tint = AppleBlue)
                    },
                    onClick = {
                      menuOpen = false
                      onRequestRename(session)
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.chat_mode_delete_option), color = extended.negativeText) },
                    leadingIcon = {
                      Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = extended.negativeText)
                    },
                    onClick = {
                      menuOpen = false
                      onRequestDelete(session)
                    },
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
private fun ChatMessagesList(
  listState: androidx.compose.foundation.lazy.LazyListState,
  messages: List<ChatMessageEntity>,
  chatTurnStatus: ChatTurnStatus,
) {
  val extended = MaterialTheme.appleColors
  val streamingText = (chatTurnStatus as? ChatTurnStatus.Streaming)?.partialText.orEmpty()
  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty()) {
      runCatching { listState.animateScrollToItem(messages.size - 1) }
    }
  }
  LaunchedEffect(chatTurnStatus is ChatTurnStatus.Streaming, streamingText.length) {
    if (chatTurnStatus is ChatTurnStatus.Streaming) {
      runCatching { listState.scrollToItem(messages.size) }
    }
  }

  LazyColumn(
    state = listState,
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    items(
      items = messages,
      key = { it.id },
      contentType = { it.role },
    ) { msg ->
      ChatMessageBubble(
        isUser = msg.role == "user",
        text = msg.text,
      )
    }

    when (chatTurnStatus) {
      is ChatTurnStatus.Loading -> {
        item(key = "chat_loading", contentType = "chat_loading") {
          Row(
            modifier = Modifier.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = AppleBlue,
            )
            Text(
              text = stringResource(R.string.chat_thinking),
              style = MaterialTheme.typography.bodyMedium,
              color = extended.secondaryText,
            )
          }
        }
      }

      is ChatTurnStatus.Streaming -> {
        item(key = "chat_streaming", contentType = "chat_streaming") {
          ChatMessageBubble(
            isUser = false,
            text = chatTurnStatus.partialText,
          )
        }
      }

      else -> Unit
    }
  }
}

@Composable
private fun ChatComposerBar(
  hasGeminiKey: Boolean,
  isBusy: Boolean,
  onSendMessage: (String) -> Unit,
) {
  val extended = MaterialTheme.appleColors
  var draftMessage by rememberSaveable { mutableStateOf("") }
  val canSend = hasGeminiKey && draftMessage.isNotBlank() && !isBusy

  Surface(
    modifier = Modifier.fillMaxWidth(),
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 6.dp,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = draftMessage,
          onValueChange = { draftMessage = it.take(4000) },
          enabled = hasGeminiKey,
          shape = RoundedCornerShape(26.dp),
          modifier =
            Modifier.weight(1f)
              .onPreviewKeyEvent { event ->
                if (
                  event.type == KeyEventType.KeyDown &&
                    (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                    !event.isShiftPressed
                ) {
                  if (canSend) {
                    val toSend = draftMessage
                    draftMessage = ""
                    onSendMessage(toSend)
                  }
                  true
                } else {
                  false
                }
              }
              .testTag("chat_message_input"),
          placeholder = {
            Text(
              text =
                if (hasGeminiKey) stringResource(R.string.chat_input_placeholder)
                else stringResource(R.string.chat_input_locked_placeholder),
              color = extended.mutedPlaceholder,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
          maxLines = 4,
          keyboardOptions =
            KeyboardOptions(
              capitalization = KeyboardCapitalization.Sentences,
              imeAction = ImeAction.Send,
            ),
          keyboardActions =
            KeyboardActions(
              onSend = {
                if (canSend) {
                  val toSend = draftMessage
                  draftMessage = ""
                  onSendMessage(toSend)
                }
              }
            ),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = AppleBlue,
              unfocusedBorderColor = extended.subtleDivider,
              disabledBorderColor = extended.subtleDivider,
              focusedTextColor = MaterialTheme.colorScheme.onSurface,
              unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
              disabledTextColor = extended.mutedPlaceholder,
              focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
              unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
              disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            ),
        )

        Surface(
          modifier =
            Modifier.size(48.dp)
              .clip(CircleShape)
              .clickable(enabled = canSend) {
                val toSend = draftMessage
                draftMessage = ""
                onSendMessage(toSend)
              }
              .testTag("chat_send_button"),
          shape = CircleShape,
          color = if (canSend) AppleBlue else MaterialTheme.colorScheme.surfaceVariant,
          shadowElevation = if (canSend) 3.dp else 0.dp,
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.Send,
              contentDescription = stringResource(R.string.chat_send_cd),
              tint = if (canSend) AppleWhite else extended.mutedPlaceholder,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ChatMessageBubble(
  isUser: Boolean,
  text: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
  ) {
    Surface(
      modifier = Modifier.widthIn(max = 520.dp),
      shape =
        RoundedCornerShape(
          topStart = 20.dp,
          topEnd = 20.dp,
          bottomStart = if (isUser) 20.dp else 6.dp,
          bottomEnd = if (isUser) 6.dp else 20.dp,
        ),
      color = if (isUser) AppleBlue else AppleWhite,
      shadowElevation = 2.dp,
      border =
        if (isUser) null
        else BorderStroke(0.5.dp, AppleMutedGray.copy(alpha = 0.28f)),
    ) {
      Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = if (isUser) AppleWhite else AppleDarkSurface,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
      )
    }
  }
}
