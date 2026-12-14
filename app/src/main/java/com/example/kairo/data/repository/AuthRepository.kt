package com.example.kairo.data.repository

import com.example.kairo.data.PreferencesManager
import com.example.kairo.data.SupabaseClient
import com.example.kairo.data.remote.RemoteUserSettings
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.user.UserInfo

class AuthRepository(private val preferencesManager: PreferencesManager) {

    val currentUser: UserInfo?
        get() = try {
            SupabaseClient.auth.currentUserOrNull()
        } catch (e: Exception) {
            null
        }

    val sessionStatus = SupabaseClient.auth.sessionStatus

    suspend fun signUp(emailInput: String, passwordInput: String): Result<Unit> {
        return try {
            SupabaseClient.auth.signUpWith(Email) {
                email = emailInput
                password = passwordInput
            }
            currentUser?.id?.let { userId ->
                syncLocalToRemote(userId)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signIn(emailInput: String, passwordInput: String): Result<Unit> {
        return try {
            SupabaseClient.auth.signInWith(Email) {
                email = emailInput
                password = passwordInput
            }
            currentUser?.id?.let { userId ->
                syncRemoteToLocalOrPush(userId)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signOut(): Result<Unit> {
        return try {
            SupabaseClient.auth.signOut()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Null only when there's no row yet. Network/decode errors throw, so a failed read never looks like "no cloud copy". */
    suspend fun fetchRemoteSettings(userId: String): RemoteUserSettings? =
        SupabaseClient.postgrest["user_settings"]
            .select {
                filter {
                    eq("id", userId)
                }
            }
            .decodeSingleOrNull<RemoteUserSettings>()

    suspend fun pushLocalToRemote(userId: String): Result<Unit> {
        return try {
            val localSettings = preferencesManager.exportRemoteUserSettings(userId)
            SupabaseClient.postgrest["user_settings"].upsert(localSettings)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncRemoteToLocalOrPush(userId: String): Result<Unit> {
        return try {
            val remote = fetchRemoteSettings(userId)
            val localUpdated = preferencesManager.localUpdatedAtMillis()
            // Newest wins. A device that never changed anything (fresh install) takes the cloud copy.
            if (remote != null && (localUpdated == 0L || PreferencesManager.parseIsoUtc(remote.updatedAt) > localUpdated)) {
                preferencesManager.importRemoteUserSettings(remote)
                Result.success(Unit)
            } else {
                pushLocalToRemote(userId)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncLocalToRemote(userId: String): Result<Unit> {
        return pushLocalToRemote(userId)
    }
}
