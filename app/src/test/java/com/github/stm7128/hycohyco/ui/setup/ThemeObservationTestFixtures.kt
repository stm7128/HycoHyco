package com.github.stm7128.hycohyco.ui.setup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class ControllableThemeStore : DataStore<Preferences> {
    private val mutex = Mutex()
    private val current = MutableStateFlow(emptyPreferences())
    private val events = MutableSharedFlow<Result<Preferences>>(extraBufferCapacity = 8)
    var subscriptionCount = 0
    var alwaysFailRead: Throwable? = null
    var remainingReadFailures = 0
    var pendingFirstRead: CompletableDeferred<Unit>? = null

    override val data: Flow<Preferences> = flow {
        subscriptionCount++
        pendingFirstRead?.await()
        alwaysFailRead?.let { throw it }
        if (remainingReadFailures > 0) {
            remainingReadFailures--
            throw IOException("transient read failure")
        }
        emit(current.value)
        events.collect { emit(it.getOrThrow()) }
    }

    suspend fun emitError(error: Throwable) {
        events.emit(Result.failure(error))
    }

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
        return mutex.withLock {
            val updated = transform(current.value)
            current.value = updated
            events.emit(Result.success(updated))
            updated
        }
    }
}

internal class SwitchableThemeRepository(
    private val provider: () -> Flow<ThemeSettings>,
) : ThemeRepository {
    override val themeSettings: Flow<ThemeSettings> get() = provider()
    override val themeSettingsStrict: Flow<ThemeSettings> get() = provider()
    override val homeTabLayout: Flow<HomeTabLayout> get() = provider().map { it.homeTabLayout }
    override suspend fun setThemeMode(mode: AppThemeMode) = Unit
    override suspend fun setDarkThemeConfig(config: DarkThemeConfig) = Unit
    override suspend fun setDynamicColor(enabled: Boolean) = Unit
    override suspend fun setAmoledBlack(enabled: Boolean) = Unit
    override suspend fun setBlurEnabled(enabled: Boolean) = Unit
    override suspend fun completeFirstLaunch(themeMode: AppThemeMode) = Result.success(Unit)
    override suspend fun setDefaultHomeMode(mode: HomeMode) = Unit
    override suspend fun loadHomeTabLayout() = Result.success(HomeTabLayout())
    override suspend fun saveHomeTabLayout(layout: HomeTabLayout, expectedBaseLayout: HomeTabLayout?) =
        Result.success(layout)
}
