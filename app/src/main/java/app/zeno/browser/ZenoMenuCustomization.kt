/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Identifiers for customizable items in Zeno's 3-dot main menu.
 *
 * Items with [hideable] set to `false` can still be reordered, but cannot be hidden
 * so users can never lock themselves out of core navigation or settings.
 */
enum class ZenoMenuItemId(
    val key: String,
    val hideable: Boolean = true,
) {
    BOOKMARK("bookmark"),
    FIND_IN_PAGE("find_in_page"),
    DESKTOP_SITE("desktop_site"),
    EXTENSIONS("extensions"),
    MORE("more"),
    LIBRARY("library"),
    ZENO_CONTROLS("zeno_controls"),
    MEDIA("media"),
    ACCOUNT("account"),
    SETTINGS("settings", hideable = false),
    ;

    companion object {
        fun fromKey(key: String): ZenoMenuItemId? = entries.find { it.key == key }
    }
}

/** Snapshot of the user's persisted 3-dot menu order and hidden items. */
data class ZenoMenuCustomizationState(
    val order: List<ZenoMenuItemId> = ZenoMenuCustomization.DEFAULT_ORDER,
    val hidden: Set<ZenoMenuItemId> = emptySet(),
) {
    fun isVisible(id: ZenoMenuItemId): Boolean = !id.hideable || id !in hidden
}

/**
 * Persists custom 3-dot menu ordering and visibility in local [SharedPreferences]
 * and broadcasts updates immediately via [state] so the open menu reflects changes live.
 */
object ZenoMenuCustomization {
    private const val PREFS_NAME = "zeno_menu_customization"
    private const val KEY_ORDER = "menu_item_order"
    private const val KEY_HIDDEN = "menu_hidden_items"

    val DEFAULT_ORDER: List<ZenoMenuItemId> = ZenoMenuItemId.entries.toList()

    private val _state = MutableStateFlow(ZenoMenuCustomizationState())
    val state: StateFlow<ZenoMenuCustomizationState> = _state.asStateFlow()

    @Volatile
    private var loaded = false

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun ensureLoaded(context: Context) {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val (mergedOrder, savedHidden) = allowDiskReads {
                        val sp = prefs(context)
                        val savedOrder =
                            sp.getString(KEY_ORDER, null)
                                ?.split(',')
                                ?.mapNotNull { ZenoMenuItemId.fromKey(it.trim()) }
                                ?.distinct()
                                .orEmpty()
                        val order =
                            buildList {
                                addAll(savedOrder)
                                DEFAULT_ORDER.forEach { if (it !in this) add(it) }
                            }
                        val hidden =
                            sp.getStringSet(KEY_HIDDEN, emptySet())
                                .orEmpty()
                                .mapNotNull { ZenoMenuItemId.fromKey(it) }
                                .filter { it.hideable }
                                .toSet()
                        order to hidden
                    }

                    _state.value =
                        ZenoMenuCustomizationState(
                            order = mergedOrder,
                            hidden = savedHidden,
                        )
                    loaded = true
                }
            }
        }
    }

    fun moveItem(
        context: Context,
        fromIndex: Int,
        toIndex: Int,
    ) {
        ensureLoaded(context)
        val current = _state.value
        val list = current.order.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        val updated = current.copy(order = list)
        _state.value = updated
        persist(context, updated)
    }

    fun setItemVisible(
        context: Context,
        id: ZenoMenuItemId,
        visible: Boolean,
    ) {
        if (!id.hideable) return
        ensureLoaded(context)
        val current = _state.value
        val updatedHidden =
            if (visible) {
                current.hidden - id
            } else {
                current.hidden + id
            }
        if (updatedHidden == current.hidden) return
        val updated = current.copy(hidden = updatedHidden)
        _state.value = updated
        persist(context, updated)
    }

    fun restoreDefaults(context: Context) {
        val updated =
            ZenoMenuCustomizationState(
                order = DEFAULT_ORDER,
                hidden = emptySet(),
            )
        _state.value = updated
        loaded = true
        prefs(context)
            .edit()
            .remove(KEY_ORDER)
            .remove(KEY_HIDDEN)
            .apply()
    }

    private fun persist(
        context: Context,
        state: ZenoMenuCustomizationState,
    ) {
        prefs(context)
            .edit()
            .putString(KEY_ORDER, state.order.joinToString(",") { it.key })
            .putStringSet(KEY_HIDDEN, state.hidden.map { it.key }.toSet())
            .apply()
    }
}
