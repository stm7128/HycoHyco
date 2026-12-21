package com.github.stm7128.hycohyco.data.diagnostics

import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

internal class DiagnosticsFakeAuthRepository(private val flow: MutableStateFlow<UserSession>) : AuthRepository {
    override val userSession: Flow<UserSession> = flow
    override suspend fun importSessionCookie(cookieValue: String) = Result.failure<UserSession>(UnsupportedOperationException())
    override suspend fun refreshProfile() = Result.failure<UserSession>(UnsupportedOperationException())
    override suspend fun logout() { flow.value = UserSession() }
}
