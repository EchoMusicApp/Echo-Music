package echo.music.iad1tya.listentogether

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber

@Serializable
data class ListenTogetherServer(
  val name: String,
  val url: String,
  val location: String,
  val operator: String,
)

object ListenTogetherServers {
  private const val TAG = "ListenTogetherServers"
  internal const val SERVER_JSON_URL =
    "https://raw.githubusercontent.com/EchoMusicApp/Echo-Music/refs/heads/main/app/server.json"

  private const val DEFAULT_REMOTE_NAME = "Hugging Face Sync"
  private const val DEFAULT_REMOTE_URL = "wss://devilmi-vivi-music-listen-together.hf.space"
  private const val DEFAULT_REMOTE_REGION = "Global - VIVIDH"

  internal val FALLBACK_SERVERS =
    listOf(
      ListenTogetherServer(
        name = "Metrolist Server",
        url = "wss://metroserverx.meowery.eu/ws",
        location = "Poland",
        operator = "Metrolist",
      ),
    )

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(10, TimeUnit.SECONDS)
      .callTimeout(15, TimeUnit.SECONDS)
      .build()
  }

  private val defaultStore =
    ListenTogetherServerStore(fetcher = { fetchServer() }).also { store ->
      scope.launch { store.refresh() }
    }

  val serversFlow: StateFlow<List<ListenTogetherServer>>
    get() = defaultStore.serversFlow

  val servers: List<ListenTogetherServer>
    get() = defaultStore.servers

  val defaultServerUrl: String
    get() = defaultStore.defaultServerUrl

  fun findByUrl(url: String): ListenTogetherServer? = defaultStore.findByUrl(url)

  internal fun fetchServer(
    client: OkHttpClient = httpClient,
    url: String = SERVER_JSON_URL,
  ): ListenTogetherServer? {
    val request = Request.Builder().url(url).build()
    return client.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        Timber.tag(TAG).w("Unexpected HTTP %d fetching Listen Together server list", response.code)
        return null
      }
      val jsonString = response.body?.string() ?: return null
      parseServer(jsonString)
    }
  }

  internal fun parseServer(jsonString: String): ListenTogetherServer? {
    if (jsonString.isBlank()) return null
    return try {
      val jsonObject = Json.parseToJsonElement(jsonString).jsonObject
      val name =
        jsonObject["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
          ?: DEFAULT_REMOTE_NAME
      val serverUrl =
        jsonObject["serverUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
          ?: DEFAULT_REMOTE_URL
      val region =
        jsonObject["region"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
          ?: DEFAULT_REMOTE_REGION

      ListenTogetherServer(
        name = name,
        url = serverUrl,
        location = region,
        operator = "",
      )
    } catch (e: Exception) {
      Timber.tag(TAG).w(e, "Failed to parse Listen Together server JSON")
      null
    }
  }

  val defaultServerUrl: String
    get() = defaultStore.defaultServerUrl

  fun findByUrl(url: String): ListenTogetherServer? = defaultStore.findByUrl(url)
}

internal class ListenTogetherServerStore(
  private val fetcher: suspend () -> ListenTogetherServer?,
) {
  private val _servers = MutableStateFlow(ListenTogetherServers.FALLBACK_SERVERS)

  val serversFlow: StateFlow<List<ListenTogetherServer>> = _servers

  val servers: List<ListenTogetherServer>
    get() = _servers.value

  val defaultServerUrl: String
    get() = servers.first().url

  fun findByUrl(url: String): ListenTogetherServer? = servers.firstOrNull { it.url == url }

  suspend fun refresh() {
    try {
      val server = fetcher() ?: return
      _servers.value = listOf(server)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Timber.tag("ListenTogetherServers")
        .w(e, "Failed to refresh Listen Together servers; retaining fallback")
    }
  }
}
