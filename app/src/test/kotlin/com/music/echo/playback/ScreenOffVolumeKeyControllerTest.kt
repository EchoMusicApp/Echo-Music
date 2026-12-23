package echo.music.iad1tya.playback

import android.media.AudioDeviceInfo
import android.os.Build
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenOffVolumeKeyControllerTest {

  @Test
  fun skipsInterceptionOnBluetoothAndCarAudioRoutes() {
    assertTrue(
      shouldInterceptScreenOffVolumeKeys(
        playbackActive = true,
        isInteractive = false,
        userEnabled = true,
        hasExternalMuteKey = false,
        hasBluetoothOrCarAudio = false,
      ),
    )

    assertFalse(
      shouldInterceptScreenOffVolumeKeys(
        playbackActive = true,
        isInteractive = false,
        userEnabled = true,
        hasExternalMuteKey = false,
        hasBluetoothOrCarAudio = true,
      ),
    )

    assertFalse(
      shouldInterceptScreenOffVolumeKeys(
        playbackActive = true,
        isInteractive = true,
        userEnabled = true,
        hasExternalMuteKey = false,
        hasBluetoothOrCarAudio = false,
      ),
    )
  }

  @Test
  fun classifiesBluetoothOutputDeviceTypesCorrectly() {
    assertTrue(isBluetoothAudioDeviceType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
    assertTrue(isBluetoothAudioDeviceType(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
    assertTrue(isBluetoothAudioDeviceType(AudioDeviceInfo.TYPE_HEARING_AID, Build.VERSION_CODES.P))
    assertTrue(isBluetoothAudioDeviceType(AudioDeviceInfo.TYPE_BLE_HEADSET, Build.VERSION_CODES.S))
    assertTrue(isBluetoothAudioDeviceType(AudioDeviceInfo.TYPE_BLE_SPEAKER, Build.VERSION_CODES.S))
    assertTrue(
      isBluetoothAudioDeviceType(AudioDeviceInfo.TYPE_BLE_BROADCAST, Build.VERSION_CODES.TIRAMISU),
    )

    assertFalse(
      isBluetoothAudioDeviceType(
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        Build.VERSION_CODES.TIRAMISU,
      ),
    )
    assertFalse(
      isBluetoothAudioDeviceType(AudioDeviceInfo.TYPE_USB_HEADSET, Build.VERSION_CODES.TIRAMISU),
    )
    assertFalse(
      isBluetoothAudioDeviceType(
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        Build.VERSION_CODES.TIRAMISU,
      ),
    )
  }
}
