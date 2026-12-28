package com.github.stm7128.hycohyco.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.domain.model.DanmakuFontMode
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DanmakuFontDownloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakePreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    private fun fakeOtf(tag: String): ByteArray =
        byteArrayOf('O'.code.toByte(), 'T'.code.toByte(), 'T'.code.toByte(), 'O'.code.toByte()) +
            tag.toByteArray(Charsets.UTF_8)

    private fun createStorage(): DanmakuFontStorage =
        DanmakuFontStorage(
            baseDir = tempFolder.newFolder("fonts"),
            fontValidator = DanmakuFontStorage::hasValidFontMagicHeader,
        )

    @Test
    fun `URL検証はnotofontsのhttps OTFのみを許可する`() {
        DanmakuFontStorage.NOTO_FILES.forEach { spec ->
            assertTrue(DanmakuFontDownloader.isAllowedNotoFontUrl(spec.downloadUrl))
        }
        assertFalse(
            DanmakuFontDownloader.isAllowedNotoFontUrl(
                "http://raw.githubusercontent.com/notofonts/noto-cjk/main/Sans/SubsetOTF/JP/NotoSansJP-Bold.otf",
            ),
        )
        assertFalse(
            DanmakuFontDownloader.isAllowedNotoFontUrl("https://evil.example.com/notofonts/noto-cjk/a.otf"),
        )
        assertFalse(
            DanmakuFontDownloader.isAllowedNotoFontUrl("https://raw.githubusercontent.com/other/repo/main/a.otf"),
        )
        assertFalse(
            DanmakuFontDownloader.isAllowedNotoFontUrl("https://raw.githubusercontent.com/notofonts/noto-cjk/main/a.zip"),
        )
    }

    @Test
    fun `3ファイルの正常取得でパックが完了し進捗が1まで通知される`() = runTest {
        val storage = createStorage()
        val prefs = DanmakuFontPreferencesDataSource(FakePreferencesDataStore())
        val progressHistory = mutableListOf<DanmakuFontDownloadProgress>()
        val client = HttpClient(
            MockEngine { request ->
                val name = request.url.encodedPath.substringAfterLast('/')
                val bytes = fakeOtf(name)
                respond(
                    content = bytes,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentLength, bytes.size.toString()),
                )
            },
        )
        try {
            val downloader = DanmakuFontDownloader(client, storage, prefs)
            val result = downloader.downloadNotoPack { progressHistory += it }
            assertTrue(result.isSuccess)
            val status = result.getOrThrow()
            assertTrue(status.isComplete)
            assertEquals(3, status.installedFileCount)
            assertTrue(storage.isNotoPackInstalled())
            assertTrue(progressHistory.isNotEmpty())
            assertEquals(1.0f, progressHistory.last().overallFraction, 0.001f)
            assertEquals(0, storage.notoDir.listFiles { f -> f.name.endsWith(".tmp") }?.size ?: 0)
        } finally {
            client.close()
        }
    }

    @Test
    fun `HTTPエラー時は既存ファイルを維持し一時ファイルを掃除する`() = runTest {
        val storage = createStorage()
        storage.notoDir.mkdirs()
        val existing = storage.notoFile(DanmakuFontStorage.NOTO_FILES.first())
        val existingBytes = fakeOtf("old")
        existing.writeBytes(existingBytes)
        val prefs = DanmakuFontPreferencesDataSource(FakePreferencesDataStore())
        val client = HttpClient(
            MockEngine { request ->
                if (request.url.encodedPath.endsWith("NotoSerifJP-Regular.otf")) {
                    respond(content = "Not Found", status = HttpStatusCode.NotFound)
                } else {
                    respond(content = fakeOtf("new"), status = HttpStatusCode.OK)
                }
            },
        )
        try {
            val downloader = DanmakuFontDownloader(client, storage, prefs)
            val result = downloader.downloadNotoPack()
            assertTrue(result.isFailure)
            assertArrayEquals(existingBytes, existing.readBytes())
            assertEquals(0, storage.notoDir.listFiles { f -> f.name.endsWith(".tmp") }?.size ?: 0)
        } finally {
            client.close()
        }
    }

    @Test
    fun `単一ファイル上限超過時は失敗し一時ファイルを掃除する`() = runTest {
        val storage = createStorage()
        val prefs = DanmakuFontPreferencesDataSource(FakePreferencesDataStore())
        val client = HttpClient(
            MockEngine {
                val payload = fakeOtf("01234567890123456789")
                respond(
                    content = payload,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentLength, payload.size.toString()),
                )
            },
        )
        try {
            val downloader = DanmakuFontDownloader(client, storage, prefs, maxFileBytes = 10L)
            val result = downloader.downloadNotoPack()
            assertTrue(result.isFailure)
            assertFalse(storage.isNotoPackInstalled())
            assertEquals(0, storage.notoDir.listFiles { f -> f.name.endsWith(".tmp") }?.size ?: 0)
        } finally {
            client.close()
        }
    }

    @Test
    fun `キャンセル時は一時ファイルを掃除しCancellationExceptionを再送出する`() = runTest {
        val storage = createStorage()
        val prefs = DanmakuFontPreferencesDataSource(FakePreferencesDataStore())
        val client = HttpClient(
            MockEngine { request ->
                if (request.url.encodedPath.endsWith("NotoSansJP-Regular.otf")) {
                    throw CancellationException("user cancelled")
                }
                respond(content = fakeOtf("first"), status = HttpStatusCode.OK)
            },
        )
        var caughtCancellation = false
        try {
            val downloader = DanmakuFontDownloader(client, storage, prefs)
            downloader.downloadNotoPack()
        } catch (_: CancellationException) {
            caughtCancellation = true
        } finally {
            client.close()
        }
        assertTrue(caughtCancellation)
        assertFalse(storage.isNotoPackInstalled())
        assertEquals(0, storage.notoDir.listFiles { f -> f.name.endsWith(".tmp") }?.size ?: 0)
    }

    @Test
    fun `パック削除時にNOTO_COMPAT選択中ならSYSTEMへ自動復帰する`() = runTest {
        val storage = createStorage()
        storage.notoDir.mkdirs()
        DanmakuFontStorage.NOTO_FILES.forEach { spec ->
            storage.notoFile(spec).writeBytes(fakeOtf(spec.fileName))
        }
        val prefs = DanmakuFontPreferencesDataSource(FakePreferencesDataStore())
        prefs.setMode(DanmakuFontMode.NOTO_COMPAT)
        val client = HttpClient(MockEngine { respond("", HttpStatusCode.OK) })
        try {
            val downloader = DanmakuFontDownloader(client, storage, prefs)
            val fellBack = downloader.deleteNotoPackAndFallbackIfNeeded().getOrThrow()
            assertTrue(fellBack)
            assertEquals(DanmakuFontMode.SYSTEM, prefs.config.first().mode)
            assertFalse(storage.isNotoPackInstalled())
        } finally {
            client.close()
        }
    }

    @Test
    fun `ContentLength欠落時でもストリーミング上限超過を検知し一時ファイルを掃除する`() = runTest {
        val storage = createStorage()
        val prefs = DanmakuFontPreferencesDataSource(FakePreferencesDataStore())
        val client = HttpClient(
            MockEngine {
                val payload = fakeOtf("01234567890123456789")
                respond(content = payload, status = HttpStatusCode.OK)
            },
        )
        try {
            val downloader = DanmakuFontDownloader(client, storage, prefs, maxFileBytes = 10L)
            val result = downloader.downloadNotoPack()
            assertTrue(result.isFailure)
            assertFalse(storage.isNotoPackInstalled())
            assertEquals(0, storage.notoDir.listFiles { f -> f.name.endsWith(".tmp") }?.size ?: 0)
        } finally {
            client.close()
        }
    }

    @Test
    fun `空レスポンス時は失敗し一時ファイルを掃除する`() = runTest {
        val storage = createStorage()
        val prefs = DanmakuFontPreferencesDataSource(FakePreferencesDataStore())
        val client = HttpClient(
            MockEngine {
                respond(content = ByteArray(0), status = HttpStatusCode.OK)
            },
        )
        try {
            val downloader = DanmakuFontDownloader(client, storage, prefs)
            val result = downloader.downloadNotoPack()
            assertTrue(result.isFailure)
            assertFalse(storage.isNotoPackInstalled())
            assertEquals(0, storage.notoDir.listFiles { f -> f.name.endsWith(".tmp") }?.size ?: 0)
        } finally {
            client.close()
        }
    }
}
