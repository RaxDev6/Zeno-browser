/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import mozilla.components.browser.state.action.EngineAction
import mozilla.components.browser.state.selector.findTab
import mozilla.components.browser.state.selector.getNormalOrPrivateTabs
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.concept.engine.EngineSession
import mozilla.components.concept.engine.EngineView
import org.mozilla.fenix.HomeActivity
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components
import mozilla.components.ui.icons.R as iconsR

/** State of Zeno's Split Tab view (two tabs displayed simultaneously). */
data class SplitTabState(
    val isActive: Boolean = false,
    val secondaryTabId: String? = null,
    val splitRatio: Float = DEFAULT_RATIO,
) {
    companion object {
        const val DEFAULT_RATIO = 0.5f
        const val MIN_RATIO = 0.25f
        const val MAX_RATIO = 0.75f
    }
}

/** Process-level controller for Split Tab state and its browser fragment overlay. */
object ZenoSplitTab {
    private val mutableState = MutableStateFlow(SplitTabState())
    val state: StateFlow<SplitTabState> = mutableState.asStateFlow()

    /** Opens split view with [secondaryTabId], or closes it if already showing that tab. */
    fun open(secondaryTabId: String) {
        if (secondaryTabId.isBlank()) return
        mutableState.value = SplitTabState(isActive = true, secondaryTabId = secondaryTabId, splitRatio = mutableState.value.splitRatio)
    }

    /** Closes split view and restores the primary tab to full screen. */
    fun close() {
        mutableState.value = SplitTabState(isActive = false, secondaryTabId = null, splitRatio = mutableState.value.splitRatio)
    }

    /** Changes the secondary pane's tab while keeping split view open. */
    fun setSecondaryTab(tabId: String) {
        if (tabId.isBlank()) return
        mutableState.value = mutableState.value.copy(isActive = true, secondaryTabId = tabId)
    }

    /** Adjusts the vertical split ratio (clamped to [SplitTabState.MIN_RATIO]..[SplitTabState.MAX_RATIO]). */
    fun setSplitRatio(ratio: Float) {
        val clamped = ratio.coerceIn(SplitTabState.MIN_RATIO, SplitTabState.MAX_RATIO)
        mutableState.value = mutableState.value.copy(splitRatio = clamped)
    }

    /**
     * Toggles Split Tab on or off.
     * When turning on, picks the most recent other tab in [isPrivate] mode; if none exists, invokes
     * [createFallbackTab] to open a new tab for the secondary pane.
     */
    fun toggle(
        tabs: List<TabSessionState>,
        selectedTabId: String?,
        isPrivate: Boolean,
        createFallbackTab: () -> String,
    ) {
        val current = mutableState.value
        if (current.isActive) {
            close()
            return
        }
        val modeTabs = tabs.filter { it.content.private == isPrivate }
        val candidate = modeTabs.lastOrNull { it.id != selectedTabId }?.id ?: createFallbackTab()
        if (candidate.isBlank() || candidate == selectedTabId) return
        open(candidate)
    }

    /** Keeps split state valid if a tab is closed. */
    fun onTabClosed(tabId: String, remainingTabs: List<TabSessionState>, selectedTabId: String?, isPrivate: Boolean) {
        val current = mutableState.value
        if (!current.isActive) return
        if (current.secondaryTabId == tabId) {
            val next = remainingTabs.filter { it.content.private == isPrivate && it.id != selectedTabId && it.id != tabId }.lastOrNull()
            if (next != null) {
                setSecondaryTab(next.id)
            } else {
                close()
            }
        }
    }

    /**
     * Attaches the live Split Tab UI inside [browserLayout] alongside [primaryPane] (the main
     * swipeRefresh / engineView container).
     */
    fun attach(
        activity: HomeActivity,
        lifecycleOwner: LifecycleOwner,
        browserLayout: CoordinatorLayout,
        primaryPane: View,
    ): SplitTabOverlay = SplitTabOverlay(activity, lifecycleOwner, browserLayout, primaryPane).also { it.start() }
}

/** Manages the secondary EngineView, divider, header bar, and sizing inside [browserLayout]. */
class SplitTabOverlay(
    private val activity: HomeActivity,
    private val lifecycleOwner: LifecycleOwner,
    private val browserLayout: CoordinatorLayout,
    private val primaryPane: View,
) {
    private val store get() = activity.components.core.store
    private val engine get() = activity.components.core.engine
    private val tabsUseCases get() = activity.components.useCases.tabsUseCases

    private var savedPrimaryHeight: Int = ViewGroup.LayoutParams.MATCH_PARENT
    private var savedPrimaryTopMargin: Int = 0
    private var savedPrimaryBottomMargin: Int = 0
    private var savedPrimaryBehavior: CoordinatorLayout.Behavior<*>? = null
    private var savedParamsCaptured: Boolean = false

    private var splitContainer: LinearLayout? = null
    private var secondaryEngineView: EngineView? = null
    private var secondaryEngineContainer: FrameLayout? = null
    private var secondaryTitleView: TextView? = null
    private var secondaryFaviconView: ImageView? = null
    private var renderedTabId: String? = null
    private var renderedSession: EngineSession? = null

    private val layoutChangeListener =
        View.OnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if ((bottom - top) != (oldBottom - oldTop) && ZenoSplitTab.state.value.isActive) {
                browserLayout.post {
                    if (ZenoSplitTab.state.value.isActive && splitContainer != null) {
                        applySplitLayout(ZenoSplitTab.state.value.splitRatio)
                    }
                }
            }
        }

    fun start() {
        browserLayout.addOnLayoutChangeListener(layoutChangeListener)
        lifecycleOwner.lifecycleScope.launch {
            ZenoSplitTab.state.collect { splitState ->
                if (splitState.isActive && splitState.secondaryTabId != null) {
                    val primaryId = store.state.selectedTabId
                    val tab = store.state.findTab(splitState.secondaryTabId)
                    if (tab == null || tab.id == primaryId) {
                        // Never render the same EngineSession in two EngineViews simultaneously.
                        if (tab == null) {
                            ZenoSplitTab.close()
                        } else {
                            clearSecondaryBinding()
                        }
                    } else {
                        ensureSplitViews()
                        bindSecondaryTab(tab)
                        applySplitLayout(splitState.splitRatio)
                    }
                } else {
                    teardownSplitViews()
                }
            }
        }
        lifecycleOwner.lifecycleScope.launch {
            store.stateFlow
                .map { state ->
                    val secId = ZenoSplitTab.state.value.secondaryTabId
                    val tab = secId?.let { state.findTab(it) }
                    listOf(secId, state.selectedTabId, tab?.content?.title, tab?.content?.url)
                }
                .distinctUntilChanged()
                .collect { values ->
                    val secId = values[0]
                    val primaryId = values[1]
                    if (secId != null && ZenoSplitTab.state.value.isActive) {
                        val tab = store.state.findTab(secId)
                        when {
                            tab == null -> ZenoSplitTab.close()
                            tab.id == primaryId -> clearSecondaryBinding()
                            else -> {
                                updateSecondaryHeader(tab.content.title.ifBlank { tab.content.url }, tab.content.icon)
                                if (tab.id != renderedTabId || tab.engineState.engineSession !== renderedSession) {
                                    bindSecondaryTab(tab)
                                }
                            }
                        }
                    }
                }
        }
    }

    fun release() {
        browserLayout.removeOnLayoutChangeListener(layoutChangeListener)
        teardownSplitViews()
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), activity.resources.displayMetrics).toInt()

    private fun themeColor(attrRes: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (activity.theme.resolveAttribute(attrRes, tv, true)) tv.data else fallback
    }

    private fun capturePrimaryParams() {
        if (savedParamsCaptured) return
        val lp = primaryPane.layoutParams as? CoordinatorLayout.LayoutParams ?: return
        savedPrimaryHeight = lp.height
        savedPrimaryTopMargin = lp.topMargin
        savedPrimaryBottomMargin = lp.bottomMargin
        savedPrimaryBehavior = lp.behavior
        savedParamsCaptured = true
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureSplitViews() {
        if (splitContainer != null) return
        if (activity.isFinishing || activity.isDestroyed) return
        capturePrimaryParams()

        val surfaceColor = themeColor(com.google.android.material.R.attr.colorSurfaceContainer, Color.parseColor("#F1F3F6"))
        val onSurfaceColor = themeColor(com.google.android.material.R.attr.colorOnSurface, Color.parseColor("#1A1C1E"))
        val onSurfaceVariantColor = themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.parseColor("#5C6470"))
        val outlineColor = themeColor(com.google.android.material.R.attr.colorOutlineVariant, Color.parseColor("#CFD6DF"))

        val container =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(surfaceColor)
                elevation = dp(4).toFloat()
            }

        // Draggable divider handle between primary and secondary panes.
        val dividerHandle =
            FrameLayout(activity).apply {
                setBackgroundColor(surfaceColor)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(14))
                val pill =
                    View(activity).apply {
                        background =
                            GradientDrawable().apply {
                                shape = GradientDrawable.RECTANGLE
                                cornerRadius = dp(2).toFloat()
                                setColor(outlineColor)
                            }
                    }
                addView(
                    pill,
                    FrameLayout.LayoutParams(dp(40), dp(4), Gravity.CENTER),
                )
                var startRawY = 0f
                var startRatio = SplitTabState.DEFAULT_RATIO
                setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            startRawY = event.rawY
                            startRatio = ZenoSplitTab.state.value.splitRatio
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val totalHeight = (browserLayout.height - savedPrimaryTopMargin - savedPrimaryBottomMargin).coerceAtLeast(1)
                            val delta = event.rawY - startRawY
                            ZenoSplitTab.setSplitRatio(startRatio + delta / totalHeight.toFloat())
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                        else -> false
                    }
                }
            }
        container.addView(dividerHandle)

        // Compact header bar for secondary tab controls (title, switch tab, swap, close).
        val headerBar =
            LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), 0, dp(4), 0)
                setBackgroundColor(surfaceColor)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38))
            }

        val favicon =
            ImageView(activity).apply {
                layoutParams =
                    LinearLayout.LayoutParams(dp(16), dp(16)).apply {
                        marginEnd = dp(8)
                    }
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
        secondaryFaviconView = favicon

        val titleView =
            TextView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setTextColor(onSurfaceColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setOnClickListener { anchor -> showTabPickerMenu(anchor) }
            }
        secondaryTitleView = titleView

        val switchBtn =
            ImageButton(activity).apply {
                setImageResource(iconsR.drawable.mozac_ic_chevron_down_24)
                setColorFilter(onSurfaceVariantColor)
                setBackgroundResource(resolveSelectableBg(activity))
                contentDescription = activity.getString(R.string.zeno_split_switch_tab)
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                setPadding(dp(7), dp(7), dp(7), dp(7))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setOnClickListener { anchor -> showTabPickerMenu(anchor) }
            }

        val swapBtn =
            ImageButton(activity).apply {
                setImageResource(iconsR.drawable.mozac_ic_sync_24)
                setColorFilter(onSurfaceVariantColor)
                setBackgroundResource(resolveSelectableBg(activity))
                contentDescription = activity.getString(R.string.zeno_split_swap_tabs)
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                setPadding(dp(8), dp(8), dp(8), dp(8))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setOnClickListener { swapPanes() }
            }

        val closeBtn =
            ImageButton(activity).apply {
                setImageResource(iconsR.drawable.mozac_ic_cross_20)
                setColorFilter(onSurfaceVariantColor)
                setBackgroundResource(resolveSelectableBg(activity))
                contentDescription = activity.getString(R.string.zeno_split_close)
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                setPadding(dp(8), dp(8), dp(8), dp(8))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setOnClickListener { ZenoSplitTab.close() }
            }

        headerBar.addView(favicon)
        headerBar.addView(titleView)
        headerBar.addView(switchBtn)
        headerBar.addView(swapBtn)
        headerBar.addView(closeBtn)
        container.addView(headerBar)

        val hairline =
            View(activity).apply {
                setBackgroundColor(outlineColor)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
            }
        container.addView(hairline)

        val engineHost =
            FrameLayout(activity).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
        val engineView = engine.createView(activity).apply {
            setActivityContext(activity)
        }
        engineHost.addView(
            engineView.asView(),
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        secondaryEngineView = engineView
        secondaryEngineContainer = engineHost
        container.addView(engineHost)

        val params =
            CoordinatorLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(200)).apply {
                gravity = Gravity.BOTTOM
            }
        // Insert above the primary swipeRefresh, below snackbars/bars.
        val insertIndex = (browserLayout.indexOfChild(primaryPane) + 1).coerceIn(0, browserLayout.childCount)
        browserLayout.addView(container, insertIndex, params)
        splitContainer = container
    }

    private fun resolveSelectableBg(context: Context): Int {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            tv.resourceId
        } else {
            0
        }
    }

    private fun clearSecondaryBinding() {
        renderedTabId = null
        renderedSession = null
        runCatching { secondaryEngineView?.release() }
    }

    private fun bindSecondaryTab(tab: TabSessionState) {
        if (tab.id == store.state.selectedTabId) {
            clearSecondaryBinding()
            return
        }
        updateSecondaryHeader(tab.content.title.ifBlank { tab.content.url }, tab.content.icon)
        val view = secondaryEngineView ?: return
        val session =
            tab.engineState.engineSession ?: engine.createSession(private = tab.content.private).also { created ->
                store.dispatch(EngineAction.LinkEngineSessionAction(tab.id, created))
                if (tab.content.url.isNotBlank() && tab.content.url != "about:home") {
                    created.loadUrl(tab.content.url)
                }
            }
        if (renderedTabId != tab.id || renderedSession !== session) {
            runCatching { view.release() }
            renderedTabId = tab.id
            renderedSession = session
            runCatching { view.render(session) }
                .onFailure {
                    renderedTabId = null
                    renderedSession = null
                }
        }
    }

    private fun updateSecondaryHeader(title: String, icon: android.graphics.Bitmap?) {
        secondaryTitleView?.text = title.ifBlank { activity.getString(R.string.zeno_split_tab) }
        if (icon != null && !icon.isRecycled) {
            secondaryFaviconView?.setImageBitmap(icon)
            secondaryFaviconView?.visibility = View.VISIBLE
        } else {
            secondaryFaviconView?.setImageResource(iconsR.drawable.mozac_ic_globe_24)
            secondaryFaviconView?.visibility = View.VISIBLE
        }
    }

    private fun applySplitLayout(ratio: Float) {
        val container = splitContainer ?: return
        val availableHeight = browserLayout.height - savedPrimaryTopMargin - savedPrimaryBottomMargin
        if (availableHeight <= 0) {
            browserLayout.post { if (ZenoSplitTab.state.value.isActive) applySplitLayout(ZenoSplitTab.state.value.splitRatio) }
            return
        }
        val primaryHeight = (availableHeight * ratio).toInt().coerceAtLeast(dp(120))
        val secondaryHeight = (availableHeight - primaryHeight).coerceAtLeast(dp(120))

        (primaryPane.layoutParams as? CoordinatorLayout.LayoutParams)?.let { lp ->
            lp.behavior = null
            lp.topMargin = savedPrimaryTopMargin
            lp.bottomMargin = savedPrimaryBottomMargin + secondaryHeight
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT
            primaryPane.layoutParams = lp
        }

        (container.layoutParams as? CoordinatorLayout.LayoutParams)?.let { lp ->
            lp.gravity = Gravity.BOTTOM
            lp.bottomMargin = savedPrimaryBottomMargin
            lp.height = secondaryHeight
            container.layoutParams = lp
        }
    }

    private fun showTabPickerMenu(anchor: View) {
        if (activity.isFinishing || activity.isDestroyed || !anchor.isAttachedToWindow) return
        val currentPrimaryId = store.state.selectedTabId
        val isPrivate = activity.browsingModeManager.mode.isPrivate
        val candidates = store.state.getNormalOrPrivateTabs(private = isPrivate).filter { it.id != currentPrimaryId }
        if (candidates.isEmpty()) return
        val menu = PopupMenu(activity, anchor)
        candidates.forEachIndexed { index, tab ->
            menu.menu.add(0, index, index, tab.content.title.ifBlank { tab.content.url })
        }
        menu.setOnMenuItemClickListener { item ->
            candidates.getOrNull(item.itemId)?.let { ZenoSplitTab.setSecondaryTab(it.id) }
            true
        }
        runCatching { menu.show() }
    }

    private fun swapPanes() {
        val primaryId = store.state.selectedTabId ?: return
        val secondaryId = ZenoSplitTab.state.value.secondaryTabId ?: return
        if (primaryId == secondaryId) return
        // Detach the secondary EngineView before swapping so both views never hold the same EngineSession.
        clearSecondaryBinding()
        tabsUseCases.selectTab(secondaryId)
        // Defer setting the old primary tab as secondary until after the primary EngineView has switched.
        browserLayout.post {
            if (!activity.isFinishing && !activity.isDestroyed && ZenoSplitTab.state.value.isActive) {
                ZenoSplitTab.setSecondaryTab(primaryId)
            }
        }
    }

    private fun teardownSplitViews() {
        runCatching { secondaryEngineView?.release() }
        secondaryEngineView = null
        secondaryEngineContainer = null
        secondaryTitleView = null
        secondaryFaviconView = null
        renderedTabId = null
        renderedSession = null

        splitContainer?.let { runCatching { browserLayout.removeView(it) } }
        splitContainer = null

        if (savedParamsCaptured) {
            (primaryPane.layoutParams as? CoordinatorLayout.LayoutParams)?.let { lp ->
                lp.height = savedPrimaryHeight
                lp.topMargin = savedPrimaryTopMargin
                lp.bottomMargin = savedPrimaryBottomMargin
                lp.behavior = savedPrimaryBehavior
                primaryPane.layoutParams = lp
            }
            savedParamsCaptured = false
        }
    }
}
