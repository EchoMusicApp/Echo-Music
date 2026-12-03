package echo.music.iad1tya.lansync

import java.io.ByteArrayInputStream
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EchoConnectTlsTest {
  @Test
  fun pairingCardRoundTripsADeviceIdAndDerFingerprint() {
    val encoded = "echoconnect-v2:desktop-a_1:$FINGERPRINT"
    val card = requireNotNull(EchoConnectPairingCard.parse(" $encoded\n"))
    assertEquals("desktop-a_1", card.deviceId)
    assertEquals(FINGERPRINT, card.fingerprint)
    assertEquals(encoded, card.encode())
  }

  @Test
  fun rejectsLegacyOrMalformedPairingCards() {
    val invalid =
      listOf(
        "123456",
        "echoconnect-v1:desktop:$FINGERPRINT",
        "echoconnect-v2::$FINGERPRINT",
        "echoconnect-v2:desktöp:$FINGERPRINT",
        "echoconnect-v2:${"a".repeat(65)}:$FINGERPRINT",
        "echoconnect-v2:desktop:${FINGERPRINT.uppercase()}",
        "echoconnect-v2:desktop:${FINGERPRINT.dropLast(1)}",
        "echoconnect-v2:desktop:$FINGERPRINT:extra",
      )
    invalid.forEach { assertNull(EchoConnectPairingCard.parse(it)) }
  }

  @Test
  fun bothTlsRolesRequireTheCurrentExactLeafPin() {
    var pin: String? = FINGERPRINT
    val trust = EchoConnectTrustManager { pin }
    val leaf =
      CertificateFactory.getInstance("X.509")
        .generateCertificate(ByteArrayInputStream(Base64.getDecoder().decode(PEER_CERT_DER)))
        as X509Certificate
    val chain = arrayOf(leaf)

    assertTrue(trust.matches(leaf))
    trust.checkClientTrusted(chain, "EC")
    trust.checkServerTrusted(chain, "EC")
    assertEquals(listOf(leaf), trust.checkServerTrusted(chain, "EC", "127.0.0.1"))
    assertThrows(CertificateException::class.java) { trust.checkClientTrusted(emptyArray(), "EC") }

    pin = "0".repeat(64)
    assertFalse(trust.matches(leaf))
    assertThrows(CertificateException::class.java) { trust.checkServerTrusted(chain, "EC") }

    pin = null
    assertThrows(CertificateException::class.java) { trust.checkClientTrusted(chain, "EC") }
  }

  private companion object {
    const val FINGERPRINT = "61119c6907e5e08940e8dfd1befeb809f8cbb94dc8bfd1088ccc98081da1e763"
    // Public certificate only. The synthetic key was discarded after generation.
    const val PEER_CERT_DER =
      "MIIBNzCB3qADAgECAghse+x4Um79fjAKBggqhkjOPQQDAjAhMR8wHQYDVQQDExZFY2hvIENvbm5lY3QgVGVzdCBQZWVy" +
        "MCAXDTIwMDEwMTAwMDAwMFoYDzIxMDAwMTAxMDAwMDAwWjAhMR8wHQYDVQQDExZFY2hvIENvbm5lY3QgVGVzdCBQ" +
        "ZWVyMFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEroIcD0WY7s7OnpUnIiYpYhQBFOQX5Ca03jHD0e9LHUFMHObD" +
        "FsKUDTKuN6l9tn1nFPSGg2h5+0lrHG+eonEtmTAKBggqhkjOPQQDAgNIADBFAiAr7MF3lkD2B+BnYgy59LyvzeC2" +
        "b74o+S51molGwSLdnQIhANDejUReROJVZvExDmv1sBaxojhVu0ZUGYFzyc8IgI7g"
  }
}
