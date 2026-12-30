package echo.music.iad1tya.lansync

import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanSyncSecurityTest {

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
  fun encryptDecryptSyncBundle_roundTripsAndHidesCookie() {
    val bundle =
      JSONObject()
        .put("senderId", "android-1")
        .put("senderName", "Pixel")
        .put(
          "googleAccount",
          JSONObject().put("cookie", "SAPISID=secret-cookie").put("email", "user@example.com"),
        )

    val env = LanSyncManager.encryptSyncBundle("pair-token-123", bundle)
    assertEquals(LanSyncManager.SYNC_ENC_VERSION, env.getString("enc"))
    assertFalse(env.toString().contains("SAPISID=secret-cookie"))

    val decrypted = LanSyncManager.decryptSyncBundle("pair-token-123", env)
    assertEquals("android-1", decrypted.getString("senderId"))
    assertEquals("SAPISID=secret-cookie", decrypted.getJSONObject("googleAccount").getString("cookie"))
  }

  @Test(expected = Exception::class)
  fun encryptSyncBundle_rejectsEmptyToken() {
    LanSyncManager.encryptSyncBundle("", JSONObject().put("senderId", "a"))
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsEmptyToken() {
    val env = LanSyncManager.encryptSyncBundle("tok", JSONObject().put("senderId", "a"))
    LanSyncManager.decryptSyncBundle("", env)
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsWrongToken() {
    val env = LanSyncManager.encryptSyncBundle("tok-1", JSONObject().put("senderId", "a"))
    LanSyncManager.decryptSyncBundle("tok-2", env)
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsWrongVersion() {
    val env = LanSyncManager.encryptSyncBundle("tok-1", JSONObject().put("senderId", "a"))
    env.put("enc", "plaintext")
    LanSyncManager.decryptSyncBundle("tok-1", env)
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsInvalidNonceLength() {
    val env = LanSyncManager.encryptSyncBundle("tok-1", JSONObject().put("senderId", "a"))
    env.put("nonce", Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3)))
    LanSyncManager.decryptSyncBundle("tok-1", env)
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsInvalidBase64() {
    val env = LanSyncManager.encryptSyncBundle("tok-1", JSONObject().put("senderId", "a"))
    env.put("ciphertext", "!!!not-base64!!!")
    LanSyncManager.decryptSyncBundle("tok-1", env)
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsTamperedCiphertext() {
    val env = LanSyncManager.encryptSyncBundle("tok-1", JSONObject().put("senderId", "a"))
    val raw = Base64.getDecoder().decode(env.getString("ciphertext"))
    raw[0] = (raw[0].toInt() xor 0xFF).toByte()
    env.put("ciphertext", Base64.getEncoder().encodeToString(raw))
    LanSyncManager.decryptSyncBundle("tok-1", env)
  }

  @Test(expected = Exception::class)
  fun decryptSyncBundle_rejectsTamperedNonce() {
    val env = LanSyncManager.encryptSyncBundle("tok-1", JSONObject().put("senderId", "a"))
    val raw = Base64.getDecoder().decode(env.getString("nonce"))
    raw[0] = (raw[0].toInt() xor 0xFF).toByte()
    env.put("nonce", Base64.getEncoder().encodeToString(raw))
    LanSyncManager.decryptSyncBundle("tok-1", env)
  }
}
