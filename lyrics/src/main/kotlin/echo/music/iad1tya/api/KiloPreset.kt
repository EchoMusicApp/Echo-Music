package echo.music.iad1tya.api

/**
 * Kilo AI Gateway preset for free lyrics translation without an API key.
 *
 * The endpoint is OpenAI-compatible, so requests go through [OpenRouterService] and
 * [OpenRouterStreamingService] without requiring an `Authorization` header.
 */
object KiloPreset {
  const val NAME = "Kilo"
  const val CHAT_COMPLETIONS_URL = "https://api.kilo.ai/api/gateway/chat/completions"
  const val DEFAULT_MODEL = "kilo-auto/free"

  val MODELS = listOf(DEFAULT_MODEL)

  fun requiresApiKey(provider: String): Boolean = provider != NAME
}
