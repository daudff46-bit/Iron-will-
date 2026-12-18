package com.example.ai

import android.util.Base64
import android.util.Log
import androidx.compose.runtime.Immutable
import com.example.data.ChatMessageEntity
import com.example.ui.DisciplineDashboardData
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private const val GEMINI_LOG_TAG = "GeminiChatClient"
const val DEFAULT_GEMINI_MODEL_ID = "gemini-2.5-flash"

@Immutable
data class GeminiModelOption(
  val id: String,
  val displayName: String = id,
  val description: String = "",
  val capabilitySummary: String = "",
  val inputTokenLimit: Int = 0,
  val outputTokenLimit: Int = 0,
) {
  val label: String
    get() = displayName.ifBlank { id }
}

@Immutable
data class NormalizedTurn(
  val role: String,
  val text: String,
)

@Immutable
data class PreparedChatRequest(
  val historyTurns: List<NormalizedTurn>,
  val effectivePrompt: String,
)

sealed interface GeminiKeyTestResult {
  data class Success(
    val verifiedModel: String,
    val availableModels: List<String>,
    val availableModelOptions: List<GeminiModelOption> = emptyList(),
    val unavailableModelNotice: String? = null,
  ) : GeminiKeyTestResult

  data class Error(
    val message: String,
    val isPermissionIssue: Boolean = false,
  ) : GeminiKeyTestResult
}

sealed interface GeminiModelDiscoveryResult {
  data class Success(
    val selectedModel: String,
    val modelOptions: List<GeminiModelOption>,
    val unavailableModelNotice: String? = null,
  ) : GeminiModelDiscoveryResult

  data class Error(
    val message: String,
    val isPermissionIssue: Boolean = false,
  ) : GeminiModelDiscoveryResult
}

class MissingGeminiKeyException :
  IllegalStateException("Add and save your Gemini API key before starting a conversation.")

class InvalidGeminiApiKeyException(message: String) : IllegalArgumentException(message)

class GeminiPermissionException(message: String) : SecurityException(message)

class GeminiModelUnavailableException(
  message: String,
  val unavailableModelId: String = "",
  val suggestedModelId: String? = null,
  val availableOptions: List<GeminiModelOption> = emptyList(),
) : IOException(message)

class GeminiRateLimitException(message: String) : IllegalStateException(message)

class GeminiBlockedException(message: String) : IllegalStateException(message)

class GeminiTimeoutException(message: String) : SocketTimeoutException(message)

class GeminiServerException(
  val statusCode: Int,
  message: String,
) : IOException(message)

class GeminiChatClient(
  private val httpClient: OkHttpClient = defaultHttpClient(),
  private val baseUrl: String = GEMINI_BASE_URL,
) {

  suspend fun fetchAccessibleModels(
    apiKey: String,
    preferredModelId: String = DEFAULT_GEMINI_MODEL_ID,
  ): GeminiModelDiscoveryResult =
    withContext(Dispatchers.IO) {
      val cleanKey = apiKey.trim()
      val formatError = UserAiConfigStore.validateGeminiApiKey(cleanKey)
      if (formatError != null) {
        return@withContext GeminiModelDiscoveryResult.Error(formatError)
      }

      try {
        withTimeout(25_000L) {
          val discoveredOptions = fetchAvailableChatModelOptions(cleanKey)
          if (discoveredOptions.isEmpty()) {
            return@withTimeout GeminiModelDiscoveryResult.Error(
              "No supported Gemini chat models were returned for this API key."
            )
          }
          val cleanPreferred = preferredModelId.trim()
          val discoveredIds = discoveredOptions.map { it.id }
          val hasPreferred = cleanPreferred.isNotEmpty() && cleanPreferred in discoveredIds
          val selected = if (hasPreferred) cleanPreferred else discoveredIds.first()
          val notice =
            if (cleanPreferred.isNotEmpty() && !hasPreferred) {
              "Selected model '$cleanPreferred' is not available for this API key. Switched to '$selected'."
            } else {
              null
            }
          GeminiModelDiscoveryResult.Success(
            selectedModel = selected,
            modelOptions = discoveredOptions,
            unavailableModelNotice = notice,
          )
        }
      } catch (e: TimeoutCancellationException) {
        GeminiModelDiscoveryResult.Error(
          "Refreshing Gemini models timed out. Check your connection and try again."
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        GeminiModelDiscoveryResult.Error(
          message = formatUserError(e),
          isPermissionIssue = isGeminiPermissionIssue(e),
        )
      }
    }

  suspend fun testApiKey(
    apiKey: String,
    preferredModelId: String = DEFAULT_GEMINI_MODEL_ID,
  ): GeminiKeyTestResult =
    withContext(Dispatchers.IO) {
      val cleanKey = apiKey.trim()
      val formatError = UserAiConfigStore.validateGeminiApiKey(cleanKey)
      if (formatError != null) {
        return@withContext GeminiKeyTestResult.Error(formatError)
      }

      try {
        withTimeout(30_000L) {
          val discoveredOptions = fetchAvailableChatModelOptions(cleanKey)
          val discoveredIds = discoveredOptions.map { it.id }
          if (discoveredIds.isEmpty()) {
            throw GeminiModelUnavailableException(
              "No supported Gemini conversational chat models were found for this API key."
            )
          }

          val cleanPreferred = preferredModelId.trim()
          val preferredMissingFromList =
            cleanPreferred.isNotEmpty() && cleanPreferred !in discoveredIds
          val candidateQueue =
            buildModelCandidateQueue(
              selectedModelId = if (preferredMissingFromList) "" else cleanPreferred,
              discoveredModels = discoveredIds,
            )

          val unavailableIds = mutableSetOf<String>()
          var lastRetryableFailure: Exception? = null
          for (modelName in candidateQueue) {
            try {
              pingModel(cleanKey, modelName)
              val verifiedOptions =
                discoveredOptions.filter { it.id !in unavailableIds }.ifEmpty {
                  listOf(discoveredOptions.first { it.id == modelName })
                }
              val notice =
                if (cleanPreferred.isNotEmpty() &&
                  (preferredMissingFromList || cleanPreferred in unavailableIds) &&
                  cleanPreferred != modelName
                ) {
                  "Selected model '$cleanPreferred' is unavailable for this API key. Switched to accessible model '$modelName'."
                } else {
                  null
                }
              return@withTimeout GeminiKeyTestResult.Success(
                verifiedModel = modelName,
                availableModels = verifiedOptions.map { it.id },
                availableModelOptions = verifiedOptions,
                unavailableModelNotice = notice,
              )
            } catch (e: InvalidGeminiApiKeyException) {
              throw e
            } catch (e: GeminiPermissionException) {
              throw e
            } catch (e: GeminiModelUnavailableException) {
              unavailableIds.add(modelName)
              lastRetryableFailure = e
            } catch (e: GeminiRateLimitException) {
              lastRetryableFailure = e
            } catch (e: GeminiServerException) {
              if (e.statusCode >= 500) {
                lastRetryableFailure = e
              } else {
                unavailableIds.add(modelName)
                lastRetryableFailure = e
              }
            } catch (e: SocketTimeoutException) {
              lastRetryableFailure = e
            }
          }

          throw (
            lastRetryableFailure
              ?: GeminiModelUnavailableException(
                "No compatible Gemini chat model responded for this API key."
              )
          )
        }
      } catch (e: TimeoutCancellationException) {
        GeminiKeyTestResult.Error(
          "Gemini API verification timed out. Check your internet connection and tap Test Key again."
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        GeminiKeyTestResult.Error(
          message = formatUserError(e),
          isPermissionIssue = isGeminiPermissionIssue(e),
        )
      }
    }

  suspend fun streamReply(
    apiKey: String,
    selectedModelId: String,
    discoveredModels: List<String>,
    userMessage: String,
    priorMessages: List<ChatMessageEntity>,
    priorTurnsOverride: List<NormalizedTurn>? = null,
    dashboardData: DisciplineDashboardData?,
    isVoiceConversation: Boolean = false,
    onStreamUpdate: (String) -> Unit,
  ): String =
    withContext(Dispatchers.IO) {
      val cleanKey = apiKey.trim()
      if (cleanKey.isEmpty()) throw MissingGeminiKeyException()

      val requestStartNs = System.nanoTime()
      val modeLabel = if (isVoiceConversation) "voice" else "chat"
      val systemPrompt =
        if (isVoiceConversation) VOICE_SYSTEM_INSTRUCTION else CHAT_SYSTEM_INSTRUCTION
      val prepared =
        if (priorTurnsOverride != null) {
          prepareChatRequestFromTurns(
            userMessage = userMessage,
            priorTurns = priorTurnsOverride,
            dashboardData = dashboardData,
          )
        } else {
          prepareChatRequest(
            userMessage = userMessage,
            priorMessages = priorMessages,
            dashboardData = dashboardData,
          )
        }

      val payload =
        buildGenerateContentPayload(
          systemInstructionText = systemPrompt,
          prepared = prepared,
          maxOutputTokens = if (isVoiceConversation) 120 else 1400,
        )

      val initialCandidates =
        buildExecutionCandidateQueue(
          selectedModelId = selectedModelId,
          discoveredModels = discoveredModels,
          isVoiceConversation = isVoiceConversation,
        )
      val candidateList = initialCandidates.toMutableList()
      val attemptedModels = mutableSetOf<String>()

      suspend fun tryNonStreamingFallback(modelName: String): String? {
        return withTimeout(22_000L) {
          executeNonStreamingCall(
            apiKey = cleanKey,
            modelName = modelName,
            payload = payload,
          )
        }.takeIf { it.isNotBlank() }
      }

      fun finalizeReply(rawReply: String, modelName: String): String {
        val cleaned =
          if (isVoiceConversation) {
            trimToMaxSentences(rawReply, maxSentences = 2)
          } else {
            rawReply
          }
        val totalMs = (System.nanoTime() - requestStartNs) / 1_000_000L
        safeLogD(
          "Timing[Gemini] mode=$modeLabel model=$modelName total=${totalMs}ms chars=${cleaned.length}"
        )
        return cleaned
      }

      var lastError: Exception? = null
      var idx = 0
      while (idx < candidateList.size) {
        val modelName = candidateList[idx++]
        if (!attemptedModels.add(modelName)) continue

        for (attempt in 0..1) {
          try {
            val streamed =
              withTimeout(30_000L) {
                executeStreamingCall(
                  apiKey = cleanKey,
                  modelName = modelName,
                  payload = payload,
                  requestStartNs = requestStartNs,
                  modeLabel = modeLabel,
                  onStreamUpdate = onStreamUpdate,
                )
              }
            if (streamed.isNotBlank()) return@withContext finalizeReply(streamed, modelName)

            val fallbackText = tryNonStreamingFallback(modelName)
            if (fallbackText != null) {
              val finalText = finalizeReply(fallbackText, modelName)
              onStreamUpdate(finalText)
              return@withContext finalText
            }
          } catch (e: TimeoutCancellationException) {
            lastError =
              GeminiTimeoutException(
                "Gemini request timed out on $modelName. Check your connection and tap Retry."
              )
            val recovered =
              try {
                tryNonStreamingFallback(modelName)
              } catch (fallbackEx: TimeoutCancellationException) {
                lastError =
                  GeminiTimeoutException(
                    "Gemini request timed out on $modelName. Check your connection and tap Retry."
                  )
                null
              } catch (fallbackEx: CancellationException) {
                throw fallbackEx
              } catch (fallbackEx: InvalidGeminiApiKeyException) {
                throw fallbackEx
              } catch (fallbackEx: GeminiPermissionException) {
                throw fallbackEx
              } catch (fallbackEx: GeminiBlockedException) {
                throw fallbackEx
              } catch (fallbackEx: GeminiModelUnavailableException) {
                val enriched = buildUnavailableModelError(cleanKey, modelName, discoveredModels)
                if (!isVoiceConversation && modelName == selectedModelId.trim()) {
                  throw enriched
                }
                lastError = enriched
                break
              } catch (fallbackEx: Exception) {
                lastError = fallbackEx
                null
              }
            if (recovered != null) {
              val finalText = finalizeReply(recovered, modelName)
              onStreamUpdate(finalText)
              return@withContext finalText
            }
            if (attempt == 0) delay(250L)
          } catch (e: SocketTimeoutException) {
            lastError = e
            val recovered =
              try {
                tryNonStreamingFallback(modelName)
              } catch (fallbackEx: TimeoutCancellationException) {
                lastError =
                  GeminiTimeoutException(
                    "Gemini request timed out on $modelName. Check your connection and tap Retry."
                  )
                null
              } catch (fallbackEx: CancellationException) {
                throw fallbackEx
              } catch (fallbackEx: InvalidGeminiApiKeyException) {
                throw fallbackEx
              } catch (fallbackEx: GeminiPermissionException) {
                throw fallbackEx
              } catch (fallbackEx: GeminiBlockedException) {
                throw fallbackEx
              } catch (fallbackEx: GeminiModelUnavailableException) {
                val enriched = buildUnavailableModelError(cleanKey, modelName, discoveredModels)
                if (!isVoiceConversation && modelName == selectedModelId.trim()) {
                  throw enriched
                }
                lastError = enriched
                break
              } catch (fallbackEx: Exception) {
                lastError = fallbackEx
                null
              }
            if (recovered != null) {
              val finalText = finalizeReply(recovered, modelName)
              onStreamUpdate(finalText)
              return@withContext finalText
            }
            if (attempt == 0) delay(250L)
          } catch (e: CancellationException) {
            throw e
          } catch (e: InvalidGeminiApiKeyException) {
            throw e
          } catch (e: GeminiPermissionException) {
            throw e
          } catch (e: GeminiBlockedException) {
            throw e
          } catch (e: GeminiModelUnavailableException) {
            val enriched = buildUnavailableModelError(cleanKey, modelName, discoveredModels)
            if (!isVoiceConversation && modelName == selectedModelId.trim()) {
              throw enriched
            }
            lastError = enriched
            enriched.availableOptions.map { it.id }.let { freshIds ->
              val prioritized =
                if (isVoiceConversation) prioritizeFlashModels(freshIds) else freshIds
              prioritized.forEach { m ->
                if (m !in attemptedModels && m !in candidateList) {
                  candidateList.add(idx, m)
                }
              }
            }
            break
          } catch (e: GeminiRateLimitException) {
            lastError = e
            if (attempt == 0) delay(450L)
          } catch (e: GeminiServerException) {
            lastError = e
            if (e.statusCode >= 500) {
              if (attempt == 0) delay(350L)
            } else {
              throw e
            }
          } catch (e: UnknownHostException) {
            throw e
          } catch (e: SSLException) {
            throw e
          } catch (e: IOException) {
            lastError = e
            if (attempt == 0) delay(250L)
          }
        }
      }

      throw (lastError ?: GeminiTimeoutException("Gemini did not return a response. Tap Retry."))
    }

  suspend fun transcribeSpeechAudio(
    apiKey: String,
    selectedModelId: String,
    discoveredModels: List<String>,
    audioFile: File,
    mimeType: String = "audio/mp4",
  ): String =
    withContext(Dispatchers.IO) {
      val cleanKey = apiKey.trim()
      if (cleanKey.isEmpty()) throw MissingGeminiKeyException()
      val audioBytes = audioFile.readBytes()
      if (audioBytes.size < 512) return@withContext ""
      val audioBase64 = Base64.encodeToString(audioBytes, Base64.NO_WRAP)

      val payload =
        buildJsonObject {
            put(
              "contents",
              buildJsonArray {
                add(
                  buildJsonObject {
                    put("role", JsonPrimitive("user"))
                    put(
                      "parts",
                      buildJsonArray {
                        add(
                          buildJsonObject {
                            put(
                              "inline_data",
                              buildJsonObject {
                                put("mime_type", JsonPrimitive(mimeType))
                                put("data", JsonPrimitive(audioBase64))
                              },
                            )
                          }
                        )
                        add(
                          buildJsonObject {
                            put(
                              "text",
                              JsonPrimitive(
                                "Transcribe ONLY the exact spoken words from this audio clip into plain text in the original spoken language. Do not answer, explain, or add quotes. If there is no intelligible speech, output literally: [NO_SPEECH]"
                              ),
                            )
                          }
                        )
                      },
                    )
                  }
                )
              },
            )
            put(
              "generationConfig",
              buildJsonObject {
                put("temperature", JsonPrimitive(0.0))
                put("maxOutputTokens", JsonPrimitive(160))
              },
            )
          }
          .toString()

      val candidates =
        buildExecutionCandidateQueue(
          selectedModelId = selectedModelId,
          discoveredModels = discoveredModels,
          isVoiceConversation = true,
        )
      var lastErr: Exception? = null
      for (modelName in candidates) {
        try {
          val raw =
            withTimeout(18_000L) {
              executeNonStreamingCall(
                apiKey = cleanKey,
                modelName = modelName,
                payload = payload,
              )
            }
          val trimmed = raw.trim()
          if (trimmed.equals("[NO_SPEECH]", ignoreCase = true) ||
            trimmed.contains("[NO_SPEECH]", ignoreCase = true)
          ) {
            return@withContext ""
          }
          return@withContext trimmed
        } catch (e: CancellationException) {
          throw e
        } catch (e: InvalidGeminiApiKeyException) {
          throw e
        } catch (e: GeminiPermissionException) {
          throw e
        } catch (e: GeminiBlockedException) {
          return@withContext ""
        } catch (e: GeminiModelUnavailableException) {
          lastErr = e
        } catch (e: Exception) {
          lastErr = e
        }
      }
      if (lastErr != null) throw lastErr
      ""
    }

  private fun buildUnavailableModelError(
    apiKey: String,
    unavailableModelId: String,
    cachedModels: List<String>,
  ): GeminiModelUnavailableException {
    val freshOptions =
      runCatching { fetchAvailableChatModelOptions(apiKey) }.getOrDefault(emptyList())
    val freshIds = freshOptions.map { it.id }.ifEmpty { cachedModels }
    val suggested =
      freshIds.firstOrNull { it != unavailableModelId && isFlashModel(it) }
        ?: freshIds.firstOrNull { it != unavailableModelId }
    val message =
      if (suggested != null) {
        "Selected model '$unavailableModelId' is unavailable for this API key. Suggested accessible model: '$suggested'."
      } else {
        "Selected model '$unavailableModelId' is unavailable for this API key. Tap Refresh Models to load accessible models."
      }
    return GeminiModelUnavailableException(
      message = message,
      unavailableModelId = unavailableModelId,
      suggestedModelId = suggested,
      availableOptions = freshOptions,
    )
  }

  private fun fetchAvailableChatModelOptions(apiKey: String): List<GeminiModelOption> {
    val accumulated = mutableListOf<GeminiModelOption>()
    var pageToken: String? = null
    var pagesFetched = 0

    while (pagesFetched < 5) {
      pagesFetched++
      val urlBuilder =
        StringBuilder("$baseUrl/models?pageSize=100").apply {
          val token = pageToken?.takeIf { it.isNotBlank() }
          if (token != null) {
            append("&pageToken=").append(java.net.URLEncoder.encode(token, "UTF-8"))
          }
        }
      val request =
        Request.Builder()
          .url(urlBuilder.toString())
          .header("x-goog-api-key", apiKey)
          .header("Accept", "application/json")
          .get()
          .build()

      httpClient.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          throw mapHttpFailure(response.code, body)
        }
        accumulated.addAll(parseAvailableChatModelOptions(body))
        val root = runCatching { jsonParser.parseToJsonElement(body).jsonObject }.getOrNull()
        pageToken = root?.get("nextPageToken")?.jsonPrimitive?.contentOrNull?.trim()
      }
      if (pageToken.isNullOrBlank()) break
    }

    return finalizeSortedModelOptions(accumulated)
  }

  private fun pingModel(apiKey: String, modelName: String) {
    val payload =
      buildJsonObject {
          put(
            "contents",
            buildJsonArray {
              add(
                buildJsonObject {
                  put("role", JsonPrimitive("user"))
                  put(
                    "parts",
                    buildJsonArray { add(buildJsonObject { put("text", JsonPrimitive("Reply OK.")) }) },
                  )
                }
              )
            },
          )
          put(
            "generationConfig",
            buildJsonObject {
              put("maxOutputTokens", JsonPrimitive(64))
              put("temperature", JsonPrimitive(0.0))
            },
          )
        }
        .toString()

    val request =
      Request.Builder()
        .url("$baseUrl/models/$modelName:generateContent")
        .header("x-goog-api-key", apiKey)
        .header("Accept", "application/json")
        .post(payload.toRequestBody(JSON_MEDIA_TYPE))
        .build()

    httpClient.newCall(request).execute().use { response ->
      val body = response.body?.string().orEmpty()
      if (!response.isSuccessful) {
        throw mapHttpFailure(response.code, body)
      }
    }
  }

  private fun executeNonStreamingCall(
    apiKey: String,
    modelName: String,
    payload: String,
  ): String {
    val request =
      Request.Builder()
        .url("$baseUrl/models/$modelName:generateContent")
        .header("x-goog-api-key", apiKey)
        .header("Accept", "application/json")
        .post(payload.toRequestBody(JSON_MEDIA_TYPE))
        .build()

    httpClient.newCall(request).execute().use { response ->
      val body = response.body?.string().orEmpty()
      if (!response.isSuccessful) {
        throw mapHttpFailure(response.code, body)
      }
      extractStreamError(body)?.let { throw it }
      val blockReason = extractPromptBlockReason(body)
      val text = extractDeltaTextFromSseJson(body).trim()
      if (text.isEmpty() && blockReason != null) {
        throw GeminiBlockedException(
          "Response was blocked by safety filters ($blockReason). Try rephrasing your message."
        )
      }
      return text
    }
  }

  private fun executeStreamingCall(
    apiKey: String,
    modelName: String,
    payload: String,
    requestStartNs: Long,
    modeLabel: String,
    onStreamUpdate: (String) -> Unit,
  ): String {
    val request =
      Request.Builder()
        .url("$baseUrl/models/$modelName:streamGenerateContent?alt=sse")
        .header("x-goog-api-key", apiKey)
        .header("Accept", "text/event-stream")
        .post(payload.toRequestBody(JSON_MEDIA_TYPE))
        .build()

    httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        val errorBody = response.body?.string().orEmpty()
        throw mapHttpFailure(response.code, errorBody)
      }

      val source = response.body?.source() ?: return ""
      val accumulated = StringBuilder()
      val eventData = StringBuilder()
      var blockReason: String? = null
      var loggedFirstToken = false

      while (!source.exhausted()) {
        val line = source.readUtf8Line() ?: break
        if (line.isEmpty()) {
          if (eventData.isNotEmpty()) {
            val chunkJson = eventData.toString()
            eventData.setLength(0)
            extractStreamError(chunkJson)?.let { throw it }
            extractPromptBlockReason(chunkJson)?.let { blockReason = it }
            val delta = extractDeltaTextFromSseJson(chunkJson)
            if (delta.isNotEmpty()) {
              if (!loggedFirstToken) {
                loggedFirstToken = true
                val ttftMs = (System.nanoTime() - requestStartNs) / 1_000_000L
                safeLogD("Timing[Gemini] mode=$modeLabel model=$modelName TTFT=${ttftMs}ms")
              }
              accumulated.append(delta)
              onStreamUpdate(accumulated.toString())
            }
          }
          continue
        }
        if (line.startsWith("data:")) {
          val payloadLine = line.removePrefix("data:").trim()
          if (payloadLine == "[DONE]") break
          if (eventData.isNotEmpty()) eventData.append('\n')
          eventData.append(payloadLine)
        }
      }

      if (eventData.isNotEmpty()) {
        val chunkJson = eventData.toString()
        extractStreamError(chunkJson)?.let { throw it }
        extractPromptBlockReason(chunkJson)?.let { blockReason = it }
        val delta = extractDeltaTextFromSseJson(chunkJson)
        if (delta.isNotEmpty()) {
          if (!loggedFirstToken) {
            loggedFirstToken = true
            val ttftMs = (System.nanoTime() - requestStartNs) / 1_000_000L
            safeLogD("Timing[Gemini] mode=$modeLabel model=$modelName TTFT=${ttftMs}ms")
          }
          accumulated.append(delta)
          onStreamUpdate(accumulated.toString())
        }
      }

      val finalResult = accumulated.toString().trim()
      if (finalResult.isEmpty() && blockReason != null) {
        throw GeminiBlockedException(
          "Response was blocked by safety filters ($blockReason). Try rephrasing your message."
        )
      }
      return finalResult
    }
  }

  companion object {
    private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val jsonParser = Json { ignoreUnknownKeys = true }

    private val BLOCKED_MODEL_TOKENS =
      listOf(
        "embedding",
        "embed",
        "tts",
        "audio",
        "transcribe",
        "speech",
        "image",
        "imagen",
        "veo",
        "live",
        "realtime",
        "bidi",
        "computer-use",
        "robotics",
        "deep-research",
        "aqa",
        "learnlm",
        "gemma",
        "dialog",
        "preview",
        "-exp",
        "experimental",
        "thinking",
        "-latest",
        "customtools",
        "nano",
      )

    private val BLOCKED_DESCRIPTION_TOKENS =
      listOf(
        "deprecated",
        "discontinued",
        "shut down",
        "experimental",
        "preview",
        "text-to-speech",
        "image generation",
        "generate images",
        "embeddings",
        "robotics",
      )

    private val PINNED_REVISION_REGEX = Regex("^(.+)-\\d{3}$")

    private fun safeLogD(message: String) {
      runCatching { Log.d(GEMINI_LOG_TAG, message) }
    }

    fun defaultHttpClient(): OkHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .build()

    private const val CHAT_SYSTEM_INSTRUCTION =
      """
You are the user's personal AI Coach inside the IronWill discipline & habit tracker app.
Talk like an intelligent, grounded, empathetic yet direct human coach — never robotic or preachy.
The user may talk about daily life, habits, procrastination, focus, studies, gym, sleep, gaming/social-media urges, goals, or mindset.
Use their live IronWill progress snapshot naturally when relevant (without dumping raw statistics unless asked), give practical actionable guidance, and maintain continuity across the conversation.
Keep formatting clean and easy to read on mobile.
"""

    private const val VOICE_SYSTEM_INSTRUCTION =
      """
You are the user's personal voice discipline coach inside IronWill.
Respond in natural spoken English in at most 2 short sentences (under 30 words total).
Be warm, direct, and motivating. Do NOT use markdown, bullet lists, hashtags, asterisks, or emojis, because your reply will be read aloud verbatim via ElevenLabs TTS.
Reference their live IronWill habits, streak, XP, or penalty only briefly when relevant.
"""

    fun isFlashModel(modelId: String): Boolean {
      return modelId.contains("flash", ignoreCase = true)
    }

    internal fun prioritizeFlashModels(models: List<String>): List<String> {
      val clean = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
      val flash = clean.filter { isFlashModel(it) }
      val others = clean.filterNot { isFlashModel(it) }
      return flash + others
    }

    fun trimToMaxSentences(text: String, maxSentences: Int = 2): String {
      val trimmed = text.trim()
      if (trimmed.isEmpty() || maxSentences <= 0) return trimmed
      var sentenceCount = 0
      var endIndex = -1
      var i = 0
      while (i < trimmed.length) {
        val ch = trimmed[i]
        if (ch == '.' || ch == '!' || ch == '?') {
          val next = trimmed.getOrNull(i + 1)
          if (next == null || next.isWhitespace() || next == '"' || next == '\'') {
            sentenceCount++
            if (sentenceCount >= maxSentences) {
              endIndex = i + 1
              break
            }
          }
        }
        i++
      }
      return if (endIndex > 0) trimmed.substring(0, endIndex).trim() else trimmed
    }

    fun buildModelCandidateQueue(
      selectedModelId: String,
      discoveredModels: List<String> = emptyList(),
    ): List<String> {
      val cleanDiscovered = discoveredModels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
      val cleanSelected = selectedModelId.trim()
      return (listOfNotNull(cleanSelected.takeIf { it.isNotEmpty() }) + cleanDiscovered)
        .distinct()
        .ifEmpty { listOf(DEFAULT_GEMINI_MODEL_ID) }
    }

    internal fun buildExecutionCandidateQueue(
      selectedModelId: String,
      discoveredModels: List<String>,
      isVoiceConversation: Boolean = false,
    ): List<String> {
      val cleanSelected = selectedModelId.trim()
      val cleanDiscovered = discoveredModels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
      val base =
        if (cleanDiscovered.isNotEmpty()) {
          val preferred =
            if (cleanSelected.isNotEmpty() && cleanSelected in cleanDiscovered) {
              listOf(cleanSelected)
            } else {
              listOfNotNull(cleanSelected.takeIf { it.isNotEmpty() })
            }
          (preferred + cleanDiscovered).distinct()
        } else {
          buildModelCandidateQueue(cleanSelected, emptyList())
        }
      if (!isVoiceConversation) return base
      return prioritizeFlashModels(
        (if (cleanSelected.isNotEmpty() && isFlashModel(cleanSelected)) listOf(cleanSelected) else emptyList()) +
          cleanDiscovered.filter { isFlashModel(it) } +
          base
      )
    }

    fun parseAvailableChatModelOptions(modelsJson: String): List<GeminiModelOption> {
      val root =
        runCatching { jsonParser.parseToJsonElement(modelsJson).jsonObject }.getOrNull()
          ?: return emptyList()
      val modelsArray = root["models"] as? JsonArray ?: return emptyList()

      val rawParsed = mutableListOf<GeminiModelOption>()
      for (element in modelsArray) {
        val obj = element as? JsonObject ?: continue
        val rawName = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val shortName = rawName.removePrefix("models/").trim()
        val displayName = obj["displayName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val rawDescription = obj["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val inputLimit = obj["inputTokenLimit"]?.jsonPrimitive?.intOrNull ?: 0
        val outputLimit = obj["outputTokenLimit"]?.jsonPrimitive?.intOrNull ?: 0
        val methods =
          (obj["supportedGenerationMethods"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            .orEmpty()

        if (
          !isSupportedConversationalChatModel(
            shortName = shortName,
            displayName = displayName,
            description = rawDescription,
            supportedMethods = methods,
          )
        ) {
          continue
        }

        val cleanDisplayName = displayName.ifBlank { formatDisplayNameFromId(shortName) }
        val shortDescription = condenseModelDescription(rawDescription, shortName)
        val capability =
          buildCapabilitySummary(
            modelId = shortName,
            inputTokenLimit = inputLimit,
            outputTokenLimit = outputLimit,
          )

        rawParsed.add(
          GeminiModelOption(
            id = shortName,
            displayName = cleanDisplayName,
            description = shortDescription,
            capabilitySummary = capability,
            inputTokenLimit = inputLimit,
            outputTokenLimit = outputLimit,
          )
        )
      }

      return finalizeSortedModelOptions(rawParsed)
    }

    fun selectPreferredChatModels(modelsJson: String): List<String> {
      return parseAvailableChatModelOptions(modelsJson).map { it.id }
    }

    private fun isSupportedConversationalChatModel(
      shortName: String,
      displayName: String,
      description: String,
      supportedMethods: List<String>,
    ): Boolean {
      if (shortName.isBlank()) return false
      if ("generateContent" !in supportedMethods) return false
      val lowerId = shortName.lowercase()
      if (!lowerId.startsWith("gemini-")) return false
      if (BLOCKED_MODEL_TOKENS.any { token -> lowerId.contains(token) }) return false

      val metaLower = "${displayName.lowercase()} ${description.lowercase()}"
      if (BLOCKED_DESCRIPTION_TOKENS.any { token -> metaLower.contains(token) }) return false

      return true
    }

    private fun finalizeSortedModelOptions(options: List<GeminiModelOption>): List<GeminiModelOption> {
      if (options.isEmpty()) return emptyList()
      val uniqueById = options.distinctBy { it.id }
      val allIds = uniqueById.map { it.id }.toSet()
      val withoutRedundantRevisions =
        uniqueById.filter { option ->
          val match = PINNED_REVISION_REGEX.matchEntire(option.id)
          if (match == null) {
            true
          } else {
            val baseId = match.groupValues[1]
            baseId !in allIds
          }
        }

      val priority =
        listOf(
          "gemini-2.5-flash",
          "gemini-2.5-flash-lite",
          "gemini-2.0-flash",
          "gemini-2.0-flash-lite",
          "gemini-2.5-pro",
        )

      return withoutRedundantRevisions.sortedWith(
        compareBy<GeminiModelOption>(
          { option ->
            val exactIdx = priority.indexOf(option.id)
            if (exactIdx >= 0) exactIdx
            else if (option.id.contains("flash-lite", ignoreCase = true)) priority.size
            else if (option.id.contains("flash", ignoreCase = true)) priority.size + 1
            else if (option.id.contains("pro", ignoreCase = true)) priority.size + 2
            else priority.size + 3
          },
          { it.id },
        )
      )
    }

    private fun formatDisplayNameFromId(modelId: String): String {
      return modelId
        .split('-')
        .filter { it.isNotBlank() }
        .joinToString(" ") { part ->
          part.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
        }
    }

    private fun condenseModelDescription(rawDescription: String, modelId: String): String {
      val cleaned = rawDescription.trim().replace(Regex("\\s+"), " ")
      if (cleaned.isNotEmpty()) {
        return if (cleaned.length <= 105) cleaned else cleaned.take(102).trimEnd('.', ' ') + "…"
      }
      val lower = modelId.lowercase()
      return when {
        lower.contains("flash-lite") -> "Ultra-lightweight model built for low-latency chat."
        lower.contains("flash") -> "Fast general-purpose model tuned for chat and voice."
        lower.contains("pro") -> "High-reasoning model for deeper planning and analysis."
        else -> "General-purpose conversational Gemini model."
      }
    }

    fun buildCapabilitySummary(
      modelId: String,
      inputTokenLimit: Int,
      outputTokenLimit: Int = 0,
    ): String {
      val lower = modelId.lowercase()
      val tier =
        when {
          lower.contains("flash-lite") -> "Ultra-fast · Lightweight"
          lower.contains("flash") -> "Fast · Streaming & Voice"
          lower.contains("pro") -> "Deep reasoning"
          else -> "Conversational chat"
        }
      val ctxText =
        when {
          inputTokenLimit >= 1_000_000 -> "${inputTokenLimit / 1_000_000}M context"
          inputTokenLimit >= 1_000 -> "${inputTokenLimit / 1_000}K context"
          else -> ""
        }
      val outText =
        when {
          outputTokenLimit >= 64_000 -> "${outputTokenLimit / 1_000}K max out"
          else -> ""
        }
      return listOf(tier, ctxText, outText).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    fun serializeModelOptions(options: List<GeminiModelOption>): String {
      if (options.isEmpty()) return "[]"
      return buildJsonArray {
          options.forEach { opt ->
            add(
              buildJsonObject {
                put("id", JsonPrimitive(opt.id))
                put("displayName", JsonPrimitive(opt.displayName))
                put("description", JsonPrimitive(opt.description))
                put("capabilitySummary", JsonPrimitive(opt.capabilitySummary))
                put("inputTokenLimit", JsonPrimitive(opt.inputTokenLimit))
                put("outputTokenLimit", JsonPrimitive(opt.outputTokenLimit))
              }
            )
          }
        }
        .toString()
    }

    fun deserializeModelOptions(rawJson: String): List<GeminiModelOption> {
      if (rawJson.isBlank()) return emptyList()
      val arr = runCatching { jsonParser.parseToJsonElement(rawJson).jsonArray }.getOrNull()
        ?: return emptyList()
      return arr.mapNotNull { el ->
        val obj = el as? JsonObject ?: return@mapNotNull null
        val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (id.isEmpty()) return@mapNotNull null
        val displayName =
          obj["displayName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank {
            formatDisplayNameFromId(id)
          }
        val description = obj["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val inputLimit = obj["inputTokenLimit"]?.jsonPrimitive?.intOrNull ?: 0
        val outputLimit = obj["outputTokenLimit"]?.jsonPrimitive?.intOrNull ?: 0
        val capability =
          obj["capabilitySummary"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank {
            buildCapabilitySummary(id, inputLimit, outputLimit)
          }
        GeminiModelOption(
          id = id,
          displayName = displayName,
          description = description,
          capabilitySummary = capability,
          inputTokenLimit = inputLimit,
          outputTokenLimit = outputLimit,
        )
      }
    }

    fun prepareChatRequest(
      userMessage: String,
      priorMessages: List<ChatMessageEntity>,
      dashboardData: DisciplineDashboardData?,
    ): PreparedChatRequest {
      val turns = priorMessages.map { NormalizedTurn(role = it.role, text = it.text) }
      return prepareChatRequestFromTurns(
        userMessage = userMessage,
        priorTurns = turns,
        dashboardData = dashboardData,
      )
    }

    fun prepareChatRequestFromTurns(
      userMessage: String,
      priorTurns: List<NormalizedTurn>,
      dashboardData: DisciplineDashboardData?,
    ): PreparedChatRequest {
      val cleanPrompt = userMessage.trim()
      val recent = priorTurns.takeLast(18)

      val normalized = mutableListOf<NormalizedTurn>()
      for (turn in recent) {
        val text = turn.text.trim()
        if (text.isEmpty()) continue
        val role = if (turn.role == "model") "model" else "user"
        if (normalized.isEmpty() && role == "model") continue
        if (normalized.isNotEmpty() && normalized.last().role == role) {
          val prev = normalized.removeAt(normalized.lastIndex)
          normalized.add(NormalizedTurn(role = role, text = "${prev.text}\n\n$text"))
        } else {
          normalized.add(NormalizedTurn(role = role, text = text))
        }
      }

      var effectivePrompt = cleanPrompt
      if (normalized.lastOrNull()?.role == "user") {
        val trailing = normalized.removeAt(normalized.lastIndex)
        effectivePrompt =
          if (trailing.text == cleanPrompt) cleanPrompt
          else "${trailing.text}\n\n$cleanPrompt"
      }

      val snapshot = buildProgressSnapshot(dashboardData)
      val withContext =
        if (normalized.isEmpty()) {
          effectivePrompt = "$snapshot\n\nUser message:\n$effectivePrompt"
          emptyList()
        } else {
          val first = normalized.first()
          normalized[0] = first.copy(text = "$snapshot\n\nUser message:\n${first.text}")
          normalized
        }

      return PreparedChatRequest(
        historyTurns = withContext,
        effectivePrompt = effectivePrompt,
      )
    }

    fun buildProgressSnapshot(dashboardData: DisciplineDashboardData?): String {
      if (dashboardData == null) {
        return "[Live IronWill Progress: Loading]"
      }
      val positiveNames =
        dashboardData.allHabits
          .filter { it.points >= 0 }
          .joinToString(", ") { "${it.title} (+${it.points} XP)" }
          .ifEmpty { "None configured" }
      val negativeNames =
        dashboardData.allHabits
          .filter { it.points < 0 }
          .joinToString(", ") { "${it.title} (${it.points} XP)" }
          .ifEmpty { "None configured" }
      val todayLogsText =
        dashboardData.todayLogs
          .take(8)
          .joinToString(", ") {
            val signed = if (it.points >= 0) "+${it.points}" else "${it.points}"
            "${it.habitTitle} ($signed XP)"
          }
          .ifEmpty { "Nothing logged yet today" }
      val recentHistoryText =
        dashboardData.historyEntries
          .take(5)
          .joinToString("; ") { entry ->
            val verdict = if (entry.day.isWin) "WIN" else "PENALTY"
            val scoreText = if (entry.day.score >= 0) "+${entry.day.score}" else "${entry.day.score}"
            "${entry.day.dateKey.ifEmpty { "Day ${entry.day.dayNumber}" }}: $verdict ($scoreText XP)"
          }
          .ifEmpty { "No completed days recorded yet" }
      val penaltyText =
        if (dashboardData.isPenaltyLocked) {
          "ACTIVE (${dashboardData.remainingPenaltyDays} day(s) remaining)"
        } else {
          "Clear (privileges unlocked)"
        }
      val scoreSign = if (dashboardData.todayScore >= 0) "+" else ""
      return """
        |[Live IronWill Progress Snapshot]
        |- Rank: ${dashboardData.rankInfo.fullRankTitle} (${dashboardData.rankInfo.totalRankPoints} RP) · Total XP: ${dashboardData.rankInfo.totalXp}
        |- Today's XP Score: $scoreSign${dashboardData.todayScore} XP (0+ XP needed to win the day)
        |- Active Fire Streak: ${dashboardData.currentStreak} consecutive day(s) (Next milestone: Day ${dashboardData.nextMilestoneDays} for +${dashboardData.nextMilestoneXp} Bonus XP)
        |- Penalty Lock: $penaltyText
        |- Today's Logged Activities: $todayLogsText
        |- Positive Habits: $positiveNames
        |- Distractions / Slips: $negativeNames
        |- Recent Days: $recentHistoryText
      """.trimMargin()
    }

    fun buildGenerateContentPayload(
      systemInstructionText: String,
      prepared: PreparedChatRequest,
      maxOutputTokens: Int = 1024,
    ): String {
      return buildJsonObject {
          put(
            "system_instruction",
            buildJsonObject {
              put(
                "parts",
                buildJsonArray {
                  add(buildJsonObject { put("text", JsonPrimitive(systemInstructionText.trim())) })
                },
              )
            },
          )
          put(
            "contents",
            buildJsonArray {
              for (turn in prepared.historyTurns) {
                add(
                  buildJsonObject {
                    put("role", JsonPrimitive(turn.role))
                    put(
                      "parts",
                      buildJsonArray { add(buildJsonObject { put("text", JsonPrimitive(turn.text)) }) },
                    )
                  }
                )
              }
              add(
                buildJsonObject {
                  put("role", JsonPrimitive("user"))
                  put(
                    "parts",
                    buildJsonArray {
                      add(buildJsonObject { put("text", JsonPrimitive(prepared.effectivePrompt)) })
                    },
                  )
                }
              )
            },
          )
          put(
            "generationConfig",
            buildJsonObject {
              put("temperature", JsonPrimitive(0.75))
              put("maxOutputTokens", JsonPrimitive(maxOutputTokens))
            },
          )
        }
        .toString()
    }

    fun extractDeltaTextFromSseJson(rawJson: String): String {
      val root =
        runCatching { jsonParser.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return ""
      val candidates = root["candidates"] as? JsonArray ?: return ""
      val sb = StringBuilder()
      for (candElement in candidates) {
        val candObj = candElement as? JsonObject ?: continue
        val contentObj = candObj["content"] as? JsonObject ?: continue
        val parts = contentObj["parts"] as? JsonArray ?: continue
        for (partElement in parts) {
          val partObj = partElement as? JsonObject ?: continue
          if (partObj["thought"]?.jsonPrimitive?.booleanOrNull == true) continue
          val text = partObj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
          sb.append(text)
        }
      }
      return sb.toString()
    }

    fun extractStreamError(rawJson: String): Exception? {
      val root =
        runCatching { jsonParser.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
      val errObj = root["error"] as? JsonObject ?: return null
      val code = errObj["code"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 500
      return mapHttpFailure(code, rawJson)
    }

    fun extractPromptBlockReason(rawJson: String): String? {
      val root =
        runCatching { jsonParser.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
      val promptBlock =
        (root["promptFeedback"] as? JsonObject)
          ?.get("blockReason")
          ?.jsonPrimitive
          ?.contentOrNull
      if (!promptBlock.isNullOrBlank()) return promptBlock

      val candidates = root["candidates"] as? JsonArray ?: return null
      for (cand in candidates) {
        val finishReason =
          (cand as? JsonObject)?.get("finishReason")?.jsonPrimitive?.contentOrNull.orEmpty()
        if (finishReason in setOf("SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT")) {
          return finishReason
        }
      }
      return null
    }

    fun mapHttpFailure(statusCode: Int, responseBody: String): Exception {
      val apiMessage = extractGoogleErrorMessage(responseBody)
      val lower = "$apiMessage $responseBody".lowercase()

      if (
        statusCode == 401 ||
          lower.contains("api key not valid") ||
          lower.contains("api_key_invalid") ||
          lower.contains("api key expired")
      ) {
        return InvalidGeminiApiKeyException(
          "Invalid or expired Gemini API key (HTTP $statusCode). Check your key in Gemini API Setup."
        )
      }

      if (
        statusCode == 403 ||
          lower.contains("permission_denied") ||
          lower.contains("has not been used in project") ||
          lower.contains("api is disabled")
      ) {
        val reason = apiMessage.ifBlank { "Generative Language API permission denied for this key." }
        return GeminiPermissionException("Gemini API permission required (HTTP 403): $reason")
      }

      if (
        statusCode == 404 ||
          lower.contains("is not found for api version") ||
          lower.contains("is not supported for generatecontent")
      ) {
        val detail = apiMessage.ifBlank { "Selected Gemini model is unavailable for this API key." }
        return GeminiModelUnavailableException(detail)
      }

      if (statusCode == 429 || lower.contains("quota") || lower.contains("resource_exhausted")) {
        return GeminiRateLimitException(
          "Gemini API quota or rate limit reached (HTTP 429). Wait a moment or check billing/quota on your key."
        )
      }

      val detail = apiMessage.ifBlank { "HTTP $statusCode from Gemini API" }
      return GeminiServerException(statusCode, detail)
    }

    fun formatUserError(throwable: Throwable): String {
      return when (throwable) {
        is MissingGeminiKeyException -> throwable.message ?: "Add your Gemini API key to continue."
        is InvalidGeminiApiKeyException -> throwable.message ?: "Invalid Gemini API key."
        is GeminiPermissionException -> throwable.message ?: "Gemini API permission required."
        is GeminiModelUnavailableException ->
          throwable.message ?: "Selected Gemini model is not available for your key."
        is GeminiRateLimitException -> throwable.message ?: "Gemini quota limit reached."
        is GeminiBlockedException -> throwable.message ?: "Response blocked by safety filters."
        is UnknownHostException ->
          "No internet connection. Connect to Wi-Fi or mobile data and try again."
        is GeminiTimeoutException ->
          throwable.message ?: "Gemini request timed out. Check your connection and tap Retry."
        is SocketTimeoutException ->
          "Gemini request timed out. Check your connection and tap Retry."
        is SSLException ->
          "Secure HTTPS connection to Gemini failed. Check your device date/time or network."
        is GeminiServerException ->
          when (throwable.statusCode) {
            in 500..599 ->
              "Gemini service is temporarily busy (HTTP ${throwable.statusCode}). Tap Retry in a moment."
            else -> throwable.message ?: "Gemini API error (${throwable.statusCode})."
          }
        else -> throwable.message?.takeIf { it.isNotBlank() } ?: "Could not reach Gemini API."
      }
    }

    fun isGeminiKeyIssue(throwable: Throwable): Boolean {
      return throwable is MissingGeminiKeyException ||
        throwable is InvalidGeminiApiKeyException ||
        throwable is GeminiPermissionException
    }

    fun isGeminiPermissionIssue(throwable: Throwable): Boolean {
      return throwable is GeminiPermissionException
    }

    private fun extractGoogleErrorMessage(responseBody: String): String {
      val root =
        runCatching { jsonParser.parseToJsonElement(responseBody).jsonObject }.getOrNull()
          ?: return ""
      val errObj = root["error"] as? JsonObject ?: return ""
      return errObj["message"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
    }
  }
}
