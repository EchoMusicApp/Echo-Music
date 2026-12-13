package echo.music.iad1tya.spinn

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.extensions.toMediaItem
import echo.music.iad1tya.playback.MusicService
import echo.music.iad1tya.playback.MusicService.MusicBinder
import echo.music.iad1tya.playback.PlayerConnection
import echo.music.iad1tya.playback.queues.ListQueue
import echo.music.iad1tya.ui.theme.echomusicTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class AlarmRingActivity : ComponentActivity() {
  @Inject lateinit var database: MusicDatabase

  private var connection: PlayerConnection? = null
  private var bound = false
  private var fallback: Ringtone? = null
  private var startJob: Job? = null

  private val serviceConnection =
    object : ServiceConnection {
      override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
        val binder = service as? MusicBinder ?: return
        startJob = lifecycleScope.launch { startMusic(binder) }
      }

      override fun onServiceDisconnected(name: ComponentName?) {
        connection?.dispose()
        connection = null
      }
    }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      setShowWhenLocked(true)
      setTurnScreenOn(true)
    }
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    getSystemService(NotificationManager::class.java).cancel(MusicAlarm.NOTIFICATION_ID)

    val intent = Intent(this, MusicService::class.java)
    startService(intent)
    bound = bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)

    // An alarm must make noise: fall back to the system tone if no music starts.
    lifecycleScope.launch {
      delay(15_000)
      if (connection?.player?.isPlaying != true) {
        fallback =
          RingtoneManager.getRingtone(
              this@AlarmRingActivity,
              RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            )
            ?.also { it.play() }
      }
    }

    val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
    setContent {
      echomusicTheme(darkTheme = true) {
        Surface(Modifier.fillMaxSize()) {
          Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Text(time, fontSize = 64.sp, fontWeight = FontWeight.Light)
            Text(MusicAlarm.load(this@AlarmRingActivity).playlistName)
            Spacer(Modifier.height(64.dp))
            Button(onClick = ::stopAlarm, modifier = Modifier.fillMaxWidth().height(72.dp)) {
              Text("Stop", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = ::snooze, modifier = Modifier.fillMaxWidth().height(56.dp)) {
              Text("Snooze 10 min")
            }
          }
        }
      }
    }
  }

  private suspend fun startMusic(binder: MusicBinder) {
    val config = MusicAlarm.load(this)
    var ready: PlayerConnection? = null
    var attempts = 0
    while (ready == null && attempts < 20) {
      ready =
        runCatching { PlayerConnection(this, binder, database, lifecycleScope) }.getOrNull()
      if (ready == null) delay(500)
      attempts++
    }
    val playerConnection = ready ?: return
    connection = playerConnection
    // Let the service finish restoring the previous queue, or it would replace the alarm's songs.
    delay(2_000)

    val audio = getSystemService(AudioManager::class.java)
    val minimum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 2
    if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) < minimum) {
      audio.setStreamVolume(AudioManager.STREAM_MUSIC, minimum, 0)
    }

    val songs =
      withContext(Dispatchers.IO) {
        if (config.playlistId.isBlank()) {
          database.likedSongsByCreateDateAsc().first()
        } else {
          database.playlistSongs(config.playlistId).first().map { it.song }
        }
      }
    if (songs.isNotEmpty()) {
      playerConnection.playQueue(
        ListQueue(title = config.playlistName, items = songs.shuffled().map { it.toMediaItem() }),
      )
    } else {
      playerConnection.play()
    }
  }

  private fun stopAlarm() {
    startJob?.cancel()
    fallback?.stop()
    connection?.pause()
    finish()
  }

  private fun snooze() {
    MusicAlarm.schedule(this, System.currentTimeMillis() + 10 * 60_000L)
    stopAlarm()
  }

  override fun onDestroy() {
    fallback?.stop()
    connection?.dispose()
    connection = null
    if (bound) unbindService(serviceConnection)
    super.onDestroy()
  }
}
