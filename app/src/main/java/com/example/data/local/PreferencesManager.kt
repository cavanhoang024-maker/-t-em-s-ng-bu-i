package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.SecureKeyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.forgeDataStore by preferencesDataStore(name = "forgemesh_prefs")

data class UserPrefs(
    val githubToken: String = "",
    val githubUsername: String = "",
    val githubAvatarUrl: String = "",
    val selectedRepoFullName: String = "", // owner/repo
    val selectedBranch: String = "main",
    val costOptimizerEnabled: Boolean = true,
    val darkTheme: Boolean = true
)

class PreferencesManager(private val context: Context) {
    private object Keys {
        val GITHUB_TOKEN_ENC = stringPreferencesKey("github_token_enc")
        val GITHUB_USERNAME = stringPreferencesKey("github_username")
        val GITHUB_AVATAR = stringPreferencesKey("github_avatar")
        val SELECTED_REPO = stringPreferencesKey("selected_repo")
        val SELECTED_BRANCH = stringPreferencesKey("selected_branch")
        val COST_OPTIMIZER = booleanPreferencesKey("cost_optimizer")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
    }

    val prefsFlow: Flow<UserPrefs> = context.forgeDataStore.data.map { prefs ->
        UserPrefs(
            githubToken = SecureKeyStore.decrypt(prefs[Keys.GITHUB_TOKEN_ENC].orEmpty()),
            githubUsername = prefs[Keys.GITHUB_USERNAME].orEmpty(),
            githubAvatarUrl = prefs[Keys.GITHUB_AVATAR].orEmpty(),
            selectedRepoFullName = prefs[Keys.SELECTED_REPO].orEmpty(),
            selectedBranch = prefs[Keys.SELECTED_BRANCH].orEmpty().ifBlank { "main" },
            costOptimizerEnabled = prefs[Keys.COST_OPTIMIZER] ?: true,
            darkTheme = prefs[Keys.DARK_THEME] ?: true
        )
    }

    suspend fun saveGitHubAuth(token: String, username: String, avatarUrl: String) {
        val encrypted = SecureKeyStore.encrypt(token.trim())
        context.forgeDataStore.edit { prefs ->
            prefs[Keys.GITHUB_TOKEN_ENC] = encrypted
            prefs[Keys.GITHUB_USERNAME] = username
            prefs[Keys.GITHUB_AVATAR] = avatarUrl
        }
    }

    suspend fun clearGitHubAuth() {
        context.forgeDataStore.edit { prefs ->
            prefs.remove(Keys.GITHUB_TOKEN_ENC)
            prefs.remove(Keys.GITHUB_USERNAME)
            prefs.remove(Keys.GITHUB_AVATAR)
        }
    }

    suspend fun setSelectedRepo(fullName: String, branch: String = "main") {
        context.forgeDataStore.edit { prefs ->
            prefs[Keys.SELECTED_REPO] = fullName.trim()
            prefs[Keys.SELECTED_BRANCH] = branch.trim().ifBlank { "main" }
        }
    }

    suspend fun setSelectedBranch(branch: String) {
        context.forgeDataStore.edit { prefs ->
            prefs[Keys.SELECTED_BRANCH] = branch.trim().ifBlank { "main" }
        }
    }

    suspend fun setCostOptimizer(enabled: Boolean) {
        context.forgeDataStore.edit { prefs ->
            prefs[Keys.COST_OPTIMIZER] = enabled
        }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.forgeDataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = enabled
        }
    }
}
