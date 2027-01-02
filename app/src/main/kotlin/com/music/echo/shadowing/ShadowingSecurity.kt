package echo.music.iad1tya.shadowing

import echo.music.iad1tya.api.OpenRouterService
import java.net.URI

/**
 * Strict endpoint validation helpers for Shadowing Practice network requests.
 * Rejects naive substring spoofing (e.g. `evil-localhost.com`), cloud metadata endpoints
 * (delegated to [OpenRouterService.isUrlSafe]), and cleartext HTTP for remote hosts.
 */
object ShadowingSecurity {

  /**
   * True only when [url] parses cleanly and its host is loopback or a private RFC-1918 LAN address.
   */
  fun isLocalEndpoint(url: String): Boolean {
    val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
    val rawHost = uri.host?.lowercase()?.trim('[', ']') ?: return false
    if (rawHost == "localhost" || rawHost == "::1" || rawHost == "0:0:0:0:0:0:0:1") {
      return true
    }
    val parts = rawHost.split('.')
    if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
      val a = parts[0].toInt()
      val b = parts[1].toInt()
      if (a == 127) return true
      if (a == 10) return true
      if (a == 192 && b == 168) return true
      if (a == 172 && b in 16..31) return true
    }
    return false
  }

  /**
   * Returns a friendly error message if [url] is unsafe, or `null` if it is allowed.
   * Remote endpoints must use HTTPS so API keys are never transmitted in cleartext.
   */
  fun validateEndpointUrl(url: String): String? {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return "Endpoint URL is empty."
    if (!OpenRouterService.isUrlSafe(trimmed)) {
      return "Invalid or blocked endpoint URL. Check Settings → Shadowing Practice."
    }
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return "Endpoint URL format is invalid."
    val scheme = uri.scheme?.lowercase() ?: return "Endpoint URL must start with https://."
    if (scheme == "http" && !isLocalEndpoint(trimmed)) {
      return "Remote endpoints must use https:// to protect your API key."
    }
    return null
  }
}
