package echo.music.iad1tya.lansync

import java.security.SecureRandom
import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanSyncSecurityTest {

  private fun randomSyncKey(): String {
    val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
    return bytes.joinToString("") { "%02x".format(it) }
  }

  @Test
  fun pairTokenValidation_rejectsEmptyMismatchAndAllowsExactMatch() {
    assertFalse(LanSyncManager.isPairTokenValid(null, null))
    assertFalse(LanSyncManager.isPairTokenValid("", ""))
    assertFalse(LanSyncManager.isPairTokenValid("", "token"))
    assertFalse(LanSyncManager.isPairTokenValid("token", ""))
    assertFalse(LanSyncManager.isPairTokenValid("token", "   "))
    assertFalse(LanSyncManager.isPairTokenValid("secret-token", "wrong-token"))
    assertFalse(LanSyncManager.isPairTokenValid("secret-token", "secret-toke"))
    assertTrue(LanSyncManager.isPairTokenValid("secret-token", "secret-token"))
    assertTrue(LanSyncManager.isPairTokenValid(" secret-token ", " secret-token "))
  }

  @Test
  fun legacySavedPairingsWithoutSyncKeyAreInvalidated() {
    assertTrue(LanSyncManager.needsPairingReset("desktop-1", "legacy-token", null))
    assertTrue(LanSyncManager.needsPairingReset("desktop-1", null, randomSyncKey()))
    assertTrue(LanSyncManager.needsPairingReset(null, "orphan-token", randomSyncKey()))
    assertFalse(LanSyncManager.needsPairingReset("desktop-1", "pair-token", randomSyncKey()))
    assertFalse(LanSyncManager.needsPairingReset(null, null, null))
  }

  @Test
  fun unpairTokenIsOnlySentToTheCurrentlyPairedPeer() {
    assertTrue(LanSyncManager.canSendUnpairToken("desktop-1", "desktop-1", "saved-token"))
    assertFalse(LanSyncManager.canSendUnpairToken("desktop-1", "other-peer", "saved-token"))
    assertFalse(LanSyncManager.canSendUnpairToken(null, "other-peer", "saved-token"))
    assertFalse(LanSyncManager.canSendUnpairToken("desktop-1", "desktop-1", ""))
  }

  @Test
  fun ecdhKeyExchange_derivesMatchingSyncKey() {
    val (cPriv, cPub) = LanSyncManager.generateEcdhKeyPair()
    val (sPriv, sPub) = LanSyncManager.generateEcdhKeyPair()
    val token = "0123456789abcdef0123456789abcdef"
    val cKey = LanSyncManager.deriveSyncKey(cPriv, sPub, token)
    val sKey = LanSyncManager.deriveSyncKey(sPriv, cPub, token)
    assertEquals(64, cKey.length)
    assertEquals(cKey, sKey)
  }

  @Test
  fun encryptDecryptSyncBundle_roundTripsAndHidesCookie() {
    val syncKey = randomSyncKey()
    val bundle =
      JSONObject()
        .put("senderId", "android-1")
        .put("senderName", "Pixel")
        .put(
          "googleAccount",
          JSONObject().put("cookie", "SAPISID=secret-cookie").put("email", "user@example.com"),
        )

    val env = LanSyncManager.encryptSyncBundle(syncKey, bundle)
    assertEquals(LanSyncManager.SYNC_ENC_VERSION, env.getString("enc"))
    assertFalse(env.toString().contains("SAPISID=secret-cookie"))

    val decrypted = LanSyncManager.decryptSyncBundle(syncKey, env)
    assertEquals("android-1", decrypted.getString("senderId"))
    assertEquals("SAPISID=secret-cookie", decrypted.getJSONObject("googleAccount").getString("cookie"))
  }

  @Test(expected = Exception::class)
  fun encryptSyncBundle_rejectsEmptyKey() {
    LanSyncManager.encryptSyncBundle("", JSONObject().put("senderId", "a"))
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsEmptyKey() {
    val env = LanSyncManager.encryptSyncBundle(randomSyncKey(), JSONObject().put("senderId", "a"))
    LanSyncManager.decryptSyncBundle("", env)
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsWrongKey() {
    val env = LanSyncManager.encryptSyncBundle(randomSyncKey(), JSONObject().put("senderId", "a"))
    LanSyncManager.decryptSyncBundle(randomSyncKey(), env)
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsWrongVersion() {
    val key = randomSyncKey()
    val env = LanSyncManager.encryptSyncBundle(key, JSONObject().put("senderId", "a"))
    env.put("enc", "plaintext")
    LanSyncManager.decryptSyncBundle(key, env)
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsInvalidNonceLength() {
    val key = randomSyncKey()
    val env = LanSyncManager.encryptSyncBundle(key, JSONObject().put("senderId", "a"))
    env.put("nonce", Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3)))
    LanSyncManager.decryptSyncBundle(key, env)
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsInvalidBase64() {
    val key = randomSyncKey()
    val env = LanSyncManager.encryptSyncBundle(key, JSONObject().put("senderId", "a"))
    env.put("ciphertext", "!!!not-base64!!!")
    LanSyncManager.decryptSyncBundle(key, env)
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsTamperedCiphertext() {
    val key = randomSyncKey()
    val env = LanSyncManager.encryptSyncBundle(key, JSONObject().put("senderId", "a"))
    val raw = Base64.getDecoder().decode(env.getString("ciphertext"))
    raw[0] = (raw[0].toInt() xor 0xFF).toByte()
    env.put("ciphertext", Base64.getEncoder().encodeToString(raw))
    LanSyncManager.decryptSyncBundle(key, env)
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsTamperedNonce() {
    val key = randomSyncKey()
    val env = LanSyncManager.encryptSyncBundle(key, JSONObject().put("senderId", "a"))
    val raw = Base64.getDecoder().decode(env.getString("nonce"))
    raw[0] = (raw[0].toInt() xor 0xFF).toByte()
    env.put("nonce", Base64.getEncoder().encodeToString(raw))
    LanSyncManager.decryptSyncBundle(key, env)
  }
}
