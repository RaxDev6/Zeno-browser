/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import java.util.concurrent.Executors

/**
 * The tabs put to sleep by Unload or Auto-Sleep (ticket 46), persisted so a cold start opens with
 * their marks already in place instead of showing every tab awake and unloading them again. Tab
 * ids survive restarts (the session restore keeps them), so the set still names the same tabs.
 */
object SleepingTabsStore {
    private const val PREFS = "zeno_sleeping_tabs"
    private const val KEY = "tabs"
    private val ioExecutor =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "zeno-sleeping-tabs-io").apply { isDaemon = true }
        }

    /** The sleeping tab ids saved on this device; empty when none were saved. */
    fun load(context: Context): Set<String> =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet())
            ?.toSet()
            .orEmpty()

    /** Saves [ids] as the sleeping tabs; called whenever a tab sleeps or wakes. */
    fun save(
        context: Context,
        ids: Set<String>,
    ) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY, ids)
            .apply()
    }

    /** Saves a snapshot of [ids] off the main thread so tab switches never block UI. */
    fun saveAsync(
        context: Context,
        ids: Set<String>,
    ) {
        val appContext = context.applicationContext
        val snapshot = ids.toSet()
        ioExecutor.execute {
            save(appContext, snapshot)
        }
    }
}
