package com.music.echo.profiles

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class SaltedHash(val salt: String, val hash: String, val rounds: Int)

@Immutable
data class EchoProfile(
  val id: String,
  val name: String,
  val avatarPath: String? = null,
  val cardNumber: String,
  val createdAt: Long,
  val passcode: SaltedHash? = null,
  val question: String? = null,
  val answer: SaltedHash? = null,
  val primary: Boolean = false,
  val failedTries: Int = 0,
  val lockedUntil: Long = 0L,
) {
  val hasPasscode: Boolean
    get() = passcode != null

  val hasBackupQuestion: Boolean
    get() = !question.isNullOrBlank() && answer != null
}

/**
 * Multi-profile registry stored in app-private storage (`filesDir/profiles/registry.json`).
 * Supports creating/switching profiles, custom avatars, and per-profile 6-digit PIN locks.
 */
object EchoProfiles {
  private const val FOLDER_NAME = "profiles"
  private const val REGISTRY_NAME = "registry.json"

  private val _profiles = MutableStateFlow<List<EchoProfile>>(emptyList())
  val profiles: StateFlow<List<EchoProfile>> = _profiles.asStateFlow()

  private val _activeId = MutableStateFlow("")
  val activeId: StateFlow<String> = _activeId.asStateFlow()

  private val _sessionUnlocked = MutableStateFlow(true)
  val sessionUnlocked: StateFlow<Boolean> = _sessionUnlocked.asStateFlow()

  @Volatile private var loaded = false

  fun root(context: Context): File = File(context.applicationContext.filesDir, FOLDER_NAME)

  fun load(context: Context) {
    if (loaded) return
    synchronized(this) {
      if (loaded) return
      val file = File(root(context), REGISTRY_NAME)
      if (!file.exists()) {
        val defaultProfile =
          EchoProfile(
            id = "primary",
            name = "Primary",
            cardNumber = generateCardNumber(),
            createdAt = System.currentTimeMillis(),
            primary = true,
          )
        _profiles.value = listOf(defaultProfile)
        _activeId.value = defaultProfile.id
        _sessionUnlocked.value = true
        saveLocked(context)
        loaded = true
        return
      }
      runCatching {
        val json = JSONObject(file.readText())
        val active = json.optString("activeId", "primary")
        val arr = json.optJSONArray("profiles") ?: JSONArray()
        val list = buildList {
          for (i in 0 until arr.length()) {
            parseProfile(arr.optJSONObject(i))?.let(::add)
          }
        }
        val safeList =
          list.ifEmpty {
            listOf(
              EchoProfile(
                id = "primary",
                name = "Primary",
                cardNumber = generateCardNumber(),
                createdAt = System.currentTimeMillis(),
                primary = true,
              ),
            )
          }
        val resolvedActive =
          safeList.firstOrNull { it.id == active } ?: safeList.first()
        _profiles.value = safeList
        _activeId.value = resolvedActive.id
        _sessionUnlocked.value = !resolvedActive.hasPasscode
      }
      loaded = true
    }
  }

  fun activeProfile(context: Context): EchoProfile? {
    load(context)
    return _profiles.value.firstOrNull { it.id == _activeId.value } ?: _profiles.value.firstOrNull()
  }

  fun byId(id: String): EchoProfile? = _profiles.value.firstOrNull { it.id == id }

  fun markSessionUnlocked() {
    _sessionUnlocked.value = true
  }

  fun lockSessionIfProtected(context: Context) {
    val active = activeProfile(context)
    if (active?.hasPasscode == true) {
      _sessionUnlocked.value = false
    }
  }

  fun createProfile(
    context: Context,
    name: String,
    passcode: SaltedHash? = null,
    question: String? = null,
    answer: SaltedHash? = null,
  ): EchoProfile {
    load(context)
    val cleanName = name.trim().ifBlank { "Listener" }
    val profile =
      EchoProfile(
        id = UUID.randomUUID().toString().take(8),
        name = cleanName,
        cardNumber = generateCardNumber(),
        createdAt = System.currentTimeMillis(),
        passcode = passcode,
        question = question?.trim()?.ifBlank { null },
        answer = answer,
        primary = false,
      )
    synchronized(this) {
      _profiles.value = _profiles.value + profile
      saveLocked(context)
    }
    return profile
  }

  fun switchTo(context: Context, id: String) {
    load(context)
    synchronized(this) {
      if (_profiles.value.any { it.id == id }) {
        _activeId.value = id
        _sessionUnlocked.value = true
        saveLocked(context)
      }
    }
  }

  fun update(context: Context, id: String, transform: (EchoProfile) -> EchoProfile) {
    load(context)
    synchronized(this) {
      _profiles.value = _profiles.value.map { if (it.id == id) transform(it) else it }
      saveLocked(context)
    }
  }

  fun deleteProfile(context: Context, id: String) {
    load(context)
    synchronized(this) {
      val target = _profiles.value.firstOrNull { it.id == id } ?: return
      if (target.primary || _profiles.value.size <= 1) return
      target.avatarPath?.let { runCatching { File(it).delete() } }
      val remaining = _profiles.value.filterNot { it.id == id }
      _profiles.value = remaining
      if (_activeId.value == id) {
        _activeId.value = remaining.first().id
        _sessionUnlocked.value = !remaining.first().hasPasscode
      }
      saveLocked(context)
    }
  }

  suspend fun saveAvatar(context: Context, id: String, uri: Uri): String? =
    withContext(Dispatchers.IO) {
      runCatching {
        val dir = File(root(context), "avatars").apply { mkdirs() }
        dir.listFiles()?.filter { it.name.startsWith("$id-") }?.forEach { it.delete() }
        val dest = File(dir, "$id-${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
          FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: return@withContext null
        dest.absolutePath
      }.getOrNull()
    }

  private fun saveLocked(context: Context) {
    val dir = root(context).apply { mkdirs() }
    val file = File(dir, REGISTRY_NAME)
    val rootObj = JSONObject()
    rootObj.put("activeId", _activeId.value)
    val arr = JSONArray()
    _profiles.value.forEach { arr.put(serializeProfile(it)) }
    rootObj.put("profiles", arr)
    file.writeText(rootObj.toString(2))
  }

  private fun generateCardNumber(): String {
    val suffix = (1000..9999).random()
    return "ECHO-$suffix"
  }

  private fun serializeProfile(p: EchoProfile): JSONObject =
    JSONObject().apply {
      put("id", p.id)
      put("name", p.name)
      put("avatarPath", p.avatarPath)
      put("cardNumber", p.cardNumber)
      put("createdAt", p.createdAt)
      put("primary", p.primary)
      put("failedTries", p.failedTries)
      put("lockedUntil", p.lockedUntil)
      put("question", p.question)
      p.passcode?.let { put("passcode", serializeHash(it)) }
      p.answer?.let { put("answer", serializeHash(it)) }
    }

  private fun parseProfile(obj: JSONObject?): EchoProfile? {
    obj ?: return null
    val id = obj.optString("id").ifBlank { return null }
    return EchoProfile(
      id = id,
      name = obj.optString("name", "Listener"),
      avatarPath = obj.optString("avatarPath").ifBlank { null },
      cardNumber = obj.optString("cardNumber", generateCardNumber()),
      createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
      passcode = parseHash(obj.optJSONObject("passcode")),
      question = obj.optString("question").ifBlank { null },
      answer = parseHash(obj.optJSONObject("answer")),
      primary = obj.optBoolean("primary", false),
      failedTries = obj.optInt("failedTries", 0),
      lockedUntil = obj.optLong("lockedUntil", 0L),
    )
  }

  private fun serializeHash(h: SaltedHash): JSONObject =
    JSONObject().apply {
      put("salt", h.salt)
      put("hash", h.hash)
      put("rounds", h.rounds)
    }

  private fun parseHash(obj: JSONObject?): SaltedHash? {
    obj ?: return null
    val salt = obj.optString("salt").ifBlank { return null }
    val hash = obj.optString("hash").ifBlank { return null }
    val rounds = obj.optInt("rounds", 120_000)
    return SaltedHash(salt, hash, rounds)
  }
}
