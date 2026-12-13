package com.example.data

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.MemberAvatarColors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.trailSyncDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "trailsync_prefs"
)

data class UserProfile(
    val memberId: String,
    val displayName: String,
    val avatarColor: Long,
    val defaultPartyName: String,
    val darkTheme: Boolean
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val MEMBER_ID = stringPreferencesKey("member_id")
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val AVATAR_COLOR = longPreferencesKey("avatar_color")
        val DEFAULT_PARTY_NAME = stringPreferencesKey("default_party_name")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
    }

    private val fallbackMemberId: String = "hiker_${UUID.randomUUID().toString().take(8)}"
    private val fallbackName: String = Build.MODEL?.takeIf { it.isNotBlank() }?.take(16) ?: "Trail Hiker"

    val userProfile: Flow<UserProfile> = context.trailSyncDataStore.data.map { prefs ->
        UserProfile(
            memberId = prefs[Keys.MEMBER_ID] ?: fallbackMemberId,
            displayName = prefs[Keys.DISPLAY_NAME] ?: fallbackName,
            avatarColor = prefs[Keys.AVATAR_COLOR] ?: MemberAvatarColors.first(),
            defaultPartyName = prefs[Keys.DEFAULT_PARTY_NAME] ?: "Summit Campfire",
            darkTheme = prefs[Keys.DARK_THEME] ?: true
        )
    }

    suspend fun ensureMemberIdPersisted() {
        context.trailSyncDataStore.edit { prefs ->
            if (prefs[Keys.MEMBER_ID] == null) {
                prefs[Keys.MEMBER_ID] = fallbackMemberId
            }
        }
    }

    suspend fun updateProfile(displayName: String, avatarColor: Long) {
        val cleanName = displayName.trim().ifBlank { fallbackName }.take(24)
        context.trailSyncDataStore.edit { prefs ->
            prefs[Keys.DISPLAY_NAME] = cleanName
            prefs[Keys.AVATAR_COLOR] = avatarColor
        }
    }

    suspend fun updateDefaultPartyName(partyName: String) {
        val clean = partyName.trim().ifBlank { "Summit Campfire" }.take(28)
        context.trailSyncDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_PARTY_NAME] = clean
        }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.trailSyncDataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = enabled
        }
    }
}
