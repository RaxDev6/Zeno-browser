/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import androidx.compose.ui.graphics.Color
import app.zeno.browser.theme.SpaceAccents
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.concept.engine.utils.ABOUT_HOME_URL
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components

/**
 * A Zeno Workspace (upgraded from legacy Browser Profiles).
 *
 * Each workspace owns an isolated tab collection and maps to a dedicated GeckoView [contextId]
 * (except [DEFAULT_ID], which uses `null` to preserve compatibility with existing tabs, cookies,
 * and login sessions during migration).
 *
 * The [emoji] property is kept only for JSON migration compatibility and is never displayed.
 */
data class ZenoProfile(
    val id: String,
    val name: String,
    val emoji: String = "",
    val icon: String = "",
    val accent: String = DEFAULT_SPACE_ACCENT,
    val lastSelectedTabId: String? = null,
) {
    /** GeckoView session contextId for cookie/storage isolation; null for the default Personal workspace. */
    val geckoContextId: String?
        get() = if (id == DEFAULT_ID) null else "$PROFILE_CONTEXT_PREFIX$id"

    val effectiveIconKey: String
        get() = icon.ifBlank {
            when {
                id == DEFAULT_ID || name.equals("Personal", ignoreCase = true) -> "user"
                id == "work" || name.equals("Work", ignoreCase = true) -> "briefcase"
                else -> "globe"
            }
        }

    val effectiveAccentKey: String
        get() = accent.ifBlank { DEFAULT_SPACE_ACCENT }

    companion object {
        const val DEFAULT_ID = "personal"
        const val PROFILE_CONTEXT_PREFIX = "zeno-profile-"
    }
}

/**
 * A Container identity inside Zeno Workspaces.
 *
 * Each container maps to a dedicated GeckoView [contextId] (`"zeno-container-<id>"`), isolating
 * cookies, localStorage, IndexedDB, and Google / website login sessions while allowing the tab
 * to live inside any workspace.
 */
data class ZenoContainer(
    val id: String,
    val name: String,
    val icon: String = "layers",
    val accent: String = "claude_sky_blue",
) {
    val geckoContextId: String
        get() = "$CONTAINER_CONTEXT_PREFIX$id"

    companion object {
        const val CONTAINER_CONTEXT_PREFIX = "zeno-container-"
    }
}

/**
 * Curated Lucide / Zen vector icons for Workspaces and Containers (zero emojis).
 */
data class WorkspaceIconOption(
    val key: String,
    val label: String,
    val drawableRes: Int,
)

/**
 * Manager for Zeno Workspaces and Container Tabs.
 *
 * Reuses GeckoView's native `contextId` infrastructure so cookies, storage, and login sessions
 * stay strictly isolated per workspace and per container, while preserving all existing profile
 * data on upgrade.
 */
object ZenoProfiles {
    val iconOptions: List<WorkspaceIconOption> =
        listOf(
            WorkspaceIconOption("user", "Personal", R.drawable.zeno_ic_profile_user_24),
            WorkspaceIconOption("briefcase", "Work", R.drawable.zeno_zen_briefcase),
            WorkspaceIconOption("globe", "Web", R.drawable.zeno_ic_profile_globe_24),
            WorkspaceIconOption("code", "Code", R.drawable.zeno_zen_code),
            WorkspaceIconOption("layers", "Layers", R.drawable.zeno_zen_layers),
            WorkspaceIconOption("book", "Research", R.drawable.zeno_zen_book),
            WorkspaceIconOption("school", "Study", R.drawable.zeno_zen_school),
            WorkspaceIconOption("palette", "Design", R.drawable.zeno_zen_palette),
            WorkspaceIconOption("rocket", "Launch", R.drawable.zeno_zen_rocket),
            WorkspaceIconOption("terminal", "Dev", R.drawable.zeno_zen_terminal),
            WorkspaceIconOption("basket", "Shopping", R.drawable.zeno_zen_basket),
            WorkspaceIconOption("lock-closed", "Banking", R.drawable.zeno_zen_lock_closed),
            WorkspaceIconOption("chat", "Social", R.drawable.zeno_zen_chat),
            WorkspaceIconOption("mail", "Mail", R.drawable.zeno_zen_mail),
            WorkspaceIconOption("star", "Focus", R.drawable.zeno_zen_star),
            WorkspaceIconOption("leaf", "Calm", R.drawable.zeno_zen_leaf),
        )

    private val defaultProfiles =
        listOf(
            ZenoProfile(
                id = ZenoProfile.DEFAULT_ID,
                name = "Personal",
                icon = "user",
                accent = "claude_clay",
            ),
            ZenoProfile(
                id = "work",
                name = "Work",
                icon = "briefcase",
                accent = "claude_sky_blue",
            ),
        )

    val defaultContainers =
        listOf(
            ZenoContainer("personal", "Personal", icon = "user", accent = "claude_sky_blue"),
            ZenoContainer("work", "Work", icon = "briefcase", accent = "chatgpt_emerald"),
            ZenoContainer("shopping", "Shopping", icon = "basket", accent = "soft_amber"),
            ZenoContainer("banking", "Banking", icon = "lock-closed", accent = "midnight_indigo"),
            ZenoContainer("social", "Social", icon = "chat", accent = "rose_pink"),
        )

    /** Curated accent keys offered in Workspace and Container pickers. */
    val accentKeys: List<String> =
        listOf(
            "claude_clay",
            "claude_sky_blue",
            "chatgpt_emerald",
            "soft_electric_violet",
            "soft_amber",
            "arc_blue",
            "mint_teal",
            "rose_pink",
            "peach_coral",
            "sage_green",
            "ocean_teal",
            "midnight_indigo",
        )

    private val _workspacesFlow = MutableStateFlow(defaultProfiles)
    val workspacesFlow: StateFlow<List<ZenoProfile>> = _workspacesFlow.asStateFlow()

    private val _activeWorkspaceIdFlow = MutableStateFlow(ZenoProfile.DEFAULT_ID)
    val activeWorkspaceIdFlow: StateFlow<String> = _activeWorkspaceIdFlow.asStateFlow()

    private val _containersFlow = MutableStateFlow(defaultContainers)
    val containersFlow: StateFlow<List<ZenoContainer>> = _containersFlow.asStateFlow()

    private val _assignmentsFlow = MutableStateFlow<Map<String, String>>(emptyMap())
    val assignmentsFlow: StateFlow<Map<String, String>> = _assignmentsFlow.asStateFlow()

    @Volatile
    private var loaded = false

    @Volatile
    private var cachedRawJson: String? = null

    @Volatile
    private var cachedProfiles: List<ZenoProfile> = defaultProfiles

    @Volatile
    private var cachedActiveId: String? = null

    @Volatile
    private var cachedActiveProfile: ZenoProfile? = null

    @Volatile
    private var cachedContainersRaw: String? = null

    @Volatile
    private var cachedContainers: List<ZenoContainer> = defaultContainers

    @Volatile
    private var cachedAssignmentsRaw: String? = null

    @Volatile
    private var cachedAssignments: Map<String, String> = emptyMap()

    /** Ensures all in-memory StateFlows match persisted settings (safe to call repeatedly). */
    fun ensureLoaded(context: Context) {
        if (loaded) return
        list(context)
        activeProfile(context)
        listContainers(context)
        assignments(context)
        loaded = true
    }

    /** Maps a workspace to a minimal Lucide-style vector drawable (no emojis). */
    fun iconResFor(profile: ZenoProfile): Int = iconResForKey(profile.effectiveIconKey)

    /** Maps a container to a minimal Lucide-style vector drawable (no emojis). */
    fun iconResFor(container: ZenoContainer): Int = iconResForKey(container.icon)

    fun iconResForKey(iconKey: String): Int =
        iconOptions.firstOrNull { it.key == iconKey }?.drawableRes
            ?: ZenIcons.all[iconKey]
            ?: R.drawable.zeno_ic_profile_globe_24

    fun accentColorOf(accentKey: String?): Color = SpaceAccents.of(accentKey).light

    fun list(context: Context): List<ZenoProfile> {
        val raw = context.components.settings.zenoProfilesJson
        if (raw == cachedRawJson) return cachedProfiles
        val parsed = if (raw.isBlank()) defaultProfiles else parse(raw).ifEmpty { defaultProfiles }
        // Guarantee the default workspace always exists at a stable ID for migration safety.
        val normalized =
            if (parsed.any { it.id == ZenoProfile.DEFAULT_ID }) {
                parsed
            } else {
                listOf(defaultProfiles.first()) + parsed
            }
        cachedRawJson = raw
        cachedProfiles = normalized
        cachedActiveProfile = null
        _workspacesFlow.value = normalized
        return normalized
    }

    internal fun parse(raw: String): List<ZenoProfile> =
        runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    val icon = obj.optString("icon").trim()
                    val accent = obj.optString("accent").trim().ifEmpty {
                        when (id) {
                            ZenoProfile.DEFAULT_ID -> "claude_clay"
                            "work" -> "claude_sky_blue"
                            else -> DEFAULT_SPACE_ACCENT
                        }
                    }
                    val lastTabId = obj.optString("lastSelectedTabId").trim().ifEmpty { null }
                    if (id.isNotEmpty() && name.isNotEmpty()) {
                        add(
                            ZenoProfile(
                                id = id,
                                name = name,
                                emoji = "", // Legacy emojis stripped on load.
                                icon = icon,
                                accent = accent,
                                lastSelectedTabId = lastTabId,
                            ),
                        )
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
                    put("emoji", "")
                    put("icon", profile.effectiveIconKey)
                    put("accent", profile.effectiveAccentKey)
                    profile.lastSelectedTabId?.let { put("lastSelectedTabId", it) }
                },
            )
        }
        val encoded = arr.toString()
        context.components.settings.zenoProfilesJson = encoded
        cachedRawJson = encoded
        cachedProfiles = profiles
        cachedActiveProfile = null
        _workspacesFlow.value = profiles
    }

    fun listContainers(context: Context): List<ZenoContainer> {
        val raw = context.components.settings.zenoContainersJson
        if (raw == cachedContainersRaw) return cachedContainers
        val parsed = if (raw.isBlank()) defaultContainers else parseContainers(raw).ifEmpty { defaultContainers }
        cachedContainersRaw = raw
        cachedContainers = parsed
        _containersFlow.value = parsed
        return parsed
    }

    internal fun parseContainers(raw: String): List<ZenoContainer> =
        runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    val icon = obj.optString("icon").trim().ifEmpty { "layers" }
                    val accent = obj.optString("accent").trim().ifEmpty { "claude_sky_blue" }
                    if (id.isNotEmpty() && name.isNotEmpty()) {
                        add(ZenoContainer(id = id, name = name, icon = icon, accent = accent))
                    }
                }
            }
        }.getOrDefault(emptyList())

    private fun saveContainers(context: Context, containers: List<ZenoContainer>) {
        val arr = JSONArray()
        containers.forEach { container ->
            arr.put(
                JSONObject().apply {
                    put("id", container.id)
                    put("name", container.name)
                    put("icon", container.icon)
                    put("accent", container.accent)
                },
            )
        }
        val encoded = arr.toString()
        context.components.settings.zenoContainersJson = encoded
        cachedContainersRaw = encoded
        cachedContainers = containers
        _containersFlow.value = containers
    }

    fun createContainer(
        context: Context,
        name: String,
        icon: String = "layers",
        accent: String = "claude_sky_blue",
    ): ZenoContainer {
        val cleanName = name.trim().ifEmpty { "Container" }
        val container =
            ZenoContainer(
                id = UUID.randomUUID().toString().take(8),
                name = cleanName,
                icon = icon.ifBlank { "layers" },
                accent = accent.ifBlank { "claude_sky_blue" },
            )
        saveContainers(context, listContainers(context) + container)
        return container
    }

    fun deleteContainer(context: Context, containerId: String) {
        val target = listContainers(context).firstOrNull { it.id == containerId } ?: return
        val updated = listContainers(context).filterNot { it.id == containerId }
        if (updated.isEmpty()) return
        // Close tabs that were using this deleted container so none are left orphaned.
        val store = context.components.core.store
        val orphanedIds =
            store.state.tabs
                .filter { !it.content.private && it.contextId == target.geckoContextId }
                .map { it.id }
        if (orphanedIds.isNotEmpty()) {
            context.components.useCases.tabsUseCases.removeTabs(orphanedIds)
            removeAssignmentsForTabs(context, orphanedIds.toSet())
        }
        saveContainers(context, updated)
    }

    /** Resolves the container attached to [tab], if any. */
    fun containerOf(context: Context, tab: TabSessionState): ZenoContainer? =
        containerOfContextId(tab.contextId, listContainers(context))

    fun containerOfContextId(
        contextId: String?,
        containers: List<ZenoContainer>,
    ): ZenoContainer? {
        if (contextId == null || !contextId.startsWith(ZenoContainer.CONTAINER_CONTEXT_PREFIX)) return null
        val id = contextId.removePrefix(ZenoContainer.CONTAINER_CONTEXT_PREFIX)
        return containers.firstOrNull { it.id == id }
    }

    fun assignments(context: Context): Map<String, String> {
        val raw = context.components.settings.zenoWorkspaceAssignmentsJson
        if (raw == cachedAssignmentsRaw) return cachedAssignments
        val parsed =
            runCatching {
                val obj = JSONObject(raw)
                buildMap {
                    obj.keys().forEach { key ->
                        val wsId = obj.optString(key).trim()
                        if (key.isNotBlank() && wsId.isNotBlank()) {
                            put(key, wsId)
                        }
                    }
                }
            }.getOrDefault(emptyMap())
        cachedAssignmentsRaw = raw
        cachedAssignments = parsed
        _assignmentsFlow.value = parsed
        return parsed
    }

    private fun saveAssignments(context: Context, map: Map<String, String>) {
        val obj = JSONObject()
        map.forEach { (tabId, wsId) -> obj.put(tabId, wsId) }
        val encoded = obj.toString()
        context.components.settings.zenoWorkspaceAssignmentsJson = encoded
        cachedAssignmentsRaw = encoded
        cachedAssignments = map
        _assignmentsFlow.value = map
    }

    fun assignTabToWorkspace(context: Context, tabId: String, workspaceId: String) {
        val current = assignments(context)
        if (current[tabId] == workspaceId) return
        saveAssignments(context, current + (tabId to workspaceId))
    }

    private fun removeAssignmentsForTabs(context: Context, tabIds: Set<String>) {
        val current = assignments(context)
        val filtered = current.filterKeys { it !in tabIds }
        if (filtered.size != current.size) {
            saveAssignments(context, filtered)
        }
    }

    /** Removes stale assignments for tabs that no longer exist. */
    fun pruneAssignments(context: Context, liveTabIds: Set<String>) {
        val current = assignments(context)
        val filtered = current.filterKeys { it in liveTabIds }
        if (filtered.size != current.size) {
            saveAssignments(context, filtered)
        }
    }

    /**
     * Resolves the owning workspace ID of [tab].
     *
     * Private tabs return `null` so they never mix with normal workspaces.
     * Existing tabs from legacy Browser Profiles map automatically via `contextId`.
     */
    fun workspaceIdOf(
        tab: TabSessionState,
        workspaces: List<ZenoProfile>,
        assignments: Map<String, String>,
    ): String? {
        if (tab.content.private) return null
        val assigned = assignments[tab.id]
        if (assigned != null && workspaces.any { it.id == assigned }) return assigned
        val ctx = tab.contextId
        if (ctx != null && ctx.startsWith(ZenoProfile.PROFILE_CONTEXT_PREFIX)) {
            val id = ctx.removePrefix(ZenoProfile.PROFILE_CONTEXT_PREFIX)
            if (workspaces.any { it.id == id }) return id
        }
        return ZenoProfile.DEFAULT_ID
    }

    /** Pure filter predicate usable from `SidebarState.toSidebarUiState`. */
    fun belongsToWorkspace(
        tab: TabSessionState,
        workspaceId: String,
        workspaces: List<ZenoProfile>,
        assignments: Map<String, String>,
    ): Boolean {
        if (tab.content.private) return true
        return workspaceIdOf(tab, workspaces, assignments) == workspaceId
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
        cachedActiveId = resolved.id
        cachedActiveProfile = resolved
        _activeWorkspaceIdFlow.value = resolved.id
        return resolved
    }

    fun activeContextId(context: Context): String? = activeProfile(context).geckoContextId

    /** Returns the number of open non-private tabs belonging to [workspaceId]. */
    fun tabCountFor(
        workspaceId: String,
        tabs: List<TabSessionState>,
        workspaces: List<ZenoProfile>,
        assignments: Map<String, String>,
    ): Int =
        tabs.count { tab ->
            !tab.content.private && workspaceIdOf(tab, workspaces, assignments) == workspaceId
        }

    fun switchTo(context: Context, profileId: String): ZenoProfile {
        val profiles = list(context)
        val previous = activeProfile(context)
        val target = profiles.firstOrNull { it.id == profileId } ?: profiles.first()
        val store = context.components.core.store
        val currentAssignments = assignments(context)

        // Remember the currently selected tab of the outgoing workspace so returning restores it.
        val selectedId = store.state.selectedTabId
        val selectedTab = selectedId?.let { id -> store.state.tabs.firstOrNull { it.id == id } }
        val updatedProfiles =
            if (selectedTab != null && !selectedTab.content.private &&
                workspaceIdOf(selectedTab, profiles, currentAssignments) == previous.id
            ) {
                profiles.map {
                    if (it.id == previous.id) it.copy(lastSelectedTabId = selectedTab.id) else it
                }.also { save(context, it) }
            } else {
                profiles
            }

        context.components.settings.zenoActiveProfileId = target.id
        cachedActiveId = target.id
        val resolvedTarget = updatedProfiles.firstOrNull { it.id == target.id } ?: target
        cachedActiveProfile = resolvedTarget
        _activeWorkspaceIdFlow.value = resolvedTarget.id

        // Restore the target workspace's remembered tab, else its most recently accessed tab, else open home.
        val matchingTabs =
            store.state.tabs.filter { tab ->
                !tab.content.private && workspaceIdOf(tab, updatedProfiles, currentAssignments) == resolvedTarget.id
            }
        val targetTab =
            matchingTabs.firstOrNull { it.id == resolvedTarget.lastSelectedTabId }
                ?: matchingTabs.filterNot { it.content.url.equals(ABOUT_HOME_URL, ignoreCase = true) }
                    .maxByOrNull { it.lastAccess }
                ?: matchingTabs.lastOrNull()

        if (targetTab != null) {
            context.components.useCases.tabsUseCases.selectTab(targetTab.id)
        } else {
            val newTabId =
                context.components.useCases.tabsUseCases.addTab(
                    url = ABOUT_HOME_URL,
                    selectTab = true,
                    contextId = resolvedTarget.geckoContextId,
                )
            assignTabToWorkspace(context, newTabId, resolvedTarget.id)
        }
        return resolvedTarget
    }

    /** Opens a new tab in the specified [containerId] while keeping it inside [workspaceId]. */
    fun openTabInContainer(
        context: Context,
        url: String,
        containerId: String,
        workspaceId: String = activeProfile(context).id,
        selectTab: Boolean = true,
    ): String? {
        val container = listContainers(context).firstOrNull { it.id == containerId } ?: return null
        val newTabId =
            context.components.useCases.tabsUseCases.addTab(
                url = url,
                selectTab = selectTab,
                private = false,
                contextId = container.geckoContextId,
            )
        assignTabToWorkspace(context, newTabId, workspaceId)
        return newTabId
    }

    /**
     * Re-opens [tab] inside [containerId] (or `null` for the workspace's default identity),
     * preserving workspace ownership and closing the previous tab so there are no duplicates.
     */
    fun assignTabToContainer(
        context: Context,
        tab: TabSessionState,
        containerId: String?,
    ) {
        if (tab.content.private) return
        val workspaces = list(context)
        val currentAssignments = assignments(context)
        val wsId = workspaceIdOf(tab, workspaces, currentAssignments) ?: activeProfile(context).id
        val workspace = workspaces.firstOrNull { it.id == wsId } ?: activeProfile(context)
        val targetContextId =
            if (containerId == null) {
                workspace.geckoContextId
            } else {
                listContainers(context).firstOrNull { it.id == containerId }?.geckoContextId ?: workspace.geckoContextId
            }
        if (tab.contextId == targetContextId) return
        val newTabId =
            context.components.useCases.tabsUseCases.addTab(
                url = tab.content.url,
                selectTab = tab.id == context.components.core.store.state.selectedTabId,
                private = false,
                contextId = targetContextId,
            )
        assignTabToWorkspace(context, newTabId, wsId)
        context.components.useCases.tabsUseCases.removeTab(tab.id)
        removeAssignmentsForTabs(context, setOf(tab.id))
    }

    fun create(
        context: Context,
        name: String,
        emoji: String = "",
        icon: String = "globe",
        accent: String = DEFAULT_SPACE_ACCENT,
    ): ZenoProfile {
        val cleanName = name.trim().ifEmpty { "Workspace" }
        val profile =
            ZenoProfile(
                id = UUID.randomUUID().toString().take(8),
                name = cleanName,
                emoji = "",
                icon = icon.ifBlank { "globe" },
                accent = accent.ifBlank { DEFAULT_SPACE_ACCENT },
            )
        val current = list(context)
        save(context, current + profile)
        return profile
    }

    fun update(
        context: Context,
        profileId: String,
        newName: String,
        newIcon: String? = null,
        newAccent: String? = null,
    ) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return
        val updated =
            list(context).map { existing ->
                if (existing.id == profileId) {
                    existing.copy(
                        name = cleanName,
                        icon = newIcon?.ifBlank { existing.effectiveIconKey } ?: existing.effectiveIconKey,
                        accent = newAccent?.ifBlank { existing.effectiveAccentKey } ?: existing.effectiveAccentKey,
                    )
                } else {
                    existing
                }
            }
        save(context, updated)
    }

    fun rename(context: Context, profileId: String, newName: String) {
        update(context, profileId, newName)
    }

    fun delete(context: Context, profileId: String) {
        if (profileId == ZenoProfile.DEFAULT_ID) return
        val profiles = list(context)
        val currentAssignments = assignments(context)
        val store = context.components.core.store

        // Collect every non-private tab owned by this workspace so none are orphaned.
        val orphanedTabIds =
            store.state.tabs
                .filter { tab -> !tab.content.private && workspaceIdOf(tab, profiles, currentAssignments) == profileId }
                .map { it.id }

        val updatedProfiles = profiles.filterNot { it.id == profileId }
        val updatedAssignments = currentAssignments.filterValues { it != profileId }

        save(context, updatedProfiles)
        if (updatedAssignments.size != currentAssignments.size) {
            saveAssignments(context, updatedAssignments)
        }

        if (context.components.settings.zenoActiveProfileId == profileId) {
            switchTo(context, ZenoProfile.DEFAULT_ID)
        }

        if (orphanedTabIds.isNotEmpty()) {
            context.components.useCases.tabsUseCases.removeTabs(orphanedTabIds)
        }
    }

    fun belongsToActiveProfile(context: Context, tab: TabSessionState): Boolean {
        if (tab.content.private) return true
        val profiles = list(context)
        val active = activeProfile(context)
        return workspaceIdOf(tab, profiles, assignments(context)) == active.id
    }
}
