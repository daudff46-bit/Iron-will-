package com.example.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.compose.runtime.Immutable
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "UserAiConfigStore"
private const val PREFS_NAME = "ironwill_user_ai_config"
private const val ANDROID_KEYSTORE = "AndroidKeyStore"
private const val KEY_ALIAS = "ironwill_user_secrets_aes_v1"

private const val KEY_GEMINI_CIPHER = "gemini_api_key_cipher"
private const val KEY_GEMINI_IV = "gemini_api_key_iv"
private const val KEY_GEMINI_SELECTED_MODEL = "gemini_selected_model"
private const val KEY_GEMINI_VERIFIED_MODEL = "gemini_verified_model"
private const val KEY_GEMINI_DISCOVERED_MODELS = "gemini_discovered_models"
private const val KEY_GEMINI_DISCOVERED_OPTIONS = "gemini_discovered_model_options"
private const val KEY_GEMINI_VERIFIED = "gemini_verified"

private const val KEY_ELEVENLABS_CIPHER = "elevenlabs_api_key_cipher"
private const val KEY_ELEVENLABS_IV = "elevenlabs_api_key_iv"
private const val KEY_ELEVENLABS_VOICE_ID = "elevenlabs_voice_id"
private const val KEY_ELEVENLABS_VOICE_NAME = "elevenlabs_voice_name"
private const val KEY_ELEVENLABS_VERIFIED = "elevenlabs_verified"
private const val KEY_ELEVENLABS_VERIFIED_VOICE_ID = "elevenlabs_verified_voice_id"
private const val KEY_AI_SERVICE_ENABLED = "ai_service_enabled"

@Immutable
enum class ConnectionStatus {
  UNCONFIGURED,
  SAVED,
  TESTING,
  CONNECTED,
  PERMISSION_REQUIRED,
  ERROR,
}

@Immutable
data class GeminiConfigSnapshot(
  val hasKey: Boolean = false,
  val maskedKey: String = "",
  val selectedModelId: String = DEFAULT_GEMINI_MODEL_ID,
  val verifiedModel: String? = null,
  val discoveredModels: List<String> = emptyList(),
  val discoveredModelOptions: List<GeminiModelOption> = emptyList(),
  val isVerified: Boolean = false,
) {
  val selectableModelOptions: List<GeminiModelOption>
    get() {
      if (discoveredModelOptions.isNotEmpty()) {
        return discoveredModelOptions
      }
      if (discoveredModels.isNotEmpty()) {
        return discoveredModels.distinct().map { id ->
          GeminiModelOption(
            id = id,
            displayName = id,
            description = "",
            capabilitySummary = GeminiChatClient.buildCapabilitySummary(id, 0, 0),
          )
        }
      }
      return emptyList()
    }

  val selectableModels: List<String>
    get() = selectableModelOptions.map { it.id }

  fun optionFor(modelId: String): GeminiModelOption? {
    val clean = modelId.trim()
    return selectableModelOptions.firstOrNull { it.id == clean }
  }
}

@Immutable
data class ElevenLabsConfigSnapshot(
  val hasKey: Boolean = false,
  val maskedKey: String = "",
  val voiceId: String = "",
  val voiceName: String = "",
  val isVerified: Boolean = false,
) {
  val isConfigured: Boolean
    get() = hasKey && voiceId.isNotBlank()
}

class UserAiConfigStore(context: Context) {
  private val appContext = context.applicationContext
  private val prefs by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  }

  private val keyLock = Any()

  @Volatile
  private var cachedSecretKey: SecretKey? = null

  @Volatile
  private var cachedGeminiKey: String? = null

  @Volatile
  private var geminiKeyLoaded = false

  @Volatile
  private var cachedElevenLabsKey: String? = null

  @Volatile
  private var elevenLabsKeyLoaded = false

  @Volatile
  private var warmedUp = false

  private val _geminiConfig = MutableStateFlow(GeminiConfigSnapshot())
  val geminiConfig: StateFlow<GeminiConfigSnapshot> = _geminiConfig.asStateFlow()

  private val _elevenLabsConfig = MutableStateFlow(ElevenLabsConfigSnapshot())
  val elevenLabsConfig: StateFlow<ElevenLabsConfigSnapshot> = _elevenLabsConfig.asStateFlow()

  private val _aiServiceEnabled = MutableStateFlow(false)
  val aiServiceEnabled: StateFlow<Boolean> = _aiServiceEnabled.asStateFlow()

  /**
   * Warms up SharedPreferences, AndroidKeyStore, and decrypted API key caches on a background thread.
   */
  fun warmup() {
    if (warmedUp) return
    synchronized(keyLock) {
      if (warmedUp) return
      _geminiConfig.value = loadGeminiSnapshot()
      _elevenLabsConfig.value = loadElevenLabsSnapshot()
      _aiServiceEnabled.value = prefs.getBoolean(KEY_AI_SERVICE_ENABLED, false)
      warmedUp = true
    }
  }

  fun setAiServiceEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_AI_SERVICE_ENABLED, enabled).apply()
    _aiServiceEnabled.value = enabled
  }

  fun getGeminiApiKey(): String? {
    if (geminiKeyLoaded) return cachedGeminiKey
    return synchronized(keyLock) {
      if (geminiKeyLoaded) return@synchronized cachedGeminiKey
      val decrypted = decryptSecret(KEY_GEMINI_CIPHER, KEY_GEMINI_IV)
      cachedGeminiKey = decrypted
      geminiKeyLoaded = true
      decrypted
    }
  }

  fun saveGeminiApiKey(
    rawKey: String,
    selectedModelId: String? = null,
    verifiedModel: String? = null,
    discoveredModels: List<String>? = null,
    discoveredModelOptions: List<GeminiModelOption>? = null,
    isVerified: Boolean = false,
  ): Boolean {
    val cleanKey = rawKey.trim()
    if (validateGeminiApiKey(cleanKey) != null) return false
    if (!encryptSecret(KEY_GEMINI_CIPHER, KEY_GEMINI_IV, cleanKey)) return false

    cachedGeminiKey = cleanKey
    geminiKeyLoaded = true

    val editor = prefs.edit()
    if (!selectedModelId.isNullOrBlank()) {
      editor.putString(KEY_GEMINI_SELECTED_MODEL, selectedModelId.trim())
    }
    if (!verifiedModel.isNullOrBlank() && isVerified) {
      editor.putString(KEY_GEMINI_VERIFIED_MODEL, verifiedModel.trim())
    } else if (!isVerified) {
      editor.remove(KEY_GEMINI_VERIFIED_MODEL)
    }
    if (discoveredModelOptions != null) {
      val cleanIds = discoveredModelOptions.map { it.id.trim() }.filter { it.isNotEmpty() }.distinct()
      editor.putString(KEY_GEMINI_DISCOVERED_MODELS, cleanIds.joinToString(","))
      editor.putString(
        KEY_GEMINI_DISCOVERED_OPTIONS,
        GeminiChatClient.serializeModelOptions(discoveredModelOptions),
      )
    } else if (discoveredModels != null) {
      val cleanIds = discoveredModels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
      editor.putString(KEY_GEMINI_DISCOVERED_MODELS, cleanIds.joinToString(","))
      if (cleanIds.isEmpty()) {
        editor.remove(KEY_GEMINI_DISCOVERED_OPTIONS)
      }
    }
    editor.putBoolean(KEY_GEMINI_VERIFIED, isVerified)
    editor.apply()

    _geminiConfig.value = buildGeminiSnapshotFromPrefs(savedKey = cleanKey)
    return true
  }

  fun updateGeminiModelSelection(modelId: String) {
    val clean = modelId.trim().ifEmpty { DEFAULT_GEMINI_MODEL_ID }
    prefs.edit().putString(KEY_GEMINI_SELECTED_MODEL, clean).apply()
    _geminiConfig.value = _geminiConfig.value.copy(selectedModelId = clean)
  }

  fun markGeminiVerified(
    verifiedModel: String,
    discoveredModels: List<String>,
    discoveredModelOptions: List<GeminiModelOption> = emptyList(),
  ) {
    val currentModel = prefs.getString(KEY_GEMINI_SELECTED_MODEL, null)?.trim().orEmpty()
    val effectiveIds =
      if (discoveredModelOptions.isNotEmpty()) {
        discoveredModelOptions.map { it.id.trim() }.filter { it.isNotEmpty() }.distinct()
      } else {
        discoveredModels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
      }
    val updatedSelected =
      if (currentModel.isEmpty() || (effectiveIds.isNotEmpty() && currentModel !in effectiveIds)) {
        verifiedModel
      } else {
        currentModel
      }
    val editor =
      prefs.edit()
        .putString(KEY_GEMINI_VERIFIED_MODEL, verifiedModel)
        .putString(KEY_GEMINI_SELECTED_MODEL, updatedSelected)
        .putString(KEY_GEMINI_DISCOVERED_MODELS, effectiveIds.joinToString(","))
        .putBoolean(KEY_GEMINI_VERIFIED, true)
    if (discoveredModelOptions.isNotEmpty()) {
      editor.putString(
        KEY_GEMINI_DISCOVERED_OPTIONS,
        GeminiChatClient.serializeModelOptions(discoveredModelOptions),
      )
    } else {
      editor.remove(KEY_GEMINI_DISCOVERED_OPTIONS)
    }
    editor.apply()
    _geminiConfig.value = buildGeminiSnapshotFromPrefs(savedKey = getGeminiApiKey())
  }

  fun updateDiscoveredGeminiModels(
    selectedModel: String,
    options: List<GeminiModelOption>,
  ) {
    val cleanIds = options.map { it.id.trim() }.filter { it.isNotEmpty() }.distinct()
    val cleanSelected =
      selectedModel.trim().takeIf { it.isNotEmpty() }
        ?: cleanIds.firstOrNull()
        ?: DEFAULT_GEMINI_MODEL_ID
    prefs.edit()
      .putString(KEY_GEMINI_SELECTED_MODEL, cleanSelected)
      .putString(KEY_GEMINI_DISCOVERED_MODELS, cleanIds.joinToString(","))
      .putString(
        KEY_GEMINI_DISCOVERED_OPTIONS,
        GeminiChatClient.serializeModelOptions(options),
      )
      .apply()
    _geminiConfig.value = buildGeminiSnapshotFromPrefs(savedKey = getGeminiApiKey())
  }

  fun markGeminiUnverified() {
    prefs.edit().putBoolean(KEY_GEMINI_VERIFIED, false).remove(KEY_GEMINI_VERIFIED_MODEL).apply()
    _geminiConfig.value =
      _geminiConfig.value.copy(
        isVerified = false,
        verifiedModel = null,
      )
  }

  fun clearGeminiConfig() {
    cachedGeminiKey = null
    geminiKeyLoaded = true
    prefs.edit()
      .remove(KEY_GEMINI_CIPHER)
      .remove(KEY_GEMINI_IV)
      .remove(KEY_GEMINI_VERIFIED_MODEL)
      .remove(KEY_GEMINI_DISCOVERED_MODELS)
      .remove(KEY_GEMINI_DISCOVERED_OPTIONS)
      .remove(KEY_GEMINI_SELECTED_MODEL)
      .putBoolean(KEY_GEMINI_VERIFIED, false)
      .apply()
    _geminiConfig.value = buildGeminiSnapshotFromPrefs(savedKey = null)
  }

  fun getElevenLabsApiKey(): String? {
    if (elevenLabsKeyLoaded) return cachedElevenLabsKey
    return synchronized(keyLock) {
      if (elevenLabsKeyLoaded) return@synchronized cachedElevenLabsKey
      val decrypted = decryptSecret(KEY_ELEVENLABS_CIPHER, KEY_ELEVENLABS_IV)
      cachedElevenLabsKey = decrypted
      elevenLabsKeyLoaded = true
      decrypted
    }
  }

  fun saveElevenLabsConfig(
    rawKey: String?,
    voiceId: String,
    voiceName: String = "",
    isVerified: Boolean = false,
  ): Boolean {
    val cleanVoiceId = voiceId.trim()
    if (validateVoiceId(cleanVoiceId) != null) return false

    val cleanKey = rawKey?.trim().orEmpty()
    val effectiveKey =
      if (cleanKey.isNotEmpty()) {
        if (validateElevenLabsApiKey(cleanKey) != null) return false
        if (!encryptSecret(KEY_ELEVENLABS_CIPHER, KEY_ELEVENLABS_IV, cleanKey)) return false
        cachedElevenLabsKey = cleanKey
        elevenLabsKeyLoaded = true
        cleanKey
      } else {
        getElevenLabsApiKey()?.takeIf { it.isNotBlank() } ?: return false
      }

    val editor =
      prefs.edit()
        .putString(KEY_ELEVENLABS_VOICE_ID, cleanVoiceId)
        .putString(KEY_ELEVENLABS_VOICE_NAME, voiceName.trim())
        .putBoolean(KEY_ELEVENLABS_VERIFIED, isVerified)
    if (isVerified) {
      editor.putString(KEY_ELEVENLABS_VERIFIED_VOICE_ID, cleanVoiceId)
    } else {
      editor.remove(KEY_ELEVENLABS_VERIFIED_VOICE_ID)
    }
    editor.apply()
    _elevenLabsConfig.value = buildElevenLabsSnapshotFromPrefs(savedKey = effectiveKey)
    return true
  }

  fun markElevenLabsVerified(voiceId: String, voiceName: String = "") {
    val cleanVoice = voiceId.trim()
    prefs.edit()
      .putString(KEY_ELEVENLABS_VOICE_ID, cleanVoice)
      .putString(KEY_ELEVENLABS_VERIFIED_VOICE_ID, cleanVoice)
      .apply {
        if (voiceName.isNotBlank()) {
          putString(KEY_ELEVENLABS_VOICE_NAME, voiceName.trim())
        }
      }
      .putBoolean(KEY_ELEVENLABS_VERIFIED, true)
      .apply()
    _elevenLabsConfig.value = buildElevenLabsSnapshotFromPrefs(savedKey = getElevenLabsApiKey())
  }

  fun markElevenLabsUnverified() {
    prefs.edit()
      .putBoolean(KEY_ELEVENLABS_VERIFIED, false)
      .remove(KEY_ELEVENLABS_VERIFIED_VOICE_ID)
      .apply()
    _elevenLabsConfig.value = _elevenLabsConfig.value.copy(isVerified = false)
  }

  fun clearElevenLabsConfig() {
    cachedElevenLabsKey = null
    elevenLabsKeyLoaded = true
    prefs.edit()
      .remove(KEY_ELEVENLABS_CIPHER)
      .remove(KEY_ELEVENLABS_IV)
      .remove(KEY_ELEVENLABS_VOICE_ID)
      .remove(KEY_ELEVENLABS_VOICE_NAME)
      .remove(KEY_ELEVENLABS_VERIFIED_VOICE_ID)
      .putBoolean(KEY_ELEVENLABS_VERIFIED, false)
      .apply()
    _elevenLabsConfig.value = buildElevenLabsSnapshotFromPrefs(savedKey = null)
  }

  private fun loadGeminiSnapshot(): GeminiConfigSnapshot {
    val savedKey = getGeminiApiKey()
    return buildGeminiSnapshotFromPrefs(savedKey)
  }

  private fun buildGeminiSnapshotFromPrefs(savedKey: String?): GeminiConfigSnapshot {
    val optionsJson = prefs.getString(KEY_GEMINI_DISCOVERED_OPTIONS, "").orEmpty()
    val parsedOptions = GeminiChatClient.deserializeModelOptions(optionsJson)
    val discovered =
      if (parsedOptions.isNotEmpty()) {
        parsedOptions.map { it.id }
      } else {
        prefs.getString(KEY_GEMINI_DISCOVERED_MODELS, "")
          .orEmpty()
          .split(',')
          .map { it.trim() }
          .filter { it.isNotEmpty() }
          .distinct()
      }
    val selected =
      prefs.getString(KEY_GEMINI_SELECTED_MODEL, null)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: discovered.firstOrNull()
        ?: DEFAULT_GEMINI_MODEL_ID
    val verifiedModel =
      prefs.getString(KEY_GEMINI_VERIFIED_MODEL, null)?.trim()?.ifEmpty { null }
    val verified = prefs.getBoolean(KEY_GEMINI_VERIFIED, false)
    return GeminiConfigSnapshot(
      hasKey = !savedKey.isNullOrBlank(),
      maskedKey = savedKey?.let(::maskSecret).orEmpty(),
      selectedModelId = selected,
      verifiedModel = verifiedModel,
      discoveredModels = discovered,
      discoveredModelOptions = parsedOptions,
      isVerified = !savedKey.isNullOrBlank() && verified,
    )
  }

  private fun loadElevenLabsSnapshot(): ElevenLabsConfigSnapshot {
    val savedKey = getElevenLabsApiKey()
    return buildElevenLabsSnapshotFromPrefs(savedKey)
  }

  private fun buildElevenLabsSnapshotFromPrefs(savedKey: String?): ElevenLabsConfigSnapshot {
    val voiceId = prefs.getString(KEY_ELEVENLABS_VOICE_ID, "").orEmpty().trim()
    val verifiedVoiceId = prefs.getString(KEY_ELEVENLABS_VERIFIED_VOICE_ID, "").orEmpty().trim()
    val voiceName = prefs.getString(KEY_ELEVENLABS_VOICE_NAME, "").orEmpty().trim()
    val verified =
      prefs.getBoolean(KEY_ELEVENLABS_VERIFIED, false) &&
        (verifiedVoiceId.isEmpty() || verifiedVoiceId == voiceId)
    return ElevenLabsConfigSnapshot(
      hasKey = !savedKey.isNullOrBlank(),
      maskedKey = savedKey?.let(::maskSecret).orEmpty(),
      voiceId = voiceId,
      voiceName = voiceName,
      isVerified = !savedKey.isNullOrBlank() && voiceId.isNotBlank() && verified,
    )
  }

  private fun encryptSecret(cipherPrefKey: String, ivPrefKey: String, plaintext: String): Boolean {
    return try {
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
      val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
      val iv = cipher.iv
      prefs.edit()
        .putString(cipherPrefKey, encodeHex(ciphertext))
        .putString(ivPrefKey, encodeHex(iv))
        .apply()
      true
    } catch (e: Exception) {
      Log.e(TAG, "Failed to encrypt API key", e)
      false
    }
  }

  private fun decryptSecret(cipherPrefKey: String, ivPrefKey: String): String? {
    val cipherHex = prefs.getString(cipherPrefKey, null) ?: return null
    val ivHex = prefs.getString(ivPrefKey, null) ?: return null
    return try {
      val cipherBytes = decodeHex(cipherHex)
      val ivBytes = decodeHex(ivHex)
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, ivBytes))
      val plainBytes = cipher.doFinal(cipherBytes)
      String(plainBytes, StandardCharsets.UTF_8).trim().ifEmpty { null }
    } catch (e: AEADBadTagException) {
      Log.w(TAG, "Stored key cipher could not be verified; clearing stale entry", e)
      prefs.edit().remove(cipherPrefKey).remove(ivPrefKey).apply()
      null
    } catch (e: Exception) {
      Log.e(TAG, "Failed to decrypt API key", e)
      null
    }
  }

  private fun getOrCreateSecretKey(): SecretKey {
    cachedSecretKey?.let { return it }
    return synchronized(keyLock) {
      cachedSecretKey?.let { return@synchronized it }
      val resolved =
        runCatching {
          val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
          val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
          if (existing != null) return@runCatching existing

          val generator =
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
          val spec =
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
              )
              .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
              .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
              .setKeySize(256)
              .build()
          generator.init(spec)
          generator.generateKey()
        }.getOrElse { err ->
          Log.w(TAG, "AndroidKeyStore unavailable; using app-scoped key fallback", err)
          val seed = "${appContext.packageName}:$KEY_ALIAS".toByteArray(StandardCharsets.UTF_8)
          val digest = MessageDigest.getInstance("SHA-256").digest(seed)
          SecretKeySpec(digest, "AES")
        }
      cachedSecretKey = resolved
      resolved
    }
  }

  companion object {
    private val VOICE_ID_REGEX = Regex("^[A-Za-z0-9_-]{8,64}$")

    fun validateGeminiApiKey(rawKey: String): String? {
      val trimmed = rawKey.trim()
      if (trimmed.isEmpty()) return "Please enter your Google Gemini API key."
      if (trimmed.any { it.isWhitespace() }) {
        return "Gemini API key cannot contain spaces or line breaks."
      }
      if (trimmed.length < 20) {
        return "This Gemini API key looks too short. Paste the full key from Google AI Studio."
      }
      return null
    }

    fun validateElevenLabsApiKey(rawKey: String): String? {
      val trimmed = rawKey.trim()
      if (trimmed.isEmpty()) return "Please enter your ElevenLabs API key."
      if (trimmed.any { it.isWhitespace() }) {
        return "ElevenLabs API key cannot contain spaces or line breaks."
      }
      if (trimmed.length < 16) {
        return "This ElevenLabs API key looks too short. Paste your full ElevenLabs key."
      }
      return null
    }

    fun validateVoiceId(rawVoiceId: String): String? {
      val trimmed = rawVoiceId.trim()
      if (trimmed.isEmpty()) return "Please enter or select an ElevenLabs Voice ID."
      if (!VOICE_ID_REGEX.matches(trimmed)) {
        return "Voice ID must be 8–64 letters, numbers, hyphens, or underscores."
      }
      return null
    }

    fun maskSecret(rawKey: String): String {
      val trimmed = rawKey.trim()
      if (trimmed.length <= 8) return "••••••••"
      return "${trimmed.take(4)}••••••••${trimmed.takeLast(4)}"
    }

    internal fun encodeHex(bytes: ByteArray): String {
      val chars = CharArray(bytes.size * 2)
      val digits = "0123456789abcdef"
      for (i in bytes.indices) {
        val v = bytes[i].toInt() and 0xFF
        chars[i * 2] = digits[v ushr 4]
        chars[i * 2 + 1] = digits[v and 0x0F]
      }
      return String(chars)
    }

    internal fun decodeHex(hex: String): ByteArray {
      require(hex.length % 2 == 0) { "Invalid hex length" }
      val result = ByteArray(hex.length / 2)
      for (i in result.indices) {
        val hi = hex[i * 2].digitToInt(16)
        val lo = hex[i * 2 + 1].digitToInt(16)
        result[i] = ((hi shl 4) or lo).toByte()
      }
      return result
    }
  }
}
