/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import java.util.UUID
import mozilla.components.browser.state.state.TabSessionState
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.fenix.ext.components

/**
 * Browser Profiles for Zeno on Android.
 *
 * Each profile maps to a dedicated GeckoView [contextId] (except `"personal"`, which uses `null`
 * to keep compatibility with existing tabs), isolating cookies, site storage, IndexedDB, and tabs.
 */
data class ZenoProfile(
    val id: String,
    val name: String,
    val emoji: String,
) {
    /** GeckoView session contextId for cookie/storage isolation; null for the default Personal profile. */
    val geckoContextId: String?
        get() = if (id == DEFAULT_ID) null else "zeno-profile-$id"

    companion object {
        const val DEFAULT_ID = "personal"
    }
}

object ZenoProfiles {
    private val defaultProfiles =
        listOf(
            ZenoProfile(ZenoProfile.DEFAULT_ID, "Personal", "🏠"),
            ZenoProfile("work", "Work", "💼"),
        )

    @Volatile
    private var cachedRawJson: String? = null

    @Volatile
    private var cachedProfiles: List<ZenoProfile> = defaultProfiles

    @Volatile
    private var cachedActiveId: String? = null

    @Volatile
    private var cachedActiveProfile: ZenoProfile? = null

    fun list(context: Context): List<ZenoProfile> {
        val raw = context.components.settings.zenoProfilesJson
        if (raw == cachedRawJson) return cachedProfiles
        val parsed = if (raw.isBlank()) defaultProfiles else parse(raw).ifEmpty { defaultProfiles }
        cachedRawJson = raw
        cachedProfiles = parsed
        cachedActiveProfile = null
        return parsed
    }

    internal fun parse(raw: String): List<ZenoProfile> =
        runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    val emoji = obj.optString("emoji").ifBlank { "🌐" }
                    if (id.isNotEmpty() && name.isNotEmpty()) {
                        add(ZenoProfile(id, name, emoji))
                    }
                }
            }
        }.getOrDefault(emptyList())

    private fun save(context: Context, profiles: List<ZenoProfile>) {
        val arr = JSONArray()
        profiles.forEach { profile ->
            arr.put(
                JSONObject().apply {
                    put("id", profile.id)
                    put("name", profile.name)
                    put("emoji", profile.emoji)
                },
            )
        }
        val encoded = arr.toString()
        context.components.settings.zenoProfilesJson = encoded
        cachedRawJson = encoded
        cachedProfiles = profiles
        cachedActiveProfile = null
    }

    fun activeProfile(context: Context): ZenoProfile {
        val raw = context.components.settings.zenoProfilesJson
        val activeId = context.components.settings.zenoActiveProfileId
        val existing = cachedActiveProfile
        if (existing != null && cachedActiveId == activeId && cachedRawJson == raw) {
            return existing
        }
        val profiles = list(context)
        val resolved = profiles.firstOrNull { it.id == activeId } ?: profiles.first()
        cachedActiveId = activeId
        cachedActiveProfile = resolved
        return resolved
    }

    fun activeContextId(context: Context): String? = activeProfile(context).geckoContextId

    fun switchTo(context: Context, profileId: String): ZenoProfile {
        val profiles = list(context)
        val target = profiles.firstOrNull { it.id == profileId } ?: profiles.first()
        context.components.settings.zenoActiveProfileId = target.id
        cachedActiveId = target.id
        cachedActiveProfile = target
        // If there is already a tab belonging to this profile, select it; otherwise open a fresh tab in this profile.
        val store = context.components.core.store
        val matchingTab =
            store.state.tabs.lastOrNull { tab ->
                !tab.content.private && tab.contextId == target.geckoContextId
            }
        if (matchingTab != null) {
            context.components.useCases.tabsUseCases.selectTab(matchingTab.id)
        } else {
            context.components.useCases.tabsUseCases.addTab(
                url = "about:home",
                selectTab = true,
                contextId = target.geckoContextId,
            )
        }
        return target
    }

    fun create(context: Context, name: String, emoji: String = "✨"): ZenoProfile {
        val cleanName = name.trim().ifEmpty { "Profile" }
        val profile =
            ZenoProfile(
                id = UUID.randomUUID().toString().take(8),
                name = cleanName,
                emoji = emoji.ifBlank { "✨" },
            )
        val current = list(context)
        save(context, current + profile)
        return profile
    }

    fun rename(context: Context, profileId: String, newName: String) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return
        val updated = list(context).map { if (it.id == profileId) it.copy(name = cleanName) else it }
        save(context, updated)
    }

    fun delete(context: Context, profileId: String) {
        if (profileId == ZenoProfile.DEFAULT_ID) return
        val updated = list(context).filterNot { it.id == profileId }
        save(context, updated)
        if (context.components.settings.zenoActiveProfileId == profileId) {
            switchTo(context, ZenoProfile.DEFAULT_ID)
        }
    }

    fun belongsToActiveProfile(context: Context, tab: TabSessionState): Boolean {
        if (tab.content.private) return true
        return tab.contextId == activeContextId(context)
    }
}
