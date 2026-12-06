package com.music.echo.profiles

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface LockCheck {
  data object Right : LockCheck

  data class Wrong(val triesLeft: Int) : LockCheck

  data class Waiting(val untilMillis: Long) : LockCheck
}

/**
 * Passcode and backup-answer verification using PBKDF2-HMAC-SHA256 salted hashes with exponential
 * lockout after repeated failed attempts.
 */
object ProfileLock {
  const val PASSCODE_LENGTH = 6
  private const val ROUNDS = 120_000
  private const val FREE_TRIES = 5
  private const val FIRST_WAIT_MS = 30_000L
  private const val LONGEST_WAIT_MS = 15 * 60_000L

  suspend fun hash(secret: String): SaltedHash =
    withContext(Dispatchers.Default) {
      val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
      SaltedHash(encode(salt), encode(pbkdf2(secret, salt, ROUNDS)), ROUNDS)
    }

  fun normalizeAnswer(answer: String): String =
    answer.trim().lowercase().replace(Regex("\\s+"), " ")

  suspend fun checkPasscode(context: Context, id: String, passcode: String): LockCheck =
    check(context, id, passcode) { it.passcode }

  suspend fun checkAnswer(context: Context, id: String, answer: String): LockCheck =
    check(context, id, normalizeAnswer(answer)) { it.answer }

  private suspend fun check(
    context: Context,
    id: String,
    secret: String,
    stored: (EchoProfile) -> SaltedHash?,
  ): LockCheck {
    val profile = EchoProfiles.byId(id) ?: return LockCheck.Wrong(0)
    val now = System.currentTimeMillis()
    if (profile.lockedUntil > now) return LockCheck.Waiting(profile.lockedUntil)
    val expected = stored(profile) ?: return LockCheck.Right
    val right = withContext(Dispatchers.Default) { matches(secret, expected) }
    if (right) {
      if (profile.failedTries != 0 || profile.lockedUntil != 0L) {
        EchoProfiles.update(context, id) { it.copy(failedTries = 0, lockedUntil = 0L) }
      }
      return LockCheck.Right
    }
    val tries = profile.failedTries + 1
    val over = tries - FREE_TRIES
    if (over < 0) {
      EchoProfiles.update(context, id) { it.copy(failedTries = tries) }
      return LockCheck.Wrong(FREE_TRIES - tries)
    }
    val wait = (FIRST_WAIT_MS shl over.coerceAtMost(5)).coerceAtMost(LONGEST_WAIT_MS)
    val until = now + wait
    EchoProfiles.update(context, id) { it.copy(failedTries = tries, lockedUntil = until) }
    return LockCheck.Waiting(until)
  }

  private fun matches(secret: String, expected: SaltedHash): Boolean {
    val salt = decode(expected.salt) ?: return false
    val want = decode(expected.hash) ?: return false
    return MessageDigest.isEqual(pbkdf2(secret, salt, expected.rounds), want)
  }

  private fun pbkdf2(secret: String, salt: ByteArray, rounds: Int): ByteArray {
    val spec = PBEKeySpec(secret.toCharArray(), salt, rounds, 256)
    return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
  }

  private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

  private fun decode(raw: String): ByteArray? =
    try {
      Base64.decode(raw, Base64.DEFAULT)
    } catch (_: Exception) {
      null
    }
}
