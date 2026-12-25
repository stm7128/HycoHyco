package com.github.stm7128.hycohyco.data.backup

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * Android 自動バックアップおよび端末移行 (D2D) ルールを検証する JVM テスト。
 */
class AndroidAutoBackupRulesTest {

    @Test
    fun manifestDisablesAllowBackupAndKeepsRuleReferences() {
        val manifest = parseXml(resolveProjectFile("app/src/main/AndroidManifest.xml"))
        val application = manifest.getElementsByTagName("application").item(0) as Element

        assertEquals(
            "false",
            application.getAttributeNS(ANDROID_NS, "allowBackup"),
        )
        assertEquals(
            "@xml/data_extraction_rules",
            application.getAttributeNS(ANDROID_NS, "dataExtractionRules"),
        )
        assertEquals(
            "@xml/backup_rules",
            application.getAttributeNS(ANDROID_NS, "fullBackupContent"),
        )
    }

    @Test
    fun backupRulesExcludeAllDomainsWithNoIncludes() {
        val document = parseXml(resolveProjectFile("app/src/main/res/xml/backup_rules.xml"))
        val root = document.documentElement
        assertEquals("full-backup-content", root.tagName)
        assertExcludesAllDomains(root)
    }

    @Test
    fun dataExtractionRulesExcludeAllDomainsInBothSectionsWithNoIncludes() {
        val document = parseXml(resolveProjectFile("app/src/main/res/xml/data_extraction_rules.xml"))
        val root = document.documentElement
        assertEquals("data-extraction-rules", root.tagName)

        val cloudBackup = root.getElementsByTagName("cloud-backup")
        assertEquals(1, cloudBackup.length)
        assertExcludesAllDomains(cloudBackup.item(0) as Element)

        val deviceTransfer = root.getElementsByTagName("device-transfer")
        assertEquals(1, deviceTransfer.length)
        assertExcludesAllDomains(deviceTransfer.item(0) as Element)
    }

    private fun assertExcludesAllDomains(section: Element) {
        val includes = section.getElementsByTagName("include")
        assertEquals("${section.tagName} に <include> が含まれてはいけません", 0, includes.length)

        val excludes = section.getElementsByTagName("exclude")
        val excludedDomains = mutableSetOf<String>()
        for (i in 0 until excludes.length) {
            val element = excludes.item(i) as Element
            if (element.getAttribute("path") == ".") {
                excludedDomains += element.getAttribute("domain")
            }
        }
        assertEquals(
            "${section.tagName} で全 5 ドメインが path=\".\" で除外されていません",
            REQUIRED_DOMAINS,
            excludedDomains,
        )
    }

    private fun parseXml(file: File): Document {
        assertTrue("ファイルが見つかりません: ${file.absolutePath}", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        return factory.newDocumentBuilder().parse(file)
    }

    private fun resolveProjectFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.isFile) return direct
        val fromAppModule = File("..", relativePath)
        if (fromAppModule.isFile) return fromAppModule
        return direct
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        val REQUIRED_DOMAINS = setOf("root", "database", "sharedpref", "file", "external")
    }
}
