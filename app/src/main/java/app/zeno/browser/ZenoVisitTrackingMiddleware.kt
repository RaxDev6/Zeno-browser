/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import mozilla.components.browser.state.action.BrowserAction
import mozilla.components.browser.state.action.ContentAction
import mozilla.components.browser.state.action.TabListAction
import mozilla.components.browser.state.selector.findNormalTab
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.lib.state.Middleware
import mozilla.components.lib.state.Store

/**
 * Tracks successful normal-tab website loads into [ZenoHomeSitesStore] so Frequently Visited
 * accurately ranks domains visited 2+ times. Disk/lock work runs off the main thread.
 */
class ZenoVisitTrackingMiddleware(
    private val context: Context,
) : Middleware<BrowserState, BrowserAction> {
    private val appContext = context.applicationContext
    private val lastRecordedUrlByTab = ConcurrentHashMap<String, String>()
    private val backgroundExecutor =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "zeno-visit-tracking").apply { isDaemon = true }
        }

    override fun invoke(
        store: Store<BrowserState, BrowserAction>,
        next: (BrowserAction) -> Unit,
        action: BrowserAction,
    ) {
        next(action)

        when (action) {
            is ContentAction.UpdateUrlAction -> {
                if (lastRecordedUrlByTab[action.sessionId] != action.url) {
                    lastRecordedUrlByTab.remove(action.sessionId)
                }
            }
            is ContentAction.UpdateLoadingStateAction -> {
                if (!action.loading) {
                    val tab = store.state.findNormalTab(action.sessionId) ?: return
                    val url = tab.content.url
                    if (tab.content.progress < 100) return
                    if (!ZenoHomeSitesStore.isTrackableWebUrl(url)) return
                    if (ZenoHomeSitesStore.consumeFailedNavigation(url)) return
                    val previous = lastRecordedUrlByTab.put(action.sessionId, url)
                    if (previous != url) {
                        val title = tab.content.title
                        backgroundExecutor.execute {
                            ZenoHomeSitesStore.recordVisit(appContext, url, title)
                        }
                    }
                }
            }
            is ContentAction.UpdateTitleAction -> {
                val tab = store.state.findNormalTab(action.sessionId) ?: return
                val title = action.title
                if (title.isNotBlank()) {
                    val url = tab.content.url
                    backgroundExecutor.execute {
                        ZenoHomeSitesStore.updateVisitTitle(appContext, url, title)
                    }
                }
            }
            is TabListAction.RemoveTabAction -> {
                lastRecordedUrlByTab.remove(action.tabId)
            }
            is TabListAction.RemoveTabsAction -> {
                action.tabIds.forEach { lastRecordedUrlByTab.remove(it) }
            }
            else -> Unit
        }
    }
}
