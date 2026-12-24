package echo.music.iad1tya.utils

import android.content.ComponentName
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class IconUtilsTest {
  @Test
  fun appIconTypesHaveUniquePersistedValues() {
    val values = AppIconType.entries.map { it.value }
    assertEquals(values.size, values.toSet().size)
    assertEquals(20, AppIconType.GTA_6.value)
    assertEquals(21, AppIconType.SPIDEY.value)
    assertEquals(22, AppIconType.GRAMOPHONE.value)
    assertEquals(23, AppIconType.LOFI_CAT.value)
    assertEquals(24, AppIconType.SCREAM_CAT.value)
    assertEquals(25, AppIconType.RETRO_TAPE.value)
  }

  @Test
  fun setIconEnablesOnlySelectedAliasIncludingGta6() {
    val context = RuntimeEnvironment.getApplication()
    val pm = context.packageManager

    val aliases =
      listOf(
        "echo.music.iad1tya.MainActivityAlias",
        "echo.music.iad1tya.MainActivityLegacy",
        "echo.music.iad1tya.MainActivityStatic",
        "echo.music.iad1tya.MainActivityCat",
        "echo.music.iad1tya.MainActivityCrazyBlue",
        "echo.music.iad1tya.MainActivityPookie",
        "echo.music.iad1tya.MainActivitySky",
        "echo.music.iad1tya.MainActivityEchoCat",
        "echo.music.iad1tya.MainActivityBillieEilish",
        "echo.music.iad1tya.MainActivitySabrina",
        "echo.music.iad1tya.MainActivitySabrina2",
        "echo.music.iad1tya.MainActivityCraft",
        "echo.music.iad1tya.MainActivitySadie",
        "echo.music.iad1tya.MainActivityNeonGlass",
        "echo.music.iad1tya.MainActivityMillie",
        "echo.music.iad1tya.MainActivityGta6",
        "echo.music.iad1tya.MainActivitySpidey",
        "echo.music.iad1tya.MainActivityGramophone",
        "echo.music.iad1tya.MainActivityLofiCat",
        "echo.music.iad1tya.MainActivityScreamCat",
        "echo.music.iad1tya.MainActivityRetroTape",
      )

    val selectedCases =
      listOf(
        AppIconType.GTA_6 to "echo.music.iad1tya.MainActivityGta6",
        AppIconType.SPIDEY to "echo.music.iad1tya.MainActivitySpidey",
        AppIconType.GRAMOPHONE to "echo.music.iad1tya.MainActivityGramophone",
        AppIconType.LOFI_CAT to "echo.music.iad1tya.MainActivityLofiCat",
        AppIconType.SCREAM_CAT to "echo.music.iad1tya.MainActivityScreamCat",
        AppIconType.RETRO_TAPE to "echo.music.iad1tya.MainActivityRetroTape",
      )

    selectedCases.forEach { (iconType, expectedAlias) ->
      IconUtils.setIcon(context, iconType)
      assertEquals(
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
        pm.getComponentEnabledSetting(ComponentName(context, expectedAlias)),
      )
      aliases
        .filter { it != expectedAlias }
        .forEach { other ->
          assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(ComponentName(context, other)),
          )
        }
    }

    IconUtils.setIcon(context, AppIconType.DEFAULT)
    assertEquals(
      PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
      pm.getComponentEnabledSetting(ComponentName(context, "echo.music.iad1tya.MainActivityAlias")),
    )
    selectedCases.forEach { (_, alias) ->
      assertEquals(
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        pm.getComponentEnabledSetting(ComponentName(context, alias)),
      )
    }
  }
}
