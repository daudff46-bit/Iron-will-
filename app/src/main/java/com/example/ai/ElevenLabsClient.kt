package com.example.ai

import android.media.MediaDataSource
import android.util.Log
import androidx.compose.runtime.Immutable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private const val ELEVENLABS_LOG_TAG = "ElevenLabsClient"

@Immutable
data class ElevenLabsVoiceOption(
  val voiceId: String,
  val name: String,
  val subtitle: String,
)

val ELEVENLABS_STARTER_VOICES =
  listOf(
    ElevenLabsVoiceOption(
      voiceId = "21m00Tcm4TlvDq8ikWAM",
      name = "Rachel",
      subtitle = "Warm & calm conversational voice",
    ),
    ElevenLabsVoiceOption(
      voiceId = "EXAVITQu4vr4xnSDxMaL",
      name = "Sarah",
      subtitle = "Clear & natural female voice",
    ),
    ElevenLabsVoiceOption(
      voiceId = "ErXwobaYiN019PkySvjV",
      name = "Antoni",
      subtitle = "Steady & grounded male voice",
    ),
    ElevenLabsVoiceOption(
      voiceId = "TxGEqnHWrfWFTfGW9XjX",
      name = "Josh",
      subtitle = "Direct & energetic coach voice",
    ),
    ElevenLabsVoiceOption(
      voiceId = "pNInz6obpgDQGcFmaJgB",
      name = "Adam",
      subtitle = "Deep & authoritative male voice",
    ),
  )

@Immutable
enum class ElevenLabsErrorKind {
  INVALID_KEY,
  PERMISSION_REQUIRED,
  VOICE_NOT_FOUND,
  QUOTA_EXCEEDED,
  VALIDATION,
  NETWORK,
  SERVER,
}

sealed interface ElevenLabsVoicesResult {
  data class Success(val voices: List<ElevenLabsVoiceOption>) : ElevenLabsVoicesResult

  data class Error(
    val message: String,
    val isPermissionIssue: Boolean = false,
    val errorKind: ElevenLabsErrorKind = ElevenLabsErrorKind.SERVER,
  ) : ElevenLabsVoicesResult
}

sealed interface ElevenLabsSynthesisResult {
  data class Success(val audioFile: File) : ElevenLabsSynthesisResult

  data class Error(
    val message: String,
    val errorKind: ElevenLabsErrorKind = ElevenLabsErrorKind.SERVER,
  ) : ElevenLabsSynthesisResult {
    val isPermissionIssue: Boolean
      get() = errorKind == ElevenLabsErrorKind.PERMISSION_REQUIRED
  }
}

class ElevenLabsApiException(
  val statusCode: Int,
  override val message: String,
  val errorKind: ElevenLabsErrorKind = ElevenLabsErrorKind.SERVER,
) : IOException(message)

/**
 * Thread-safe progressive [MediaDataSource] allowing [android.media.MediaPlayer]
 * to start decoding and playing ElevenLabs MP3 audio as soon as the first chunks
 * arrive over the network, before the full audio file finishes downloading.
 */
class ProgressiveAudioMediaDataSource(
  initialCapacity: Int = 32 * 1024,
) : MediaDataSource() {
  private val lock = Object()
  private var buffer = ByteArray(initialCapacity)
  private var writtenSize = 0
  private var completed = false
  private var closed = false
  private var streamFailure: Throwable? = null

  fun append(chunk: ByteArray, length: Int) {
    if (length <= 0) return
    synchronized(lock) {
      if (closed) return
      val required = writtenSize + length
      if (required > buffer.size) {
        val newCapacity = maxOf(buffer.size * 2, required + 16 * 1024)
        buffer = buffer.copyOf(newCapacity)
      }
      System.arraycopy(chunk, 0, buffer, writtenSize, length)
      writtenSize = required
      lock.notifyAll()
    }
  }

  fun markCompleted() {
    synchronized(lock) {
      completed = true
      lock.notifyAll()
    }
  }

  fun markFailed(error: Throwable) {
    synchronized(lock) {
      streamFailure = error
      completed = true
      lock.notifyAll()
    }
  }

  override fun readAt(position: Long, outBuffer: ByteArray, offset: Int, size: Int): Int {
    if (position < 0L || size <= 0) return 0
    synchronized(lock) {
      while (!closed && streamFailure == null && !completed && position >= writtenSize.toLong()) {
        try {
          lock.wait(250L)
        } catch (_: InterruptedException) {
          Thread.currentThread().interrupt()
          return -1
        }
      }
      if (closed || streamFailure != null) return -1
      val posInt = position.toInt()
      if (posInt >= writtenSize) {
        return -1
      }
      val available = writtenSize - posInt
      val toCopy = minOf(size, available)
      System.arraycopy(buffer, posInt, outBuffer, offset, toCopy)
      return toCopy
    }
  }

  override fun getSize(): Long {
    synchronized(lock) {
      return if (completed && streamFailure == null) writtenSize.toLong() else -1L
    }
  }

  override fun close() {
    synchronized(lock) {
      closed = true
      lock.notifyAll()
    }
  }
}

class ElevenLabsClient(
  private val httpClient: OkHttpClient = defaultHttpClient(),
  private val baseUrl: String = ELEVENLABS_BASE_URL,
) {

  suspend fun fetchAccountVoices(apiKey: String): ElevenLabsVoicesResult =
    withContext(Dispatchers.IO) {
      val cleanKey = apiKey.trim()
      val keyErr = UserAiConfigStore.validateElevenLabsApiKey(cleanKey)
      if (keyErr != null) {
        return@withContext ElevenLabsVoicesResult.Error(keyErr)
      }

      try {
        withTimeout(25_000L) {
          val request =
            Request.Builder()
              .url("$baseUrl/voices")
              .header("xi-api-key", cleanKey)
              .header("Accept", "application/json")
              .get()
              .build()

          httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
              throw mapElevenLabsFailure(response.code, body)
            }
            val parsed = parseVoicesJson(body)
            if (parsed.isEmpty()) {
              ElevenLabsVoicesResult.Error(
                "No voices were returned for this ElevenLabs account."
              )
            } else {
              ElevenLabsVoicesResult.Success(parsed)
            }
          }
        }
      } catch (e: TimeoutCancellationException) {
        ElevenLabsVoicesResult.Error("ElevenLabs voice list request timed out. Please retry.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        ElevenLabsVoicesResult.Error(
          message = formatUserError(e),
          isPermissionIssue = (e as? ElevenLabsApiException)?.errorKind == ElevenLabsErrorKind.PERMISSION_REQUIRED,
        )
      }
    }

  suspend fun verifyVoiceAvailability(
    apiKey: String,
    voiceId: String,
  ): ElevenLabsVoicesResult? =
    withContext(Dispatchers.IO) {
      val cleanKey = apiKey.trim()
      val cleanVoiceId = voiceId.trim()
      try {
        withTimeout(15_000L) {
          val request =
            Request.Builder()
              .url("$baseUrl/voices/$cleanVoiceId")
              .header("xi-api-key", cleanKey)
              .header("Accept", "application/json")
              .get()
              .build()
          httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
              val failure = mapElevenLabsFailure(response.code, body)
              if (failure.errorKind != ElevenLabsErrorKind.SERVER) {
                // If key has TTS permission only (missing voices_read), let TTS call itself proceed!
                if (
                  failure.errorKind == ElevenLabsErrorKind.PERMISSION_REQUIRED &&
                    failure.message.contains("voices_read", ignoreCase = true)
                ) {
                  return@withTimeout null
                }
                return@withTimeout ElevenLabsVoicesResult.Error(
                  message = failure.message,
                  isPermissionIssue = failure.errorKind == ElevenLabsErrorKind.PERMISSION_REQUIRED,
                  errorKind = failure.errorKind,
                )
              }
              return@withTimeout ElevenLabsVoicesResult.Error(
                message = failure.message,
                isPermissionIssue = false,
                errorKind = ElevenLabsErrorKind.VOICE_NOT_FOUND,
              )
            }
            null
          }
        }
      } catch (e: CancellationException) {
        if (e is TimeoutCancellationException) null else throw e
      } catch (_: Exception) {
        null
      }
    }

  suspend fun synthesizeSpeechToFile(
    apiKey: String,
    voiceId: String,
    text: String,
    cacheDir: File,
    filePrefix: String = "ironwill_tts",
    validateVoiceFirst: Boolean = false,
  ): ElevenLabsSynthesisResult =
    streamSpeechToFile(
      apiKey = apiKey,
      voiceId = voiceId,
      text = text,
      cacheDir = cacheDir,
      filePrefix = filePrefix,
      validateVoiceFirst = validateVoiceFirst,
      onStreamReady = null,
    )

  /**
   * Streams TTS audio from ElevenLabs' `/stream` endpoint using `eleven_flash_v2_5` first.
   * Invokes [onStreamReady] as soon as the initial audio chunk threshold arrives (~8 KB or EOF)
   * so MediaPlayer can begin preparing/playing before the full audio download completes.
   */
  suspend fun streamSpeechToFile(
    apiKey: String,
    voiceId: String,
    text: String,
    cacheDir: File,
    filePrefix: String = "ironwill_tts",
    validateVoiceFirst: Boolean = false,
    onStreamReady: ((ProgressiveAudioMediaDataSource, File) -> Unit)? = null,
  ): ElevenLabsSynthesisResult =
    withContext(Dispatchers.IO) {
      val cleanKey = apiKey.trim()
      val keyErr = UserAiConfigStore.validateElevenLabsApiKey(cleanKey)
      if (keyErr != null) {
        return@withContext ElevenLabsSynthesisResult.Error(keyErr, ElevenLabsErrorKind.INVALID_KEY)
      }

      val cleanVoiceId = voiceId.trim()
      val voiceErr = UserAiConfigStore.validateVoiceId(cleanVoiceId)
      if (voiceErr != null) {
        return@withContext ElevenLabsSynthesisResult.Error(voiceErr, ElevenLabsErrorKind.VALIDATION)
      }

      val preparedText = prepareTextForElevenLabs(text)
      if (preparedText.isEmpty()) {
        return@withContext ElevenLabsSynthesisResult.Error(
          "Nothing to speak.",
          ElevenLabsErrorKind.VALIDATION,
        )
      }

      if (validateVoiceFirst) {
        val voiceCheckErr = verifyVoiceAvailability(cleanKey, cleanVoiceId)
        if (voiceCheckErr is ElevenLabsVoicesResult.Error) {
          val kind =
            when {
              voiceCheckErr.isPermissionIssue -> ElevenLabsErrorKind.PERMISSION_REQUIRED
              voiceCheckErr.errorKind != ElevenLabsErrorKind.SERVER -> voiceCheckErr.errorKind
              else -> ElevenLabsErrorKind.VOICE_NOT_FOUND
            }
          return@withContext ElevenLabsSynthesisResult.Error(voiceCheckErr.message, kind)
        }
      }

      val totalStartNs = System.nanoTime()
      try {
        withTimeout(45_000L) {
          var lastModelError: ElevenLabsApiException? = null
          for (modelId in TTS_MODEL_CANDIDATES) {
            val payload = buildTtsPayload(text = preparedText, modelId = modelId)
            val request =
              Request.Builder()
                .url(
                  "$baseUrl/text-to-speech/$cleanVoiceId/stream?output_format=mp3_44100_128&optimize_streaming_latency=3"
                )
                .header("xi-api-key", cleanKey)
                .header("Accept", "audio/mpeg")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).execute().use { response ->
              val contentType = response.header("Content-Type").orEmpty().lowercase()
              if (!response.isSuccessful) {
                val errorBody = response.body?.string().orEmpty()
                val mapped = mapElevenLabsFailure(response.code, errorBody)
                if (
                  (response.code == 400 || response.code == 422) &&
                    (mapped.message.contains("model", ignoreCase = true) ||
                      errorBody.contains("model_not_supported", ignoreCase = true) ||
                      errorBody.contains("model_deprecated", ignoreCase = true))
                ) {
                  lastModelError = mapped
                  return@use
                }
                throw mapped
              }

              if (contentType.contains("application/json") || contentType.startsWith("text/")) {
                val textBody = response.body?.string().orEmpty()
                throw mapElevenLabsFailure(response.code, textBody)
              }

              val byteStream =
                response.body?.byteStream()
                  ?: return@withTimeout ElevenLabsSynthesisResult.Error(
                    "ElevenLabs returned empty audio. Verify your Voice ID and account character quota.",
                    ElevenLabsErrorKind.VALIDATION,
                  )

              val outputFile = File.createTempFile("${filePrefix}_", ".mp3", cacheDir)
              val dataSource = ProgressiveAudioMediaDataSource()
              var totalBytes = 0
              var streamSignaled = false
              var ttfbLogged = false

              try {
                FileOutputStream(outputFile).use { fos ->
                  val readBuf = ByteArray(8192)
                  while (true) {
                    val read = byteStream.read(readBuf)
                    if (read == -1) break
                    if (read == 0) continue

                    if (!ttfbLogged) {
                      ttfbLogged = true
                      val ttfbMs = (System.nanoTime() - totalStartNs) / 1_000_000L
                      safeLogD("Timing[ElevenLabs] firstChunk=${ttfbMs}ms model=$modelId")
                    }

                    fos.write(readBuf, 0, read)
                    dataSource.append(readBuf, read)
                    totalBytes += read

                    if (!streamSignaled && onStreamReady != null && totalBytes >= STREAM_START_BUFFER_BYTES) {
                      streamSignaled = true
                      val readyMs = (System.nanoTime() - totalStartNs) / 1_000_000L
                      safeLogD("Timing[ElevenLabs] streamReady=${readyMs}ms bufferedBytes=$totalBytes model=$modelId")
                      onStreamReady(dataSource, outputFile)
                    }
                  }
                  fos.flush()
                }

                if (totalBytes < 256) {
                  dataSource.markFailed(IOException("Empty ElevenLabs audio"))
                  runCatching { outputFile.delete() }
                  return@withTimeout ElevenLabsSynthesisResult.Error(
                    "ElevenLabs returned empty audio. Verify your Voice ID and account character quota.",
                    ElevenLabsErrorKind.VALIDATION,
                  )
                }

                dataSource.markCompleted()
                if (!streamSignaled && onStreamReady != null) {
                  streamSignaled = true
                  val readyMs = (System.nanoTime() - totalStartNs) / 1_000_000L
                  safeLogD("Timing[ElevenLabs] streamReadyAtEof=${readyMs}ms bytes=$totalBytes model=$modelId")
                  onStreamReady(dataSource, outputFile)
                }

                val totalMs = (System.nanoTime() - totalStartNs) / 1_000_000L
                safeLogD("Timing[ElevenLabs] downloadComplete=${totalMs}ms bytes=$totalBytes model=$modelId")
                return@withTimeout ElevenLabsSynthesisResult.Success(outputFile)
              } catch (streamEx: Throwable) {
                dataSource.markFailed(streamEx)
                runCatching { outputFile.delete() }
                throw streamEx
              }
            }
          }

          throw (
            lastModelError
              ?: ElevenLabsApiException(422, "Unable to synthesize speech with this ElevenLabs model.")
          )
        }
      } catch (e: TimeoutCancellationException) {
        ElevenLabsSynthesisResult.Error(
          "ElevenLabs TTS request timed out. Please try again.",
          ElevenLabsErrorKind.NETWORK,
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: ElevenLabsApiException) {
        ElevenLabsSynthesisResult.Error(e.message, e.errorKind)
      } catch (e: Exception) {
        ElevenLabsSynthesisResult.Error(
          message = formatUserError(e),
          errorKind =
            if (e is UnknownHostException || e is SocketTimeoutException || e is SSLException) {
              ElevenLabsErrorKind.NETWORK
            } else {
              ElevenLabsErrorKind.SERVER
            },
        )
      }
    }

  companion object {
    private const val ELEVENLABS_BASE_URL = "https://api.elevenlabs.io/v1"
    private const val STREAM_START_BUFFER_BYTES = 8192
    private val TTS_MODEL_CANDIDATES = listOf("eleven_flash_v2_5", "eleven_multilingual_v2")
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val jsonParser = Json { ignoreUnknownKeys = true }

    private fun safeLogD(message: String) {
      runCatching { Log.d(ELEVENLABS_LOG_TAG, message) }
    }

    fun defaultHttpClient(): OkHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    fun buildTtsPayload(text: String, modelId: String = "eleven_flash_v2_5"): String {
      return buildJsonObject {
          put("text", JsonPrimitive(text))
          put("model_id", JsonPrimitive(modelId))
          put(
            "voice_settings",
            buildJsonObject {
              put("stability", JsonPrimitive(0.45))
              put("similarity_boost", JsonPrimitive(0.78))
            },
          )
        }
        .toString()
    }

    fun parseVoicesJson(rawJson: String): List<ElevenLabsVoiceOption> {
      val root =
        runCatching { jsonParser.parseToJsonElement(rawJson).jsonObject }.getOrNull()
          ?: return emptyList()
      val voicesArray = root["voices"] as? JsonArray ?: return emptyList()
      return voicesArray.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val id = obj["voice_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (id.isEmpty() || name.isEmpty()) return@mapNotNull null
        val category = obj["category"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val labelsObj = obj["labels"] as? JsonObject
        val accent = labelsObj?.get("accent")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val subtitle =
          listOf(category, accent)
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
            .ifEmpty { "ElevenLabs voice" }
        ElevenLabsVoiceOption(voiceId = id, name = name, subtitle = subtitle)
      }
    }

    fun prepareTextForElevenLabs(rawText: String, maxChars: Int = 1200): String {
      val clean = VoiceSessionController.sanitizeForSpeech(rawText)
      if (clean.length <= maxChars) return clean
      val clipped = clean.take(maxChars)
      val sentenceEnd = clipped.lastIndexOfAny(charArrayOf('.', '!', '?'))
      return if (sentenceEnd >= maxChars / 2) {
        clipped.substring(0, sentenceEnd + 1).trim()
      } else {
        val lastSpace = clipped.lastIndexOf(' ')
        (if (lastSpace > 40) clipped.substring(0, lastSpace) else clipped).trim() + "."
      }
    }

    fun mapElevenLabsFailure(statusCode: Int, responseBody: String): ElevenLabsApiException {
      val parsed = extractDetailMetadata(responseBody)
      val detailMsg = parsed.message
      val statusTag = parsed.status.lowercase()
      val lower = "$detailMsg $statusTag $responseBody".lowercase()

      if (statusTag == "voice_not_found" || statusCode == 404 || lower.contains("voice_not_found")) {
        return ElevenLabsApiException(
          statusCode = statusCode,
          message =
            detailMsg.ifBlank {
              "ElevenLabs Voice ID was not found (HTTP $statusCode). Tap Load My Voices to pick a valid voice."
            },
          errorKind = ElevenLabsErrorKind.VOICE_NOT_FOUND,
        )
      }

      if (
        statusTag == "quota_exceeded" ||
          statusCode == 429 ||
          lower.contains("quota_exceeded") ||
          lower.contains("character limit") ||
          lower.contains("too_many_concurrent_requests")
      ) {
        return ElevenLabsApiException(
          statusCode = statusCode,
          message =
            detailMsg.ifBlank {
              "ElevenLabs character quota or rate limit exceeded (HTTP $statusCode)."
            },
          errorKind = ElevenLabsErrorKind.QUOTA_EXCEEDED,
        )
      }

      if (
        statusTag == "missing_permissions" ||
          statusCode == 402 ||
          statusCode == 403 ||
          lower.contains("missing the permission") ||
          lower.contains("missing_permissions") ||
          lower.contains("paid_plan_required") ||
          lower.contains("subscription") ||
          lower.contains("only available on")
      ) {
        val reason =
          detailMsg.ifBlank {
            "Missing ElevenLabs TTS or voice permission for this API key/plan (HTTP $statusCode)."
          }
        return ElevenLabsApiException(
          statusCode = statusCode,
          message = "$reason (HTTP $statusCode)",
          errorKind = ElevenLabsErrorKind.PERMISSION_REQUIRED,
        )
      }

      if (statusCode == 401 || statusTag == "invalid_api_key" || lower.contains("invalid api key")) {
        val reason = detailMsg.ifBlank { "Invalid ElevenLabs API key" }
        return ElevenLabsApiException(
          statusCode = statusCode,
          message = "$reason (HTTP $statusCode). Check your API key in Voice Setup.",
          errorKind = ElevenLabsErrorKind.INVALID_KEY,
        )
      }

      if (statusCode == 422 || statusCode == 400) {
        return ElevenLabsApiException(
          statusCode = statusCode,
          message =
            detailMsg.ifBlank {
              "Invalid ElevenLabs Voice ID or request parameters (HTTP $statusCode)."
            },
          errorKind = ElevenLabsErrorKind.VALIDATION,
        )
      }

      if (statusCode in 500..599) {
        return ElevenLabsApiException(
          statusCode = statusCode,
          message = "ElevenLabs service is temporarily unavailable (HTTP $statusCode).",
          errorKind = ElevenLabsErrorKind.SERVER,
        )
      }

      return ElevenLabsApiException(
        statusCode = statusCode,
        message = detailMsg.ifBlank { "ElevenLabs request failed (HTTP $statusCode)." },
        errorKind = ElevenLabsErrorKind.SERVER,
      )
    }

    fun formatUserError(throwable: Throwable): String {
      return when (throwable) {
        is ElevenLabsApiException -> throwable.message
        is UnknownHostException -> "No internet connection for ElevenLabs voice service."
        is SocketTimeoutException -> "ElevenLabs request timed out. Please try again."
        is SSLException -> "Secure HTTPS connection to ElevenLabs failed. Check your network."
        else -> throwable.message?.takeIf { it.isNotBlank() } ?: "ElevenLabs voice request failed."
      }
    }

    private data class DetailMetadata(
      val status: String = "",
      val message: String = "",
    )

    private fun extractDetailMetadata(responseBody: String): DetailMetadata {
      val root =
        runCatching { jsonParser.parseToJsonElement(responseBody).jsonObject }.getOrNull()
          ?: return DetailMetadata()
      val detail = root["detail"]
      return when (detail) {
        is JsonObject -> {
          val status =
            detail["status"]?.jsonPrimitive?.contentOrNull
              ?: detail["code"]?.jsonPrimitive?.contentOrNull
              ?: ""
          val msg = detail["message"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
          DetailMetadata(status = status.trim(), message = msg)
        }
        is JsonPrimitive ->
          DetailMetadata(message = detail.contentOrNull.orEmpty().trim())
        else ->
          DetailMetadata(message = root["message"]?.jsonPrimitive?.contentOrNull.orEmpty().trim())
      }
    }
  }
}
