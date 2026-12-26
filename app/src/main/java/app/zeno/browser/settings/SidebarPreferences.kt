/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.mozilla.fenix.R
import app.zeno.browser.AddressBarLayout
import app.zeno.browser.AddressBarShortcut
import app.zeno.browser.AnimationLevel
import app.zeno.browser.CloseButtons
import app.zeno.browser.ControlPlace
import app.zeno.browser.ESSENTIALS_CAP
import app.zeno.browser.Essentials
import app.zeno.browser.EssentialsPerRow
import app.zeno.browser.FullScreen
import app.zeno.browser.NewTabBehaviour
import app.zeno.browser.NewTabPosition
import app.zeno.browser.OptionalControl
import app.zeno.browser.PinResult
import app.zeno.browser.PinTapAction
import app.zeno.browser.PreferencesEssentialsRepository
import app.zeno.browser.PreferencesSidebarModeStore
import app.zeno.browser.Setting
import app.zeno.browser.SidebarGate
import app.zeno.browser.SidebarMode
import app.zeno.browser.SidebarAppearance
import app.zeno.browser.SidebarModeStore
import app.zeno.browser.SidebarSide
import app.zeno.browser.SleepTimer
import app.zeno.browser.SidebarTier
import app.zeno.browser.SpacesShown
import app.zeno.browser.SidebarWidth
import app.zeno.browser.TabListDirection
import app.zeno.browser.TabRows
import kotlin.math.roundToInt

/**
 * The categories of Zeno Settings, each its own screen in [ZenoSettingsFragment]. On/off is a
 * switch; two or three short options are segmented buttons; a choice that changes the whole screen is a
 * picture picker; a longer choice is a row showing its value that opens a dialog. All but Zen Sync and
 * Backup configure the Sidebar, so they show only where there is one.
 */
object SidebarPreferences {
    const val POPUP_KEYBOARD_KEY = "zeno_popup_keyboard"
    const val POPUP_OUTSIDE_KEY = "zeno_popup_outside"
    const val MODE_KEY = "zeno_sidebar_mode"
    const val APPEARANCE_KEY = "zeno_sidebar_appearance"
    const val HIDE_SIDEBAR_KEY = "zeno_hide_sidebar"
    const val CUSTOM_OPACITY_KEY = "zeno_sidebar_custom_opacity"
    const val CUSTOM_RADIUS_KEY = "zeno_sidebar_custom_radius"
    const val PLACE_KEY_PREFIX = "zeno_place"
    const val PHONE_SIDEBAR_KEY = "zeno_phone_sidebar"
    const val SWIPE_ZONE_KEY = "zeno_sidebar_swipe_zone"
    const val INACTIVE_KEY = "zeno_sidebar_inactive"
    const val TAB_GROUPING_KEY = "zeno_tab_grouping"
    const val FLAP_KEY = "zeno_sidebar_flap"
    const val HANDLE_CUSTOMIZER_KEY = "zeno_sidebar_handle_customizer"
    const val NEW_TAB_KEY = "zeno_sidebar_new_tab"
    const val LAYOUT_KEY = "zeno_sidebar_layout"
    const val WIDTH_KEY = "zeno_sidebar_width"
    const val SIDE_KEY = "zeno_sidebar_side"
    const val NEW_TAB_POSITION_KEY = "zeno_new_tab_position"
    const val TAB_LIST_DIRECTION_KEY = "zeno_tab_list_direction"
    const val SPACES_SHOWN_KEY = "zeno_spaces_shown"
    const val ESSENTIAL_TAP_KEY = "zeno_essential_tap"
    const val PINNED_TAP_KEY = "zeno_pinned_tap"
    const val HIDE_BUTTONS_KEY = "zeno_hide_buttons"
    const val TAB_ROWS_KEY = "zeno_tab_rows"
    const val HAPTICS_KEY = "zeno_haptics"
    const val ANIMATIONS_KEY = "zeno_animations"
    const val FRAME_KEY = "zeno_rounded_frame"
    const val CORNER_RADIUS_KEY = "zeno_corner_radius"
    const val WALLPAPERS_KEY = "zeno_transparent_bars"
    const val ACCENT_KEY = "zeno_accent"
    const val ESSENTIALS_PER_ROW_KEY = "zeno_essentials_per_row"
    const val SIDEBAR_WEBSITES_KEY = "zeno_sidebar_websites"
    const val SWIPE_TO_CLOSE_KEY = "zeno_swipe_to_close"
    const val CLOSE_BUTTONS_KEY = "zeno_close_buttons"
    const val ADDRESS_SWIPE_NEW_TAB_KEY = "zeno_address_swipe_new_tab"
    const val ADDRESS_SWIPE_TABS_KEY = "zeno_address_swipe_tabs"
    const val ADDRESS_SHORTCUTS_MANAGE_KEY = "zeno_address_shortcuts_manage"
    const val ADDRESS_SHORTCUT_KEY_PREFIX = "zeno_address_shortcut."
    const val TOOLBAR_TAB_BUTTONS_KEY = "zeno_toolbar_tab_buttons"
    const val SLEEP_TIMER_KEY = "zeno_sleep_timer"
    const val SPACE_THEMES_KEY = "zeno_space_themes"
    const val FULL_SCREEN_KEY = "zeno_full_screen"

    /** Fills the screen of one [category]. Called from Zeno Settings' onResume. */
    fun install(
        fragment: PreferenceFragmentCompat,
        category: SettingsCategory,
    ) {
        val context = fragment.requireContext()
        val screen = fragment.preferenceScreen ?: return
        install(context, screen, category, SidebarTier.from(context), PreferencesSidebarModeStore.get(context)) {
            SidebarTier.from(context)
        }
    }

    /**
     * Fills [screen] for [category] at [tier]. [currentTier] reads the tier again after a setting
     * that changes it ("Use the sidebar on phones"), so the screen can rebuild for the new one.
     */
    internal fun install(
        context: Context,
        screen: PreferenceGroup,
        category: SettingsCategory,
        tier: SidebarTier,
        store: SidebarModeStore,
        currentTier: () -> SidebarTier = { tier },
    ) {
        fun group(
            key: String,
            title: Int,
            about: Int? = null,
        ) = group(context, screen, key, title, about)
        when (category) {
            SettingsCategory.Sidebar -> {
                fun phoneSwitch() {
                    val phones = group("zeno_group_phone", R.string.zeno_group_phone)
                    val switch = switchFor(context, phones, PHONE_SIDEBAR_KEY, store.phoneSidebar, R.string.zeno_settings_phone_sidebar, R.string.zeno_settings_phone_sidebar_summary)
                    val save = switch.onPreferenceChangeListener
                    // It changes this window's tier: rebuild the screen for the new one, once the switch has settled.
                    switch.setOnPreferenceChangeListener { preference, value ->
                        (save?.onPreferenceChange(preference, value) ?: true).also {
                            Handler(Looper.getMainLooper()).post {
                                screen.removeAll()
                                install(context, screen, category, currentTier(), store, currentTier)
                            }
                        }
                    }
                }
                // A phone with the Sidebar off: only the switch that brings it back.
                if (!SidebarGate.showsSidebar(tier)) {
                    phoneSwitch()
                    return
                }
                bindMode(context, group("zeno_group_mode", R.string.zeno_group_mode), tier, store)
                val appearance = group("zeno_group_appearance", R.string.zeno_group_appearance)
                bindAppearance(context, appearance, store)
                switchFor(
                    context,
                    appearance,
                    HIDE_SIDEBAR_KEY,
                    store.hideSidebar,
                    R.string.zeno_sidebar_hide_title,
                    R.string.zeno_sidebar_hide_summary,
                )
                val place = group("zeno_group_place", R.string.zeno_group_place)
                bindSide(context, place, store)
                bindWidth(context, place, store)
                val buttons = group("zeno_group_buttons", R.string.zeno_group_buttons)
                bindSpacesShown(context, buttons, store)
                bindControlPlaces(context, buttons, store)
                switchFor(
                    context,
                    buttons,
                    HIDE_BUTTONS_KEY,
                    store.hideButtonsOnScroll,
                    R.string.zeno_settings_hide_buttons,
                    R.string.zeno_settings_hide_buttons_summary,
                )
                bindSidebarWebsites(context, group("zeno_group_sidebar_websites", R.string.zeno_group_sidebar_websites))
                val opening = group("zeno_group_opening", R.string.zeno_group_opening)
                // Phones keep their own Swipe Zone setting (off by default); this shows the one in effect here.
                switchFor(context, opening, SWIPE_ZONE_KEY, store.swipeZone(tier), R.string.zeno_settings_swipe_zone, R.string.zeno_settings_swipe_zone_summary)
                switchFor(context, opening, FLAP_KEY, store.flapEnabled, R.string.zeno_settings_flap, R.string.zeno_settings_flap_summary)
                val handleGroup = group("zeno_group_handle", R.string.zeno_handle_section_title)
                if (handleGroup.findPreference<SidebarHandleCustomizerPreference>(HANDLE_CUSTOMIZER_KEY) == null) {
                    handleGroup.addPreference(SidebarHandleCustomizerPreference(context, store))
                }
                phoneSwitch()
            }
            SettingsCategory.Tabs -> {
                val list = group("zeno_group_tab_list", R.string.zeno_group_tab_list)
                val direction = bindTabListDirection(context, list, store) {}
                bindTabRows(context, list, store)
                val position = bindNewTabPosition(context, list, store)
                // Choosing Bottom up moves new tabs to the bottom too: show it.
                direction.onChosen = { position.show(store.newTabPosition.value) }
                bindNewTab(context, list, store)
                switchFor(context, list, INACTIVE_KEY, store.showInactiveSection, R.string.zeno_settings_inactive, R.string.zeno_settings_inactive_summary)
                switchFor(context, list, TAB_GROUPING_KEY, store.tabGrouping, R.string.zeno_settings_tab_grouping, R.string.zeno_settings_tab_grouping_summary)
                val closing = group("zeno_group_closing", R.string.zeno_group_closing)
                bindCloseButtons(context, closing, store)
                switchFor(context, closing, SWIPE_TO_CLOSE_KEY, store.swipeToClose, R.string.zeno_settings_swipe_close, R.string.zeno_settings_swipe_close_summary)
                bindSleepTimer(context, closing, store)
                val essentialsGroup = group("zeno_group_essentials", R.string.zeno_essentials)
                bindSidebarWebsites(context, essentialsGroup)
                bindEssentialsPerRow(context, essentialsGroup, store)
                bindEssentialTap(context, essentialsGroup, store)
                bindPinnedTap(context, group("zeno_group_pinned", R.string.zeno_group_pinned), store)
            }
            SettingsCategory.AddressBar -> {
                val layout = group("zeno_group_layout", R.string.zeno_settings_layout)
                val tabButtons = bindToolbarTabButtons(context, layout, store)
                bindLayout(context, layout, store) { tabButtons.isVisible = it == AddressBarLayout.Top }
                val gestures = group("zeno_group_gestures", R.string.zeno_group_gestures)
                switchFor(context, gestures, ADDRESS_SWIPE_NEW_TAB_KEY, store.addressSwipeNewTab, R.string.zeno_settings_address_swipe_new_tab, null)
                switchFor(context, gestures, ADDRESS_SWIPE_TABS_KEY, store.addressSwipeTabs, R.string.zeno_settings_address_swipe_tabs, null)
                bindPopupSwitches(context, group("zeno_group_popup", R.string.zeno_settings_popup), store)
                bindAddressBarShortcuts(context, group("zeno_group_address_shortcuts", R.string.zeno_group_address_shortcuts), store)
            }
            SettingsCategory.LookAndFeel -> {
                val accent = group("zeno_group_accent", R.string.zeno_group_accent, R.string.zeno_group_accent_about)
                if (accent.findPreference<AccentSwatchesPreference>(ACCENT_KEY) == null) {
                    accent.addPreference(AccentSwatchesPreference(context, store.accent).apply { key = ACCENT_KEY })
                }
                val theme = group("zeno_group_theme", R.string.zeno_group_theme)
                switchFor(context, theme, SPACE_THEMES_KEY, store.spaceThemes, R.string.zeno_settings_space_themes, R.string.zeno_settings_space_themes_summary)
                switchFor(context, theme, FRAME_KEY, store.roundedFrame, R.string.zeno_settings_frame, R.string.zeno_settings_frame_summary)
                // The frame's corner radius (ticket 29): presets and a slider, 0..24dp, 12 default.
                if (theme.findPreference<RadiusPreference>(CORNER_RADIUS_KEY) == null) {
                    theme.addPreference(
                        RadiusPreference(context, store.frameCornerRadius.value.roundToInt()) { value ->
                            store.frameCornerRadius.set(value.toFloat())
                        }.apply {
                            key = CORNER_RADIUS_KEY
                            title = context.getString(R.string.zeno_settings_corner_radius)
                        },
                    )
                }
                // Fenix's own wallpaper treatment (Secret Settings), surfaced here. Off keeps today's look.
                fenixSettings(context)?.let { fenix ->
                    switch(
                        context,
                        theme,
                        WALLPAPERS_KEY,
                        R.string.zeno_settings_wallpapers,
                        R.string.zeno_settings_wallpapers_summary,
                        null,
                        fenix.enableUniversalEdgeToEdgeWallpapers,
                    ) { on -> fenix.enableUniversalEdgeToEdgeWallpapers = on }
                }
                bindFullScreen(context, group("zeno_group_screen", R.string.zeno_group_screen), store)
                val feel = group("zeno_group_feel", R.string.zeno_group_feel)
                bindAnimations(context, feel, store)
                switchFor(context, feel, HAPTICS_KEY, store.haptics, R.string.zeno_settings_haptics, R.string.zeno_settings_haptics_summary)
            }
            // Their own screens: ZenSyncPreferences and BackupPreferences.
            SettingsCategory.ZenSync,
            SettingsCategory.Backup,
            SettingsCategory.GoogleNews,
            SettingsCategory.Themes,
            SettingsCategory.Fonts,
            SettingsCategory.Media,
            SettingsCategory.IncognitoSecurity,
            -> Unit
        }
    }

    /**
     * Fenix's own Settings, for the few Fenix preferences surfaced here. Null on a plain
     * Application (unit tests), where Fenix's components don't exist.
     */
    private fun fenixSettings(context: Context): org.mozilla.fenix.utils.Settings? =
        (context.applicationContext as? org.mozilla.fenix.FenixApplication)?.components?.settings

    /**
     * Finds or adds one headed group of a category screen. [about] explains it in a first line, only
     * where its settings can't say it themselves.
     */
    internal fun group(
        context: Context,
        screen: PreferenceGroup,
        key: String,
        title: Int,
        about: Int?,
    ): PreferenceCategory {
        val group =
            screen.findPreference(key)
                ?: PreferenceCategory(context).apply {
                    this.key = key
                    this.title = context.getString(title)
                    layoutResource = R.layout.preference_cat_style
                    isIconSpaceReserved = false
                    order = screen.preferenceCount
                    screen.addPreference(this)
                    about?.let {
                        addPreference(
                            Preference(context).apply {
                                this.key = "$key.about"
                                summary = context.getString(it)
                                isSelectable = false
                                isIconSpaceReserved = false
                                order = -1
                            },
                        )
                    }
                }
        return group
    }

    /** A boolean [Setting] as a switch: finds or adds it, shows the value and writes changes. */
    internal fun switchFor(
        context: Context,
        group: PreferenceGroup,
        key: String,
        setting: Setting<Boolean>,
        title: Int,
        summary: Int?,
    ): SwitchPreferenceCompat = switch(context, group, key, title, summary, null, setting.value, setting::set)

    /**
     * A switch for [value], writing changes through [onChange]. [summaryOff] replaces [summary] while
     * it's off (where a Sidebar button went, for example).
     */
    private fun switch(
        context: Context,
        group: PreferenceGroup,
        key: String,
        title: Int,
        summary: Int?,
        summaryOff: Int?,
        value: Boolean,
        onChange: (Boolean) -> Unit,
    ): SwitchPreferenceCompat {
        val preference =
            group.findPreference(key)
                ?: SwitchPreferenceCompat(context).apply {
                    this.key = key
                    this.title = context.getString(title)
                    summary?.let { summaryOn = context.getString(it) }
                    (summaryOff ?: summary)?.let { this.summaryOff = context.getString(it) }
                    isPersistent = false
                    isIconSpaceReserved = false
                    group.addPreference(this)
                }
        preference.isChecked = value
        preference.setOnPreferenceChangeListener { _, newValue ->
            onChange(newValue as Boolean)
            true
        }
        return preference
    }

    /** The Search Pop-up's dismiss rules: hiding the keyboard, and tapping outside. */
    internal fun bindPopupSwitches(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ): Pair<SwitchPreferenceCompat, SwitchPreferenceCompat> =
        switchFor(context, group, POPUP_KEYBOARD_KEY, store.popupCloseOnKeyboardHide, R.string.zeno_settings_popup_keyboard, R.string.zeno_settings_popup_keyboard_summary) to
            switchFor(context, group, POPUP_OUTSIDE_KEY, store.popupCloseOnTapOutside, R.string.zeno_settings_popup_outside, null)

    /** Customizable quick shortcuts for the Address Bar: arrange dialog + individual toggles. */
    internal fun bindAddressBarShortcuts(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) {
        val managePref =
            group.findPreference<Preference>(ADDRESS_SHORTCUTS_MANAGE_KEY)
                ?: Preference(context).apply {
                    key = ADDRESS_SHORTCUTS_MANAGE_KEY
                    title = context.getString(R.string.zeno_settings_address_shortcuts_manage)
                    isPersistent = false
                    isIconSpaceReserved = false
                    order = 0
                    group.addPreference(this)
                }

        fun currentEnabled(): List<AddressBarShortcut> =
            AddressBarShortcut.fromIds(store.addressBarShortcuts.value)

        fun refreshUi() {
            val enabled = currentEnabled()
            managePref.summary =
                if (enabled.isEmpty()) {
                    context.getString(R.string.zeno_settings_address_shortcuts_none)
                } else {
                    enabled.joinToString(" · ") { context.getString(it.titleRes) }
                }
            AddressBarShortcut.entries.forEach { shortcut ->
                group.findPreference<SwitchPreferenceCompat>("$ADDRESS_SHORTCUT_KEY_PREFIX${shortcut.id}")?.isChecked =
                    shortcut in enabled
            }
        }

        AddressBarShortcut.entries.forEachIndexed { index, shortcut ->
            val key = "$ADDRESS_SHORTCUT_KEY_PREFIX${shortcut.id}"
            val enabled = currentEnabled()
            switch(
                context = context,
                group = group,
                key = key,
                title = shortcut.titleRes,
                summary = null,
                summaryOff = null,
                value = shortcut in enabled,
                onChange = { checked ->
                    val updated = currentEnabled().toMutableList()
                    if (checked) {
                        if (shortcut !in updated) updated.add(shortcut)
                    } else {
                        updated.removeAll { it == shortcut }
                    }
                    store.addressBarShortcuts.set(AddressBarShortcut.toIds(updated))
                    refreshUi()
                },
            ).apply {
                order = index + 1
            }
        }

        managePref.setOnPreferenceClickListener {
            showManageAddressShortcutsDialog(context, store) {
                refreshUi()
            }
            true
        }
        refreshUi()
    }

    private fun showManageAddressShortcutsDialog(
        context: Context,
        store: SidebarModeStore,
        onSaved: () -> Unit,
    ) {
        val currentEnabled = AddressBarShortcut.fromIds(store.addressBarShortcuts.value)
        val ordered = AddressBarShortcut.orderedWithDisabled(currentEnabled).toMutableList()
        val enabledSet = currentEnabled.toMutableSet()

        val density = context.resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (8 * density).toInt(), pad, (8 * density).toInt())
        }

        fun rebuildRows() {
            listContainer.removeAllViews()
            ordered.forEachIndexed { index, shortcut ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, (4 * density).toInt(), 0, (4 * density).toInt())
                }
                val checkBox = CheckBox(context).apply {
                    text = context.getString(shortcut.titleRes)
                    isChecked = shortcut in enabledSet
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) enabledSet.add(shortcut) else enabledSet.remove(shortcut)
                    }
                }
                val upBtn = Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                    text = "▲"
                    isEnabled = index > 0
                    minWidth = (40 * density).toInt()
                    layoutParams = LinearLayout.LayoutParams((42 * density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
                    setOnClickListener {
                        val item = ordered.removeAt(index)
                        ordered.add(index - 1, item)
                        rebuildRows()
                    }
                }
                val downBtn = Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                    text = "▼"
                    isEnabled = index < ordered.lastIndex
                    minWidth = (40 * density).toInt()
                    layoutParams = LinearLayout.LayoutParams((42 * density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
                    setOnClickListener {
                        val item = ordered.removeAt(index)
                        ordered.add(index + 1, item)
                        rebuildRows()
                    }
                }
                row.addView(checkBox)
                row.addView(upBtn)
                row.addView(downBtn)
                listContainer.addView(row)
            }
        }
        rebuildRows()

        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(
                TextView(context).apply {
                    text = context.getString(R.string.zeno_settings_address_shortcuts_hint)
                    setPadding(pad, (12 * density).toInt(), pad, 0)
                },
            )
            addView(
                ScrollView(context).apply { addView(listContainer) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (360 * density).toInt()),
            )
        }

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.zeno_settings_address_shortcuts_manage)
            .setView(wrapper)
            .setNeutralButton(R.string.zeno_settings_address_shortcuts_reset) { _, _ ->
                store.addressBarShortcuts.set(AddressBarShortcut.DEFAULT_SHORTCUT_IDS)
                onSaved()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.zeno_space_save) { _, _ ->
                val result = ordered.filter { it in enabledSet }
                store.addressBarShortcuts.set(AddressBarShortcut.toIds(result))
                onSaved()
            }
            .show()
    }

    /** The Sidebar modes available at [tier], as pictures; the stored choice is shown, as with the Toggle. */
    internal fun bindMode(
        context: Context,
        group: PreferenceGroup,
        tier: SidebarTier,
        store: SidebarModeStore,
    ): PicturePickerPreference<SidebarMode> {
        val right = store.sidebarSide.value == SidebarSide.Right
        val picker =
            picker(
                context,
                group,
                MODE_KEY,
                R.string.zeno_group_mode,
                SidebarMode.entries.map { Option(it, labelFor(it), pictureFor(it, right), captionFor(it)) },
                SidebarMode.effective(store.chosenMode.value, tier) ?: SidebarMode.available(tier).first(),
                store.chosenMode::set,
            )
        picker.offered = SidebarMode.available(tier)
        return picker
    }

    fun labelFor(mode: SidebarMode): Int =
        when (mode) {
            SidebarMode.Persistent -> R.string.zeno_mode_persistent
            SidebarMode.Collapsed -> R.string.zeno_mode_collapsed
            SidebarMode.AutoHide -> R.string.zeno_mode_autohide
        }

    private fun captionFor(mode: SidebarMode): Int =
        when (mode) {
            SidebarMode.Persistent -> R.string.zeno_mode_persistent_caption
            SidebarMode.Collapsed -> R.string.zeno_mode_collapsed_caption
            SidebarMode.AutoHide -> R.string.zeno_mode_autohide_caption
        }

    private fun pictureFor(
        mode: SidebarMode,
        right: Boolean,
    ): Int =
        when (mode) {
            SidebarMode.Persistent -> if (right) R.drawable.zeno_ic_sidebar_persistent_right_24 else R.drawable.zeno_ic_sidebar_persistent_24
            SidebarMode.Collapsed -> if (right) R.drawable.zeno_ic_sidebar_collapsed_right_24 else R.drawable.zeno_ic_sidebar_collapsed_24
            SidebarMode.AutoHide -> if (right) R.drawable.zeno_ic_sidebar_autohide_right_24 else R.drawable.zeno_ic_sidebar_autohide_24
        }

    /** Sidebar visual appearance variant: Minimal, Floating, Compact, Auto-hide, or Custom. */
    internal fun bindAppearance(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) {
        val opacityPref =
            group.findPreference<Preference>(CUSTOM_OPACITY_KEY)
                ?: Preference(context).apply {
                    key = CUSTOM_OPACITY_KEY
                    isPersistent = false
                    isIconSpaceReserved = false
                    order = 1
                }
        val radiusPref =
            group.findPreference<Preference>(CUSTOM_RADIUS_KEY)
                ?: Preference(context).apply {
                    key = CUSTOM_RADIUS_KEY
                    isPersistent = false
                    isIconSpaceReserved = false
                    order = 2
                }

        fun refresh() {
            val current = store.sidebarAppearance.value
            val isCustom = current == SidebarAppearance.Custom
            opacityPref.isVisible = isCustom
            radiusPref.isVisible = isCustom
            opacityPref.title =
                context.getString(
                    R.string.zeno_sidebar_custom_opacity,
                    (store.customSidebarOpacity.value * 100f).roundToInt(),
                )
            radiusPref.title =
                context.getString(
                    R.string.zeno_sidebar_custom_radius,
                    store.customSidebarCornerRadius.value.roundToInt(),
                )
        }

        val picker =
            findOrAdd(group, APPEARANCE_KEY, store.sidebarAppearance.value) {
                SidebarStylePickerPreference(context, store, store.sidebarAppearance.value) { chosen ->
                    store.sidebarAppearance.set(chosen)
                    when (chosen) {
                        SidebarAppearance.AutoHide -> store.chosenMode.set(SidebarMode.AutoHide)
                        SidebarAppearance.Compact -> store.chosenMode.set(SidebarMode.Collapsed)
                        else -> Unit
                    }
                    refresh()
                }.apply {
                    title = context.getString(R.string.zeno_sidebar_appearance_title)
                    order = 0
                }
            }
        picker.show(store.sidebarAppearance.value)

        if (group.findPreference<Preference>(CUSTOM_OPACITY_KEY) == null) {
            group.addPreference(opacityPref)
        }
        if (group.findPreference<Preference>(CUSTOM_RADIUS_KEY) == null) {
            group.addPreference(radiusPref)
        }
        refresh()

        opacityPref.setOnPreferenceClickListener {
            val steps = listOf(0, 10, 20, 35, 50, 70, 85, 100)
            val currentPct = (store.customSidebarOpacity.value * 100f).roundToInt()
            val checked = steps.indexOfFirst { it >= currentPct }.coerceAtLeast(0)
            MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.zeno_sidebar_custom_opacity, currentPct))
                .setSingleChoiceItems(steps.map { "$it%" }.toTypedArray(), checked) { dialog, which ->
                    store.customSidebarOpacity.set(steps[which] / 100f)
                    dialog.dismiss()
                    refresh()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            true
        }

        radiusPref.setOnPreferenceClickListener {
            val steps = listOf(0, 8, 12, 16, 20, 24, 28)
            val currentDp = store.customSidebarCornerRadius.value.roundToInt()
            val checked = steps.indexOfFirst { it >= currentDp }.coerceAtLeast(0)
            MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.zeno_sidebar_custom_radius, currentDp))
                .setSingleChoiceItems(steps.map { "$it dp" }.toTypedArray(), checked) { dialog, which ->
                    store.customSidebarCornerRadius.set(steps[which].toFloat())
                    dialog.dismiss()
                    refresh()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            true
        }
    }

    /** Where new tabs appear: the top or the bottom of the Tab List. */
    internal fun bindNewTabPosition(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) = segmented(
        context,
        group,
        NEW_TAB_POSITION_KEY,
        R.string.zeno_settings_new_tab_position,
        listOf(Option(NewTabPosition.Top, R.string.zeno_new_tab_top), Option(NewTabPosition.Bottom, R.string.zeno_new_tab_bottom)),
        store.newTabPosition,
    )

    /**
     * Tab List Direction: from the top, or from the bottom by the address bar. Bottom up also sends new
     * tabs to the bottom, so the newest tab is the one nearest the thumb; [onChosen] runs after a pick.
     */
    internal fun bindTabListDirection(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
        onChosen: () -> Unit,
    ): SegmentedPreference<TabListDirection> {
        val row =
            findOrAdd(group, TAB_LIST_DIRECTION_KEY, store.tabListDirection.value) {
                SegmentedPreference(
                    context,
                    listOf(
                        Option(TabListDirection.TopDown, R.string.zeno_tab_list_top_down),
                        Option(TabListDirection.BottomUp, R.string.zeno_tab_list_bottom_up),
                    ),
                    store.tabListDirection.value,
                    { direction ->
                        store.tabListDirection.set(direction)
                        if (direction == TabListDirection.BottomUp) store.newTabPosition.set(NewTabPosition.Bottom)
                    },
                    { if (it == TabListDirection.BottomUp) R.string.zeno_tab_list_bottom_up_summary else null },
                ).apply { title = context.getString(R.string.zeno_settings_tab_list_direction) }
            }
        row.onChosen = onChosen
        return row
    }

    /** Which edge the Sidebar docks on. */
    internal fun bindSide(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) = segmented(
        context,
        group,
        SIDE_KEY,
        R.string.zeno_settings_side,
        listOf(Option(SidebarSide.Left, R.string.zeno_side_left), Option(SidebarSide.Right, R.string.zeno_side_right)),
        store.sidebarSide,
    )

    /** The Sidebar's width: narrow, standard or wide. */
    internal fun bindWidth(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) = segmented(
        context,
        group,
        WIDTH_KEY,
        R.string.zeno_group_width,
        listOf(
            Option(SidebarWidth.Compact, R.string.zeno_width_compact),
            Option(SidebarWidth.Standard, R.string.zeno_width_standard),
            Option(SidebarWidth.Wide, R.string.zeno_width_wide),
        ),
        store.sidebarWidth,
    )

    /** Buttons in the sidebar: a switch per Optional Control; off puts it in the ⋮ menu. */
    internal fun bindControlPlaces(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ): List<SwitchPreferenceCompat> =
        OptionalControl.entries.map { control ->
            val setting = store.controlPlace(control)
            switch(
                context = context,
                group = group,
                key = "$PLACE_KEY_PREFIX.${control.name}",
                title =
                    when (control) {
                        OptionalControl.SyncedTabs -> R.string.zeno_button_synced_tabs
                        OptionalControl.Toggle -> R.string.zeno_button_change_mode
                        OptionalControl.LayoutButton -> R.string.zeno_button_move_address
                    },
                summary = null,
                summaryOff = R.string.zeno_button_in_menu,
                value = setting.value == ControlPlace.InSidebar,
                onChange = { inSidebar -> setting.set(if (inSidebar) ControlPlace.InSidebar else ControlPlace.InMenu) },
            )
        }

    /**
     * "Spaces shown as": the 1.2 icon row, or the Space Header. The Header is the default; the icon
     * row stays one choice away, so nothing is taken away.
     */
    internal fun bindSpacesShown(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) = segmented(
        context,
        group,
        SPACES_SHOWN_KEY,
        R.string.zeno_settings_spaces_shown,
        listOf(
            Option(SpacesShown.Header, R.string.zeno_spaces_header),
            Option(SpacesShown.IconRow, R.string.zeno_spaces_icon_row),
        ),
        store.spacesShown,
    )

    /** "Tapping an Essential": reopen its pinned page (Zen's default), or resume its tab. */
    internal fun bindEssentialTap(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) = segmented(
        context,
        group,
        ESSENTIAL_TAP_KEY,
        R.string.zeno_settings_essential_tap,
        listOf(
            Option(PinTapAction.Reopen, R.string.zeno_tap_reopen),
            Option(PinTapAction.Resume, R.string.zeno_tap_resume),
        ),
        store.essentialTap,
    )

    /** "Tapping a Pinned Tab": resume its tab (Zen's default), or reopen the pinned page. */
    internal fun bindPinnedTap(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) = segmented(
        context,
        group,
        PINNED_TAP_KEY,
        R.string.zeno_settings_pinned_tap,
        listOf(
            Option(PinTapAction.Reopen, R.string.zeno_tap_reopen),
            Option(PinTapAction.Resume, R.string.zeno_tap_resume),
        ),
        store.pinnedTap,
    )

    /** How tall tab rows are. */
    internal fun bindTabRows(        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) = segmented(
        context,
        group,
        TAB_ROWS_KEY,
        R.string.zeno_group_rows,
        listOf(Option(TabRows.Comfortable, R.string.zeno_tab_rows_comfortable), Option(TabRows.Compact, R.string.zeno_tab_rows_compact)),
        store.tabRows,
    )

    /** How much the Sidebar animates; the line under the title says what the choice means. */
    internal fun bindAnimations(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) = segmented(
        context,
        group,
        ANIMATIONS_KEY,
        R.string.zeno_group_animations,
        listOf(
            Option(AnimationLevel.Full, R.string.zeno_animations_full),
            Option(AnimationLevel.Reduced, R.string.zeno_animations_reduced),
            Option(AnimationLevel.Off, R.string.zeno_animations_off),
        ),
        store.animations,
    ) {
        when (it) {
            AnimationLevel.Full -> R.string.zeno_animations_full_summary
            AnimationLevel.Reduced -> R.string.zeno_animations_reduced_summary
            AnimationLevel.Off -> R.string.zeno_animations_off_summary
        }
    }

    /** Which system bars are hidden: none, the status bar, or both. */
    internal fun bindFullScreen(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) = segmented(
        context,
        group,
        FULL_SCREEN_KEY,
        R.string.zeno_settings_full_screen,
        listOf(
            Option(FullScreen.Off, R.string.zeno_full_screen_off),
            Option(FullScreen.StatusBar, R.string.zeno_full_screen_status),
            Option(FullScreen.Both, R.string.zeno_full_screen_both),
        ),
        store.fullScreen,
    ) {
        when (it) {
            FullScreen.Off -> null
            FullScreen.StatusBar -> R.string.zeno_full_screen_status_summary
            FullScreen.Both -> R.string.zeno_full_screen_both_summary
        }
    }

    /** How many Essentials sit in a row. */
    internal fun bindEssentialsPerRow(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) = choiceRow(
        context,
        group,
        ESSENTIALS_PER_ROW_KEY,
        R.string.zeno_group_per_row,
        listOf(
            Option(EssentialsPerRow.Auto, R.string.zeno_essentials_auto),
            Option(EssentialsPerRow.Three, R.string.zeno_essentials_three),
            Option(EssentialsPerRow.Four, R.string.zeno_essentials_four),
            Option(EssentialsPerRow.Five, R.string.zeno_essentials_five),
        ),
        store.essentialsPerRow,
    )

    /** A close button on every tab, or (off) only on the selected one. */
    internal fun bindCloseButtons(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ): SwitchPreferenceCompat =
        switch(
            context = context,
            group = group,
            key = CLOSE_BUTTONS_KEY,
            title = R.string.zeno_settings_close_every,
            summary = null,
            summaryOff = R.string.zeno_settings_close_every_off,
            value = store.closeButtons.value == CloseButtons.EveryTab,
            onChange = { every -> store.closeButtons.set(if (every) CloseButtons.EveryTab else CloseButtons.SelectedTab) },
        )

    /** Auto-Sleep's timer: how long a tab goes unused before it sleeps. */
    internal fun bindSleepTimer(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) = choiceRow(
        context,
        group,
        SLEEP_TIMER_KEY,
        R.string.zeno_settings_sleep_timer,
        listOf(
            Option(SleepTimer.Off, R.string.zeno_sleep_off),
            Option(SleepTimer.Minutes15, R.string.zeno_sleep_15m),
            Option(SleepTimer.Minutes30, R.string.zeno_sleep_30m),
            Option(SleepTimer.Hour1, R.string.zeno_sleep_1h),
            Option(SleepTimer.Hours6, R.string.zeno_sleep_6h),
        ),
        store.sleepTimer,
    )

    /** "New tab opens": the Search Pop-up, Fenix's home page, or a blank page. */
    internal fun bindNewTab(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ) = choiceRow(
        context,
        group,
        NEW_TAB_KEY,
        R.string.zeno_settings_new_tab,
        listOf(
            Option(NewTabBehaviour.Search, R.string.zeno_new_tab_search),
            Option(NewTabBehaviour.HomePage, R.string.zeno_new_tab_home),
            Option(NewTabBehaviour.Blank, R.string.zeno_new_tab_blank),
        ),
        store.newTabBehaviour,
    )

    /** The address bar's place, as pictures: Fenix's toolbar beside the Sidebar, or only the Sidebar. */
    internal fun bindLayout(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
        onChosen: (AddressBarLayout) -> Unit = {},
    ): PicturePickerPreference<AddressBarLayout> {
        val right = store.sidebarSide.value == SidebarSide.Right
        return picker(
            context,
            group,
            LAYOUT_KEY,
            R.string.zeno_settings_layout,
            listOf(
                Option(
                    AddressBarLayout.Top,
                    R.string.zeno_layout_top,
                    if (right) R.drawable.zeno_ic_address_in_toolbar_right_24 else R.drawable.zeno_ic_address_in_toolbar_24,
                    R.string.zeno_layout_top_caption,
                ),
                Option(
                    AddressBarLayout.Sidebar,
                    R.string.zeno_layout_sidebar,
                    if (right) R.drawable.zeno_ic_address_in_sidebar_right_24 else R.drawable.zeno_ic_address_in_sidebar_24,
                    R.string.zeno_layout_sidebar_caption,
                ),
            ),
            store.addressBarLayout.value,
        ) {
            store.addressBarLayout.set(it)
            onChosen(it)
        }
    }

    /**
     * Fenix's tab counter and New tab kept in its toolbar beside a Sidebar (issue #7). Only the
     * Sidebar and toolbar layout has that toolbar, so the switch shows only with it.
     */
    internal fun bindToolbarTabButtons(
        context: Context,
        group: PreferenceGroup,
        store: SidebarModeStore,
    ): SwitchPreferenceCompat =
        switchFor(context, group, TOOLBAR_TAB_BUTTONS_KEY, store.toolbarTabButtons, R.string.zeno_settings_toolbar_tab_buttons, R.string.zeno_settings_toolbar_tab_buttons_summary)
            .apply { isVisible = store.addressBarLayout.value == AddressBarLayout.Top }

    /** A [Setting] as segmented buttons: finds or adds the row and shows the stored value. */
    private fun <T> segmented(
        context: Context,
        group: PreferenceGroup,
        key: String,
        title: Int,
        options: List<Option<T>>,
        setting: Setting<T>,
        summaryFor: (T) -> Int? = { null },
    ): SegmentedPreference<T> =
        findOrAdd(group, key, setting.value) {
            SegmentedPreference(context, options, setting.value, setting::set, summaryFor).apply { this.title = context.getString(title) }
        }

    /** A choice as a picture picker: finds or adds it and shows [current]. */
    private fun <T> picker(
        context: Context,
        group: PreferenceGroup,
        key: String,
        title: Int,
        options: List<Option<T>>,
        current: T,
        onChoose: (T) -> Unit,
    ): PicturePickerPreference<T> =
        findOrAdd(group, key, current) {
            PicturePickerPreference(context, options, current, onChoose).apply { this.title = context.getString(title) }
        }

    /** A [Setting] as a row showing its value, opening a dialog: finds or adds it and shows the stored value. */
    private fun <T> choiceRow(
        context: Context,
        group: PreferenceGroup,
        key: String,
        title: Int,
        options: List<Option<T>>,
        setting: Setting<T>,
    ): ChoiceRowPreference<T> =
        findOrAdd(group, key, setting.value) {
            ChoiceRowPreference(context, options, setting.value, setting::set).apply { this.title = context.getString(title) }
        }

    /** The row keyed [key] in [group] showing [value]; [make] adds it the first time the screen is filled. */
    @Suppress("UNCHECKED_CAST")
    private fun <T, P> findOrAdd(
        group: PreferenceGroup,
        key: String,
        value: T,
        make: () -> P,
    ): P where P : Preference, P : Choice<T> {
        val existing = group.findPreference<Preference>(key) as? P
        if (existing != null) {
            existing.show(value)
            return existing
        }
        return make().apply {
            this.key = key
            group.addPreference(this)
        }
    }

    /** Lets users add or remove custom website domains pinned to the Sidebar (Essentials). */
    internal fun bindSidebarWebsites(
        context: Context,
        group: PreferenceGroup,
    ) {
        val essentials = Essentials(PreferencesEssentialsRepository.get(context))
        val pref =
            group.findPreference<Preference>(SIDEBAR_WEBSITES_KEY)
                ?: Preference(context).apply {
                    key = SIDEBAR_WEBSITES_KEY
                    title = context.getString(R.string.zeno_settings_sidebar_websites)
                    isPersistent = false
                    isIconSpaceReserved = false
                    group.addPreference(this)
                }

        fun updateSummary() {
            val count = essentials.essentials.value.size
            pref.summary =
                if (count == 0) {
                    context.getString(R.string.zeno_settings_sidebar_websites_summary_empty)
                } else {
                    context.getString(R.string.zeno_settings_sidebar_websites_summary_count, count)
                }
        }

        pref.setOnPreferenceClickListener {
            showManageSidebarWebsitesDialog(context, essentials) {
                updateSummary()
            }
            true
        }
        updateSummary()
    }

    private fun normalizeSidebarDomainUrl(raw: String): Pair<String, String>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val withScheme =
            if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
                trimmed
            } else {
                "https://$trimmed"
            }
        val uri = runCatching { Uri.parse(withScheme) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() && it.contains('.') } ?: return null
        val normalizedUrl = uri.toString()
        val defaultTitle =
            host.removePrefix("www.")
                .substringBefore('.')
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                .ifBlank { host }
        return normalizedUrl to defaultTitle
    }

    private fun showManageSidebarWebsitesDialog(
        context: Context,
        essentials: Essentials,
        onChanged: () -> Unit,
    ) {
        val density = context.resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val smallPad = (8 * density).toInt()

        val root =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, smallPad, pad, smallPad)
            }

        val domainInput =
            EditText(context).apply {
                hint = context.getString(R.string.zeno_settings_sidebar_websites_hint_domain)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                isSingleLine = true
            }
        val nameInput =
            EditText(context).apply {
                hint = context.getString(R.string.zeno_settings_sidebar_websites_hint_name)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                isSingleLine = true
            }
        val addButton =
            Button(context).apply {
                text = context.getString(R.string.zeno_settings_sidebar_websites_add)
            }
        val errorView =
            TextView(context).apply {
                textSize = 12f
                setTextColor(0xFFD93025.toInt())
                visibility = android.view.View.GONE
                setPadding(0, (4 * density).toInt(), 0, (4 * density).toInt())
            }
        val listContainer =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, smallPad, 0, 0)
            }

        fun rebuildList() {
            listContainer.removeAllViews()
            val items = essentials.essentials.value
            if (items.isEmpty()) {
                listContainer.addView(
                    TextView(context).apply {
                        text = context.getString(R.string.zeno_settings_sidebar_websites_empty)
                        alpha = 0.7f
                        setPadding(0, smallPad, 0, smallPad)
                    },
                )
                return
            }
            items.forEach { item ->
                val row =
                    LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, (6 * density).toInt(), 0, (6 * density).toInt())
                    }
                val textCol =
                    LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                textCol.addView(
                    TextView(context).apply {
                        text = item.displayName
                        textSize = 15f
                        maxLines = 1
                    },
                )
                textCol.addView(
                    TextView(context).apply {
                        text = Uri.parse(item.url).host ?: item.url
                        textSize = 12f
                        alpha = 0.7f
                        maxLines = 1
                    },
                )
                val removeBtn =
                    Button(context).apply {
                        text = context.getString(R.string.zeno_settings_sidebar_websites_remove)
                        setOnClickListener {
                            essentials.unpin(item.url)
                            rebuildList()
                            onChanged()
                        }
                    }
                row.addView(textCol)
                row.addView(removeBtn)
                listContainer.addView(row)
            }
        }

        addButton.setOnClickListener {
            val parsed = normalizeSidebarDomainUrl(domainInput.text?.toString().orEmpty())
            if (parsed == null) {
                errorView.text = context.getString(R.string.zeno_settings_sidebar_websites_invalid)
                errorView.visibility = android.view.View.VISIBLE
                return@setOnClickListener
            }
            val (url, defaultTitle) = parsed
            val title = nameInput.text?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: defaultTitle
            when (essentials.pinUrl(url = url, title = title)) {
                PinResult.Pinned -> {
                    errorView.visibility = android.view.View.GONE
                    domainInput.setText("")
                    nameInput.setText("")
                    rebuildList()
                    onChanged()
                    Toast.makeText(
                        context,
                        context.getString(R.string.zeno_settings_sidebar_websites_added, title),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                PinResult.AlreadyPinned -> {
                    errorView.text = context.getString(R.string.zeno_settings_sidebar_websites_exists)
                    errorView.visibility = android.view.View.VISIBLE
                }
                PinResult.Full -> {
                    errorView.text = context.getString(R.string.zeno_settings_sidebar_websites_full, ESSENTIALS_CAP)
                    errorView.visibility = android.view.View.VISIBLE
                }
                PinResult.PrivateRefused -> {
                    errorView.text = context.getString(R.string.zeno_settings_sidebar_websites_invalid)
                    errorView.visibility = android.view.View.VISIBLE
                }
            }
        }

        root.addView(domainInput)
        root.addView(nameInput)
        root.addView(errorView)
        root.addView(addButton)
        root.addView(listContainer)
        rebuildList()

        val scrollView = ScrollView(context).apply { addView(root) }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.zeno_settings_sidebar_websites)
            .setView(scrollView)
            .setPositiveButton(R.string.zeno_settings_sidebar_websites_done, null)
            .show()
    }
}
