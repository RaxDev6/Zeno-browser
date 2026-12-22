/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A user-created named, expandable folder-like group of tabs in the Sidebar. */
data class ZenoTabGroup(
    val id: String,
    val name: String,
    val expanded: Boolean = true,
    val tabIds: List<String> = emptyList(),
)

/** Persistent store for Sidebar Tab Groups (used when Tab Grouping is enabled in Settings). */
class ZenoTabGroupsStore(
    private val prefs: SharedPreferences? = null,
) {
    private val mutableGroups = MutableStateFlow(load())
    val groups: StateFlow<List<ZenoTabGroup>> = mutableGroups.asStateFlow()

    fun createGroup(name: String, initialTabId: String? = null): ZenoTabGroup {
        val trimmed = name.trim().ifEmpty { return ZenoTabGroup("", "") }
        val group =
            ZenoTabGroup(
                id = UUID.randomUUID().toString(),
                name = trimmed,
                expanded = true,
                tabIds = listOfNotNull(initialTabId),
            )
        update { current ->
            val cleaned =
                if (initialTabId != null) {
                    current.map { it.copy(tabIds = it.tabIds - initialTabId) }
                } else {
                    current
                }
            cleaned + group
        }
        return group
    }

    fun renameGroup(groupId: String, name: String) {
        val trimmed = name.trim().ifEmpty { return }
        update { current ->
            current.map { if (it.id == groupId) it.copy(name = trimmed) else it }
        }
    }

    /** Deletes the group while keeping its tabs open (they become ungrouped). */
    fun deleteGroup(groupId: String) {
        update { current -> current.filterNot { it.id == groupId } }
    }

    fun toggleExpanded(groupId: String) {
        update { current ->
            current.map { if (it.id == groupId) it.copy(expanded = !it.expanded) else it }
        }
    }

    /** Moves [tabId] into [groupId], removing it from any previous group first. */
    fun addTabToGroup(groupId: String, tabId: String) {
        update { current ->
            current.map { group ->
                when {
                    group.id == groupId -> if (tabId in group.tabIds) group.copy(expanded = true) else group.copy(expanded = true, tabIds = group.tabIds + tabId)
                    tabId in group.tabIds -> group.copy(tabIds = group.tabIds - tabId)
                    else -> group
                }
            }
        }
    }

    fun removeTabFromGroup(tabId: String) {
        update { current ->
            current.map { if (tabId in it.tabIds) it.copy(tabIds = it.tabIds - tabId) else it }
        }
    }

    /** Drops tab IDs that are no longer open so deleted tabs don't linger in group metadata. */
    fun pruneClosedTabs(openTabIds: Set<String>) {
        val current = mutableGroups.value
        val pruned = current.map { group -> group.copy(tabIds = group.tabIds.filter { it in openTabIds }) }
        if (pruned != current) {
            mutableGroups.value = pruned
            save(pruned)
        }
    }

    private fun update(transform: (List<ZenoTabGroup>) -> List<ZenoTabGroup>) {
        val next = transform(mutableGroups.value)
        mutableGroups.value = next
        save(next)
    }

    private fun load(): List<ZenoTabGroup> {
        val raw = prefs?.getString(KEY_GROUPS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val seenGroupIds = mutableSetOf<String>()
            val seenTabIds = mutableSetOf<String>()
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() && seenGroupIds.add(it) } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val expanded = obj.optBoolean("expanded", true)
                    val tabsArray = obj.optJSONArray("tabIds") ?: JSONArray()
                    val tabIds =
                        buildList {
                            for (j in 0 until tabsArray.length()) {
                                tabsArray.optString(j)
                                    .takeIf { it.isNotBlank() && seenTabIds.add(it) }
                                    ?.let(::add)
                            }
                        }
                    add(ZenoTabGroup(id = id, name = name, expanded = expanded, tabIds = tabIds))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun save(list: List<ZenoTabGroup>) {
        val editor = prefs?.edit() ?: return
        runCatching {
            val array = JSONArray()
            list.forEach { group ->
                val tabsArray = JSONArray()
                group.tabIds.distinct().forEach { tabsArray.put(it) }
                array.put(
                    JSONObject()
                        .put("id", group.id)
                        .put("name", group.name)
                        .put("expanded", group.expanded)
                        .put("tabIds", tabsArray),
                )
            }
            editor.putString(KEY_GROUPS, array.toString()).apply()
        }
    }

    private companion object {
        const val KEY_GROUPS = "zeno_tab_groups_json"
    }
}

object PreferencesZenoTabGroupsStore {
    private const val PREFS = "zeno_tab_groups"

    @Volatile private var instance: ZenoTabGroupsStore? = null

    fun get(context: Context): ZenoTabGroupsStore =
        instance ?: synchronized(this) {
            instance ?: allowDiskReads {
                ZenoTabGroupsStore(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE))
            }.also { instance = it }
        }
}
