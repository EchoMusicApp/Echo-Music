package echo.music.iad1tya.security

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityConfigTest {

  private fun resXml(name: String): String {
    val candidates =
      listOf(
        File("src/main/res/xml/$name"),
        File("app/src/main/res/xml/$name"),
      )
    val file = candidates.firstOrNull { it.exists() } ?: error("Missing $name in ${File(".").absolutePath}")
    return file.readText()
  }

  @Test
  fun networkSecurityConfig_documentsSystemTrustAndLanCleartext() {
    val xml = resXml("network_security_config.xml")
    assertTrue(xml.contains("""<certificates src="system" />"""))
    assertTrue(xml.contains("""<base-config cleartextTrafficPermitted="true">"""))
  }

  @Test
  fun providerPaths_doesNotExposeFullExternalStorage() {
    val xml = resXml("provider_paths.xml")
    assertFalse(xml.contains("<external-path"))
    assertTrue(xml.contains("<external-files-path"))
    assertTrue(xml.contains("""path="Download/""""))
  }

  @Test
  fun backupConfigs_excludeDataStoreAndLanSyncPrefs() {
    val dataExtraction = resXml("data_extraction_rules.xml")
    assertTrue(dataExtraction.contains("""path="datastore/settings.preferences_pb""""))
    assertTrue(dataExtraction.contains("""path="lan_sync_prefs.xml""""))

    val cloudSection = dataExtraction.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
    val transferSection = dataExtraction.substringAfter("<device-transfer>").substringBefore("</device-transfer>")
    assertTrue(cloudSection.contains("datastore/settings.preferences_pb"))
    assertTrue(cloudSection.contains("lan_sync_prefs.xml"))
    assertTrue(transferSection.contains("datastore/settings.preferences_pb"))
    assertTrue(transferSection.contains("lan_sync_prefs.xml"))

    val backupRules = resXml("backup_rules.xml")
    assertTrue(backupRules.contains("""path="datastore/settings.preferences_pb""""))
    assertTrue(backupRules.contains("""path="lan_sync_prefs.xml""""))
  }
}
