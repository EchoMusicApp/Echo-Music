package echo.music.iad1tya.lansync

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.annotation.Keep
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSession
import javax.net.ssl.X509KeyManager
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.TlsVersion

private const val CARD_VERSION = "echoconnect-v2"
private const val KEYSTORE = "AndroidKeyStore"
private const val IDENTITY_ALIAS = "echo_connect_identity_v2"
private val deviceIdFormat = Regex("[A-Za-z0-9_-]{1,64}")
private val fingerprintFormat = Regex("[a-f0-9]{64}")

internal class EchoConnectPairingCard
private constructor(
  val deviceId: String,
  val fingerprint: String,
) {
  fun encode(): String = "$CARD_VERSION:$deviceId:$fingerprint"

  companion object {
    fun create(deviceId: String, fingerprint: String): EchoConnectPairingCard? =
      if (deviceIdFormat.matches(deviceId) && fingerprintFormat.matches(fingerprint)) {
        EchoConnectPairingCard(deviceId, fingerprint)
      } else {
        null
      }

    fun parse(value: String): EchoConnectPairingCard? {
      val parts = value.trim().split(':', limit = 4)
      return if (parts.size == 3 && parts[0] == CARD_VERSION) create(parts[1], parts[2]) else null
    }
  }
}

internal class EchoConnectTls(private val peerFingerprint: () -> String?) {
  private val identity by lazy { loadIdentity() }
  val fingerprint: String by lazy { identity.certificate.fingerprint() }

  private val trustManager = EchoConnectTrustManager(peerFingerprint)
  private val context by lazy {
    SSLContext.getInstance("TLS").apply {
      init(arrayOf(identity), arrayOf(trustManager), null)
    }
  }

  fun serverSocket(port: Int): SSLServerSocket {
    val socket = context.serverSocketFactory.createServerSocket() as SSLServerSocket
    try {
      socket.enabledProtocols =
        socket.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
      socket.needClientAuth = true
      socket.bind(InetSocketAddress(port))
      return socket
    } catch (e: Exception) {
      socket.close()
      throw e
    }
  }

  fun createClient(builder: OkHttpClient.Builder = OkHttpClient.Builder()): OkHttpClient =
    builder
      .sslSocketFactory(context.socketFactory, trustManager)
      .hostnameVerifier { _, session -> isPairedPeer(session) }
      .connectionSpecs(
        listOf(
          ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
            .tlsVersions(TlsVersion.TLS_1_3, TlsVersion.TLS_1_2)
            .build(),
        ),
      )
      .protocols(listOf(Protocol.HTTP_1_1))
      .proxy(Proxy.NO_PROXY)
      .followRedirects(false)
      .followSslRedirects(false)
      .retryOnConnectionFailure(false)
      .addNetworkInterceptor { chain ->
        // A pooled connection may outlive the pairing that authorized its handshake.
        val leaf =
          chain.connection()?.handshake()?.peerCertificates?.firstOrNull() as? X509Certificate
        if (!trustManager.matches(leaf))
          throw SSLPeerUnverifiedException("Echo Connect peer changed")
        if (chain.request().tag(PeerRequestDelivery::class.java)?.beginWrite() == false) {
          throw IOException("Echo Connect request cancelled before sending")
        }
        chain.proceed(chain.request())
      }
      .build()

  fun isPairedPeer(session: SSLSession): Boolean = trustManager.matches(session.peerLeaf())

  fun isPairedPeer(session: SSLSession, fingerprint: String): Boolean =
    matchesFingerprint(session.peerLeaf(), fingerprint)

  private fun SSLSession.peerLeaf(): X509Certificate? =
    try {
      peerCertificates.firstOrNull() as? X509Certificate
    } catch (_: SSLPeerUnverifiedException) {
      null
    }

  private fun loadIdentity(): DeviceKeyManager {
    val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    if (!keyStore.containsAlias(IDENTITY_ALIAS)) {
      KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE)
        .apply {
          initialize(
            KeyGenParameterSpec.Builder(IDENTITY_ALIAS, KeyProperties.PURPOSE_SIGN)
              .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
              .setDigests(
                KeyProperties.DIGEST_NONE,
                KeyProperties.DIGEST_SHA256,
                KeyProperties.DIGEST_SHA384,
                KeyProperties.DIGEST_SHA512,
              )
              .setCertificateSubject(X500Principal("CN=Echo Connect"))
              .build(),
          )
        }
        .generateKeyPair()
    }
    val key = keyStore.getKey(IDENTITY_ALIAS, null) as PrivateKey
    val certificate = keyStore.getCertificate(IDENTITY_ALIAS) as X509Certificate
    return DeviceKeyManager(key, certificate)
  }
}

@Keep // Android's OkHttp chain cleaner calls the hostname-aware overload by reflection.
internal class EchoConnectTrustManager(private val peerFingerprint: () -> String?) :
  X509TrustManager {
  fun matches(leaf: X509Certificate?): Boolean = matchesFingerprint(leaf, peerFingerprint())

  override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
    checkPin(chain)
  }

  override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
    checkPin(chain)
  }

  @Suppress("UNUSED_PARAMETER")
  @Throws(CertificateException::class)
  fun checkServerTrusted(
    chain: Array<out X509Certificate>,
    authType: String,
    host: String,
  ): List<X509Certificate> = listOf(checkPin(chain))

  private fun checkPin(chain: Array<out X509Certificate>): X509Certificate {
    val leaf =
      chain.firstOrNull() ?: throw CertificateException("Missing Echo Connect peer certificate")
    if (!matches(leaf)) throw CertificateException("Echo Connect peer is not paired")
    return leaf
  }

  override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

private fun matchesFingerprint(leaf: X509Certificate?, fingerprint: String?): Boolean {
  if (leaf == null || fingerprint == null || !fingerprintFormat.matches(fingerprint)) return false
  return try {
    leaf.checkValidity()
    MessageDigest.isEqual(
      leaf.fingerprint().toByteArray(Charsets.US_ASCII),
      fingerprint.toByteArray(Charsets.US_ASCII),
    )
  } catch (_: CertificateException) {
    false
  }
}

private fun X509Certificate.fingerprint(): String =
  MessageDigest.getInstance("SHA-256").digest(encoded).toHexString()

private class DeviceKeyManager(
  private val key: PrivateKey,
  val certificate: X509Certificate,
) : X509KeyManager {
  override fun getClientAliases(keyType: String, issuers: Array<out Principal>?): Array<String>? =
    getServerAliases(keyType, issuers)

  override fun getServerAliases(keyType: String, issuers: Array<out Principal>?): Array<String>? =
    if (keyType == "EC") arrayOf(IDENTITY_ALIAS) else null

  override fun chooseClientAlias(
    keyType: Array<out String>,
    issuers: Array<out Principal>?,
    socket: Socket?,
  ): String? = if ("EC" in keyType) IDENTITY_ALIAS else null

  override fun chooseServerAlias(
    keyType: String,
    issuers: Array<out Principal>?,
    socket: Socket?,
  ): String? = if (keyType == "EC") IDENTITY_ALIAS else null

  override fun getCertificateChain(alias: String): Array<X509Certificate>? =
    if (alias == IDENTITY_ALIAS) arrayOf(certificate) else null

  override fun getPrivateKey(alias: String): PrivateKey? =
    if (alias == IDENTITY_ALIAS) key else null
}
