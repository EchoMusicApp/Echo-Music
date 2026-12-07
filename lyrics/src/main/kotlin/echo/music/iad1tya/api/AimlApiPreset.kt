package echo.music.iad1tya.api

/**
 * AI/ML API (https://aimlapi.com) preset for the AI settings screen.
 *
 * The endpoint is OpenAI-compatible, so requests go through [OpenRouterService] and
 * [OpenRouterStreamingService] with the key sent as `Authorization: Bearer <key>`. Keys are created
 * at https://aimlapi.com/app/keys. Any other chat model ID from https://api.aimlapi.com/v1/models
 * can be entered with the custom model option.
 */
object AimlApiPreset {
  const val NAME = "AI/ML API"
  const val CHAT_COMPLETIONS_URL = "https://api.aimlapi.com/v1/chat/completions"

  val MODELS =
    listOf(
      "openai/gpt-4o-mini",
      "google/gemini-2.5-flash",
      "deepseek/deepseek-chat",
      "anthropic/claude-haiku-4.5",
      "openai/gpt-5-mini",
    )
}
