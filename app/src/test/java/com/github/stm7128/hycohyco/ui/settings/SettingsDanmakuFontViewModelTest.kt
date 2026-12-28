package com.github.stm7128.hycohyco.ui.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.local.DanmakuFontDownloader
import com.github.stm7128.hycohyco.data.local.DanmakuFontPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.DanmakuFontStorage
import com.github.stm7128.hycohyco.domain.model.DanmakuFontMode
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsDanmakuFontViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val mainDispatcher = StandardTestDispatcher()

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

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `ダウンロードキャンセル時はisDownloadingがfalseへ復帰し永久ロックしない`() = runTest(mainDispatcher) {
        val storage = createStorage()
        val prefs = DanmakuFontPreferencesDataSource(FakePreferencesDataStore())
        val client = HttpClient(
            MockEngine(
                MockEngineConfig().apply {
                    dispatcher = mainDispatcher
                    addHandler { awaitCancellation() }
                },
            ),
        )
        try {
            val downloader = DanmakuFontDownloader(client, storage, prefs, ioDispatcher = mainDispatcher)
            val vm = SettingsDanmakuFontViewModel(prefs, storage, downloader, ioDispatcher = mainDispatcher)
            advanceUntilIdle()

            vm.startNotoDownload()
            runCurrent()
            assertTrue(vm.uiState.value.isDownloading)

            vm.cancelNotoDownload()
            advanceUntilIdle()

            assertFalse(vm.uiState.value.isDownloading)
            assertNull(vm.uiState.value.downloadProgress)
            assertEquals("ダウンロードをキャンセルしました。", vm.uiState.value.statusMessage)

            // キャンセル後に再ダウンロード開始できること
            vm.startNotoDownload()
            runCurrent()
            assertTrue(vm.uiState.value.isDownloading)
            vm.cancelNotoDownload()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isDownloading)
        } finally {
            client.close()
        }
    }

    @Test
    fun `未取得時はNOTO_COMPAT切替を拒否し取得完了後は切替と削除フォールバックができる`() = runTest(mainDispatcher) {
        val storage = createStorage()
        val prefs = DanmakuFontPreferencesDataSource(FakePreferencesDataStore())
        val client = HttpClient(
            MockEngine(
                MockEngineConfig().apply {
                    dispatcher = mainDispatcher
                    addHandler { request ->
                        val name = request.url.encodedPath.substringAfterLast('/')
                        val bytes = fakeOtf(name)
                        respond(
                            content = bytes,
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentLength, bytes.size.toString()),
                        )
                    }
                },
            ),
        )
        try {
            val downloader = DanmakuFontDownloader(client, storage, prefs, ioDispatcher = mainDispatcher)
            val vm = SettingsDanmakuFontViewModel(prefs, storage, downloader, ioDispatcher = mainDispatcher)
            advanceUntilIdle()

            // 未取得状態では NOTO_COMPAT を拒否
            vm.selectMode(DanmakuFontMode.NOTO_COMPAT)
            advanceUntilIdle()
            assertEquals(DanmakuFontMode.SYSTEM, vm.uiState.value.config.mode)
            assertNotNull(vm.uiState.value.errorMessage)

            // 取得成功後は NOTO_COMPAT へ切替
            vm.startNotoDownload()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isDownloading)
            assertTrue(vm.uiState.value.packStatus.isComplete)
            assertEquals(DanmakuFontMode.NOTO_COMPAT, vm.uiState.value.config.mode)

            // SYSTEM へ手動切替し、再度 NOTO_COMPAT へ戻せる
            vm.selectMode(DanmakuFontMode.SYSTEM)
            advanceUntilIdle()
            assertEquals(DanmakuFontMode.SYSTEM, vm.uiState.value.config.mode)
            vm.selectMode(DanmakuFontMode.NOTO_COMPAT)
            advanceUntilIdle()
            assertEquals(DanmakuFontMode.NOTO_COMPAT, vm.uiState.value.config.mode)

            // NOTO_COMPAT 使用中の削除は SYSTEM へ自動フォールバック
            vm.confirmDeleteNotoPack()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isBusy)
            assertFalse(vm.uiState.value.packStatus.isComplete)
            assertEquals(DanmakuFontMode.SYSTEM, vm.uiState.value.config.mode)
            assertEquals("Noto 互換パックを削除し、端末標準に戻しました。", vm.uiState.value.statusMessage)
        } finally {
            client.close()
        }
    }

    @Test
    fun `MockEngineからCancellationExceptionが直接送出されても状態復帰する`() = runTest(mainDispatcher) {
        val storage = createStorage()
        val prefs = DanmakuFontPreferencesDataSource(FakePreferencesDataStore())
        val client = HttpClient(
            MockEngine(
                MockEngineConfig().apply {
                    dispatcher = mainDispatcher
                    addHandler { throw CancellationException("aborted") }
                },
            ),
        )
        try {
            val downloader = DanmakuFontDownloader(client, storage, prefs, ioDispatcher = mainDispatcher)
            val vm = SettingsDanmakuFontViewModel(prefs, storage, downloader, ioDispatcher = mainDispatcher)
            advanceUntilIdle()

            vm.startNotoDownload()
            advanceUntilIdle()

            assertFalse(vm.uiState.value.isDownloading)
            assertNull(vm.uiState.value.downloadProgress)
            assertEquals("ダウンロードをキャンセルしました。", vm.uiState.value.statusMessage)
        } finally {
            client.close()
        }
    }
}
