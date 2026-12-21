/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import androidx.annotation.StringRes
import org.mozilla.fenix.R

/**
 * Top-level Settings sections shown in Zeno's main Settings screen, in display order.
 */
enum class SettingsGroup(@StringRes val titleRes: Int) {
    GENERAL(R.string.preferences_category_general),
    APPEARANCE(R.string.zeno_settings_category_appearance),
    PRIVACY_AND_SECURITY(R.string.preferences_category_privacy_security),
    BROWSER_FEATURES(R.string.zeno_settings_category_browser_features),
    AUTOFILL_AND_PASSWORDS(R.string.zeno_settings_category_autofill_passwords),
    ADVANCED(R.string.preferences_category_advanced),
    ABOUT_AND_SUPPORT(R.string.zeno_settings_category_about_support),
}

/**
 * Metadata for one authoritative top-level setting entry.
 *
 * Each functionality has exactly one [keyRes] across the entire Settings hierarchy.
 */
data class SettingEntrySpec(
    @StringRes val keyRes: Int,
    val group: SettingsGroup,
    val keywords: List<String>,
)

/**
 * Centralized registry of Zeno's main Settings structure and authoritative preference keys.
 *
 * Used by [SettingsSearch] and [ZenoSettingsSearchProvider] so that keywords, groups, and
 * navigation destinations stay consistent without duplicate entries across categories.
 */
object SettingsRegistry {
    const val FEEDBACK_URL = "https://github.com/RaxDev6/Zeno-browser/issues"

    /**
     * Preference keys that are owned by the main Settings screen and must NOT be duplicated
     * inside the [ZenoSettings] submenu.
     */
    val mainSettingsOwnedCategories: Set<SettingsCategory> =
        setOf(
            SettingsCategory.Media,
            SettingsCategory.IncognitoSecurity,
            SettingsCategory.Themes,
            SettingsCategory.Fonts,
            SettingsCategory.Backup,
            SettingsCategory.ZenSync,
        )

    /**
     * Authoritative entries across all 7 top-level groups, used for enriched keyword search
     * and validation.
     */
    val entries: List<SettingEntrySpec> =
        listOf(
            // GENERAL
            SettingEntrySpec(R.string.pref_key_zeno_profiles, SettingsGroup.GENERAL, listOf("profile", "profiles", "account", "switch", "workspace")),
            SettingEntrySpec(R.string.pref_key_search_settings, SettingsGroup.GENERAL, listOf("search", "engine", "google", "duckduckgo", "bing", "default search")),
            SettingEntrySpec(R.string.pref_key_home, SettingsGroup.GENERAL, listOf("homepage", "home", "start page", "opening screen", "shortcuts", "wallpaper")),
            SettingEntrySpec(R.string.pref_key_zeno_new_tab_behavior, SettingsGroup.GENERAL, listOf("new tab", "blank", "full page", "search box")),
            SettingEntrySpec(R.string.pref_key_tabs, SettingsGroup.GENERAL, listOf("tabs", "tab management", "close tabs", "inactive tabs", "grid", "list")),
            SettingEntrySpec(R.string.pref_key_language, SettingsGroup.GENERAL, listOf("language", "locale", "region")),
            SettingEntrySpec(R.string.pref_key_translation, SettingsGroup.GENERAL, listOf("translate", "translation", "languages")),
            SettingEntrySpec(R.string.pref_key_zeno_interests, SettingsGroup.GENERAL, listOf("interests", "news", "topics", "feed")),
            SettingEntrySpec(R.string.pref_key_make_default_browser, SettingsGroup.GENERAL, listOf("default browser", "default app", "links")),
            // APPEARANCE
            SettingEntrySpec(R.string.pref_key_customize, SettingsGroup.APPEARANCE, listOf("customize", "appearance", "app icon", "light", "dark", "darkest", "oled", "night mode", "forced dark", "toolbar", "address bar", "gestures", "tab strip")),
            SettingEntrySpec(R.string.pref_key_zeno_themes, SettingsGroup.APPEARANCE, listOf("theme", "themes", "accent", "color", "colour", "palette")),
            SettingEntrySpec(R.string.pref_key_zeno_fonts, SettingsGroup.APPEARANCE, listOf("font", "fonts", "typeface", "text style")),
            SettingEntrySpec(R.string.pref_key_accessibility, SettingsGroup.APPEARANCE, listOf("accessibility", "font size", "text size", "zoom", "webpage appearance")),
            SettingEntrySpec(R.string.pref_key_zeno_sidebar_settings, SettingsGroup.APPEARANCE, listOf("sidebar", "dock", "width", "look and feel", "spaces", "rounded frame", "corner radius")),
            // PRIVACY & SECURITY
            SettingEntrySpec(R.string.pref_key_tracking_protection_settings, SettingsGroup.PRIVACY_AND_SECURITY, listOf("shields", "ad blocking", "tracking protection", "trackers", "cookies", "fingerprinters", "cryptominers", "gpc", "privacy")),
            SettingEntrySpec(R.string.pref_key_https_only_settings, SettingsGroup.PRIVACY_AND_SECURITY, listOf("https", "https only", "ssl", "secure")),
            SettingEntrySpec(R.string.pref_key_doh_settings, SettingsGroup.PRIVACY_AND_SECURITY, listOf("dns", "doh", "dns over https", "security")),
            SettingEntrySpec(R.string.pref_key_site_permissions, SettingsGroup.PRIVACY_AND_SECURITY, listOf("permissions", "camera", "microphone", "location", "autoplay", "site settings")),
            SettingEntrySpec(R.string.pref_key_private_browsing, SettingsGroup.PRIVACY_AND_SECURITY, listOf("private", "incognito", "lock", "fingerprint", "biometric", "screenshot")),
            SettingEntrySpec(R.string.pref_key_delete_browsing_data, SettingsGroup.PRIVACY_AND_SECURITY, listOf("clear", "delete", "browsing data", "history", "cache", "cookies")),
            SettingEntrySpec(R.string.pref_key_delete_browsing_data_on_quit_preference, SettingsGroup.PRIVACY_AND_SECURITY, listOf("delete on quit", "clear on exit", "auto clear")),
            SettingEntrySpec(R.string.pref_key_notifications, SettingsGroup.PRIVACY_AND_SECURITY, listOf("notifications", "alerts", "permission")),
            SettingEntrySpec(R.string.pref_key_local_network_access, SettingsGroup.PRIVACY_AND_SECURITY, listOf("local network", "lan", "permission")),
            // BROWSER FEATURES
            SettingEntrySpec(R.string.pref_key_addons, SettingsGroup.BROWSER_FEATURES, listOf("extensions", "addons", "add-ons", "plugins")),
            SettingEntrySpec(R.string.pref_key_downloads, SettingsGroup.BROWSER_FEATURES, listOf("downloads", "download manager", "storage", "files")),
            SettingEntrySpec(R.string.pref_key_zeno_media, SettingsGroup.BROWSER_FEATURES, listOf("media", "playback", "background play", "pip", "picture in picture", "speed", "widevine", "drm", "youtube", "shorts")),
            SettingEntrySpec(R.string.pref_key_open_links_in_apps, SettingsGroup.BROWSER_FEATURES, listOf("open links", "external apps", "default app")),
            SettingEntrySpec(R.string.pref_key_zeno_sync_settings, SettingsGroup.BROWSER_FEATURES, listOf("zen sync", "sync", "desktop", "spaces")),
            SettingEntrySpec(R.string.pref_key_zeno_backup, SettingsGroup.BROWSER_FEATURES, listOf("backup", "export", "import", "restore")),
            // AUTOFILL & PASSWORDS
            SettingEntrySpec(R.string.pref_key_passwords, SettingsGroup.AUTOFILL_AND_PASSWORDS, listOf("password", "passwords", "logins", "saved passwords", "password manager", "credentials")),
            SettingEntrySpec(R.string.pref_key_credit_cards, SettingsGroup.AUTOFILL_AND_PASSWORDS, listOf("autofill", "credit card", "payment", "address", "form", "cards")),
            SettingEntrySpec(R.string.pref_key_email_masks, SettingsGroup.AUTOFILL_AND_PASSWORDS, listOf("email", "mask", "relay")),
            // ADVANCED
            SettingEntrySpec(R.string.pref_key_firefox_labs, SettingsGroup.ADVANCED, listOf("experimental", "labs", "features", "flags")),
            SettingEntrySpec(R.string.pref_key_remote_debugging, SettingsGroup.ADVANCED, listOf("developer", "remote debugging", "usb", "adb")),
            SettingEntrySpec(R.string.pref_key_enable_gecko_logs, SettingsGroup.ADVANCED, listOf("developer", "gecko", "logs", "debug")),
            // ABOUT & SUPPORT
            SettingEntrySpec(R.string.pref_key_about, SettingsGroup.ABOUT_AND_SUPPORT, listOf("about", "version", "geckoview", "engine", "legal", "copyright", "build")),
            SettingEntrySpec(R.string.pref_key_open_source_licenses, SettingsGroup.ABOUT_AND_SUPPORT, listOf("licenses", "licences", "open source", "notices", "libraries")),
            SettingEntrySpec(R.string.pref_key_zeno_support, SettingsGroup.ABOUT_AND_SUPPORT, listOf("support", "donate", "upi", "qr", "chai", "coffee", "developer")),
            SettingEntrySpec(R.string.pref_key_zeno_feedback, SettingsGroup.ABOUT_AND_SUPPORT, listOf("feedback", "bug", "report", "issue", "github", "feature request")),
            SettingEntrySpec(R.string.pref_key_zeno_whats_new, SettingsGroup.ABOUT_AND_SUPPORT, listOf("updates", "what's new", "changelog", "release")),
            SettingEntrySpec(R.string.pref_key_zeno_replay_tour, SettingsGroup.ABOUT_AND_SUPPORT, listOf("tour", "guide", "onboarding", "help")),
        )

    private val byKeyRes: Map<Int, SettingEntrySpec> = entries.associateBy { it.keyRes }

    fun entryForKeyRes(@StringRes keyRes: Int): SettingEntrySpec? = byKeyRes[keyRes]
}
