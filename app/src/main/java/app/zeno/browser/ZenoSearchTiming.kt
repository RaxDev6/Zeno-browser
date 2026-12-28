/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mozilla.components.browser.state.action.BrowserAction
import mozilla.components.browser.state.action.ContentAction
import mozilla.components.browser.state.action.EngineAction
import mozilla.components.browser.state.action.TabListAction
import mozilla.components.browser.state.selector.findTab
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.concept.engine.utils.ABOUT_HOME_URL
import mozilla.components.lib.state.Middleware
import mozilla.components.lib.state.Store

/**
 * Lightweight, release-safe search navigation timing logs and instant pending-navigation state.
 *
 * Uses [Log.i] so entries survive R8's `-assumenosideeffects` rule stripping `Log.v` / `Log.d`
 * in release builds. Filter with: `adb logcat -s ZenoSearchTiming:I`.
 */
object ZenoSearchTiming {
    const val TAG = "ZenoSearchTiming"

    /** Shown immediately in the address bar while Gecko starts the navigation. */
    data class PendingNavigation(
        val displayText: String,
        val startedAtMs: Long,
        val searchId: Int,
    )

    private val searchCounter = AtomicInteger(0)
    private val activeSearchId = AtomicInteger(0)
    private val activeStartMs = AtomicLong(0L)
    private val activeTabId = java.util.concurrent.atomic.AtomicReference<String?>(null)
    private val loggedPageStartFor = AtomicInteger(0)
    private val loggedFcpFor = AtomicInteger(0)
    private val loggedPageStopFor = AtomicInteger(0)

    private val _pendingNavigation = MutableStateFlow<PendingNavigation?>(null)

    /** Non-null between Enter tap / load dispatch and the page's first paint (or stop). */
    val pendingNavigation: StateFlow<PendingNavigation?> = _pendingNavigation.asStateFlow()

    /** Records the moment the user commits a search or URL from an address bar or pop-up. */
    fun onEnterTap(rawInput: String, source: String) {
        val text = rawInput.trim()
        if (text.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        val id = searchCounter.incrementAndGet()
        activeSearchId.set(id)
        activeStartMs.set(now)
        activeTabId.set(null)
        val kind = if (id == 1) "cold" else "warm"
        _pendingNavigation.value = PendingNavigation(displayText = text, startedAtMs = now, searchId = id)
        Log.i(TAG, "ENTER_TAP #$id ($kind) source=$source query=\"${sanitizeForLog(text)}\" t=0ms")
    }

    /** Records dispatch of [org.mozilla.fenix.components.usecases.FenixBrowserUseCases.loadUrlOrSearch]. */
    fun onLoadUrl(target: String, newTab: Boolean, isPrivate: Boolean) {
        val now = SystemClock.elapsedRealtime()
        var id = activeSearchId.get()
        var start = activeStartMs.get()
        if (id == 0 || start == 0L || now - start > STALE_WINDOW_MS) {
            id = searchCounter.incrementAndGet()
            activeSearchId.set(id)
            activeStartMs.set(now)
            activeTabId.set(null)
            start = now
            val text = target.trim()
            if (text.isNotEmpty()) {
                _pendingNavigation.value = PendingNavigation(displayText = text, startedAtMs = now, searchId = id)
            }
        }
        val kind = if (id == 1) "cold" else "warm"
        val elapsed = (now - start).coerceAtLeast(0L)
        Log.i(TAG, "LOAD_URL #$id ($kind) newTab=$newTab private=$isPrivate +${elapsed}ms")
    }

    internal fun onPageStart(tabId: String, url: String) {
        val id = activeSearchId.get()
        val start = activeStartMs.get()
        if (id == 0 || start == 0L) return
        val now = SystemClock.elapsedRealtime()
        if (now - start > STALE_WINDOW_MS) return
        if (activeTabId.get() == null) {
            activeTabId.compareAndSet(null, tabId)
        }
        if (activeTabId.get() != tabId) return
        if (loggedPageStartFor.getAndSet(id) == id) return
        Log.i(TAG, "PAGE_START #$id tab=$tabId +${(now - start).coerceAtLeast(0L)}ms url=${sanitizeForLog(url)}")
    }

    internal fun onFirstContentfulPaint(tabId: String, url: String) {
        val id = activeSearchId.get()
        val start = activeStartMs.get()
        if (id == 0 || start == 0L) return
        val now = SystemClock.elapsedRealtime()
        if (now - start > STALE_WINDOW_MS) return
        if (activeTabId.get() != null && activeTabId.get() != tabId) return
        if (loggedFcpFor.getAndSet(id) == id) return
        Log.i(TAG, "FIRST_CONTENTFUL_PAINT #$id tab=$tabId +${(now - start).coerceAtLeast(0L)}ms url=${sanitizeForLog(url)}")
        clearPendingIfMatches(id)
    }

    internal fun onPageStop(tabId: String, url: String) {
        val id = activeSearchId.get()
        val start = activeStartMs.get()
        if (id == 0 || start == 0L) return
        val now = SystemClock.elapsedRealtime()
        if (now - start > STALE_WINDOW_MS) return
        if (activeTabId.get() != null && activeTabId.get() != tabId) return
        if (loggedPageStopFor.getAndSet(id) == id) return
        Log.i(TAG, "PAGE_STOP #$id tab=$tabId +${(now - start).coerceAtLeast(0L)}ms url=${sanitizeForLog(url)}")
        clearPendingIfMatches(id)
    }

    /** Clears pending UI state if the user cancels or navigates away. */
    fun clearPendingIfMatches(searchId: Int) {
        if (_pendingNavigation.value?.searchId == searchId) {
            _pendingNavigation.value = null
        }
    }

    /** Binds the active pending navigation to [tabId] if it has not been bound yet. */
    internal fun bindPendingTabIfUnbound(tabId: String) {
        val id = activeSearchId.get()
        val start = activeStartMs.get()
        if (id == 0 || start == 0L) return
        if (SystemClock.elapsedRealtime() - start > STALE_WINDOW_MS) return
        activeTabId.compareAndSet(null, tabId)
    }

    /** Returns true only when an active pending navigation explicitly targets [tabId]. */
    fun isPendingForTab(tabId: String): Boolean {
        val pending = _pendingNavigation.value ?: return false
        val now = SystemClock.elapsedRealtime()
        if (now - pending.startedAtMs > STALE_WINDOW_MS) {
            clearPendingIfMatches(pending.searchId)
            return false
        }
        val boundTab = activeTabId.get()
        return boundTab != null && boundTab == tabId
    }

    internal fun clearPendingForTabSwitch(newSelectedTabId: String?) {
        val boundTab = activeTabId.get() ?: return
        if (newSelectedTabId != boundTab) {
            activeTabId.set(null)
            _pendingNavigation.value = null
        }
    }

    internal fun clearPendingForTabRemoved(removedTabId: String) {
        val boundTab = activeTabId.get()
        if (boundTab == removedTabId) {
            activeTabId.set(null)
            _pendingNavigation.value = null
        }
    }

    private fun sanitizeForLog(value: String): String {
        val oneLine = value.replace('\n', ' ').replace('\r', ' ')
        return if (oneLine.length > 80) oneLine.take(80) + "…" else oneLine
    }

    private const val STALE_WINDOW_MS = 30_000L
}

/**
 * Observes [BrowserStore] content lifecycle actions to log `PAGE_START`, `FIRST_CONTENTFUL_PAINT`,
 * and `PAGE_STOP` timestamps relative to `ENTER_TAP` without adding main-thread I/O.
 */
class ZenoSearchTimingMiddleware : Middleware<BrowserState, BrowserAction> {
    override fun invoke(
        store: Store<BrowserState, BrowserAction>,
        next: (BrowserAction) -> Unit,
        action: BrowserAction,
    ) {
        next(action)
        when (action) {
            is TabListAction.AddTabAction -> {
                if (action.select) {
                    ZenoSearchTiming.bindPendingTabIfUnbound(action.tab.id)
                }
            }
            is EngineAction.LoadUrlAction -> {
                ZenoSearchTiming.bindPendingTabIfUnbound(action.tabId)
            }
            is ContentAction.UpdateLoadingStateAction -> {
                val url = store.state.findTab(action.sessionId)?.content?.url.orEmpty()
                if (action.loading) {
                    ZenoSearchTiming.onPageStart(action.sessionId, url)
                } else {
                    ZenoSearchTiming.onPageStop(action.sessionId, url)
                }
            }
            is ContentAction.UpdateFirstContentfulPaintStateAction -> {
                if (action.firstContentfulPaint) {
                    val url = store.state.findTab(action.sessionId)?.content?.url.orEmpty()
                    ZenoSearchTiming.onFirstContentfulPaint(action.sessionId, url)
                }
            }
            is ContentAction.UpdateUrlAction -> {
                if (action.url == ABOUT_HOME_URL || action.url == "about:blank") {
                    ZenoSearchTiming.clearPendingForTabRemoved(action.sessionId)
                }
            }
            is TabListAction.SelectTabAction -> {
                ZenoSearchTiming.clearPendingForTabSwitch(store.state.selectedTabId)
            }
            is TabListAction.RemoveTabAction -> {
                ZenoSearchTiming.clearPendingForTabRemoved(action.tabId)
            }
            is TabListAction.RemoveTabsAction -> {
                action.tabIds.forEach { ZenoSearchTiming.clearPendingForTabRemoved(it) }
            }
            else -> Unit
        }
    }
}
