package echo.music.iad1tya.playback

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import timber.log.Timber

/**
 * Media3's [MediaButtonReceiver], but it only starts [MusicService] in the foreground when a media
 * button can actually start playback.
 *
 * A headset/Bluetooth/car play button pressed while Echo isn't playing reaches this receiver.
 * Media3 then starts the service as a foreground service and asks the session for playback
 * resumption; Echo intentionally never resumes outside Android Auto (so a reconnecting device can't
 * start music on its own). Nothing plays, no notification is posted, and Android raised an ANR
 * ("Context.startForegroundService() did not then call Service.startForeground()"). The button is
 * now ignored in that case; with a running service and a queue it still resumes as before.
 */
@OptIn(UnstableApi::class)
class EchoMediaButtonReceiver : MediaButtonReceiver() {
  override fun shouldStartForegroundService(context: Context, intent: Intent): Boolean {
    val allowed = MusicService.canHandleMediaButton()
    if (!allowed) {
      Timber.tag("EchoMediaButton").d("Ignoring media button: nothing to resume")
    }
    return allowed
  }
}
