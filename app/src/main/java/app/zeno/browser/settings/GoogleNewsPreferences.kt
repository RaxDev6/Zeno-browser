/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.content.Context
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
import androidx.preference.PreferenceGroup
import androidx.preference.SwitchPreferenceCompat
import app.zeno.browser.news.BuiltInNewsProvider
import app.zeno.browser.news.CustomNewsProvider
import app.zeno.browser.news.GoogleNewsInterest
import app.zeno.browser.news.GoogleNewsRepository
import app.zeno.browser.news.GoogleNewsTopic
import app.zeno.browser.news.NewsLanguage
import app.zeno.browser.news.NewsProviderRegistry
import app.zeno.browser.news.RegionalNewsSource
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.getPreferenceKey

/**
 * Installs Zeno's News settings screen: toggles, topic personalization,
 * built-in providers, and custom RSS/Atom provider management.
 */
object GoogleNewsPreferences {
    private const val PROVIDERS_CATEGORY_KEY = "zeno_news_providers_category"
    private const val CUSTOM_CATEGORY_KEY = "zeno_news_custom_providers_category"
    private const val PROVIDER_ROW_PREFIX = "zeno_news_provider_"

    fun install(
        context: Context,
        screen: PreferenceGroup,
    ) {
        val settings = context.components.settings
        val enableKey = context.getPreferenceKey(R.string.pref_key_zeno_google_news_enabled)
        val visibleKey = context.getPreferenceKey(R.string.pref_key_zeno_google_news_feed_visible)
        val languageKey = "pref_key_zeno_news_language_picker"
        val regionalSourcesKey = "pref_key_zeno_news_regional_sources_picker"
        val interestsKey = context.getPreferenceKey(R.string.pref_key_zeno_google_news_edit_interests)
        val resetKey = context.getPreferenceKey(R.string.pref_key_zeno_google_news_reset)
        val addProviderKey = context.getPreferenceKey(R.string.pref_key_zeno_news_add_provider)

        val languagePref =
            screen.findPreference<Preference>(languageKey)
                ?: Preference(context).apply {
                    key = languageKey
                    title = context.getString(R.string.zeno_news_language_title)
                    isIconSpaceReserved = false
                    order = 2
                    screen.addPreference(this)
                }

        val regionalSourcesPref =
            screen.findPreference<Preference>(regionalSourcesKey)
                ?: Preference(context).apply {
                    key = regionalSourcesKey
                    title = context.getString(R.string.zeno_news_sources_title)
                    isIconSpaceReserved = false
                    order = 3
                    screen.addPreference(this)
                }

        fun refreshLanguageAndSourcesSummary() {
            val lang = GoogleNewsRepository.getSelectedLanguage(context)
            languagePref.summary = "${lang.nativeName} (${lang.displayName})"
            val available = RegionalNewsSource.sourcesFor(lang)
            regionalSourcesPref.isVisible = available.isNotEmpty()
            if (available.isNotEmpty()) {
                val enabledIds = GoogleNewsRepository.getEnabledRegionalSourceIds(context, lang)
                val names =
                    available
                        .filter { src -> enabledIds.any { it.equals(src.id, ignoreCase = true) } }
                        .map { "${it.nativeName} (${it.name})" }
                regionalSourcesPref.summary =
                    if (names.isEmpty()) {
                        context.getString(R.string.zeno_news_sources_marathi_summary)
                    } else {
                        names.joinToString(", ")
                    }
            }
        }
        refreshLanguageAndSourcesSummary()

        languagePref.setOnPreferenceClickListener {
            showLanguageDialog(context) {
                refreshLanguageAndSourcesSummary()
            }
            true
        }

        regionalSourcesPref.setOnPreferenceClickListener {
            showRegionalSourcesDialog(context) {
                refreshLanguageAndSourcesSummary()
            }
            true
        }

        val visiblePref =
            screen.findPreference<SwitchPreferenceCompat>(visibleKey)
                ?: SwitchPreferenceCompat(context).apply {
                    key = visibleKey
                    title = context.getString(R.string.zeno_google_news_pref_visible_title)
                    summary = context.getString(R.string.zeno_google_news_pref_visible_summary)
                    isIconSpaceReserved = false
                    order = 2
                    screen.addPreference(this)
                }
        visiblePref.isChecked = settings.zenoGoogleNewsFeedVisible
        visiblePref.isVisible = false
        visiblePref.isEnabled = settings.zenoGoogleNewsEnabled
        visiblePref.setOnPreferenceChangeListener { _, newValue ->
            settings.zenoGoogleNewsFeedVisible = newValue as Boolean
            true
        }

        val interestsPref =
            screen.findPreference<Preference>(interestsKey)
                ?: Preference(context).apply {
                    key = interestsKey
                    title = context.getString(R.string.zeno_google_news_pref_interests_title)
                    isIconSpaceReserved = false
                    order = 3
                    screen.addPreference(this)
                }

        fun refreshInterestsSummary() {
            val selected = GoogleNewsRepository.getSelectedInterests(context)
            interestsPref.summary =
                if (selected.isEmpty()) {
                    context.getString(R.string.zeno_google_news_pref_interests_none)
                } else {
                    selected.joinToString(", ") { "${it.emoji} ${it.label}" }
                }
        }
        refreshInterestsSummary()

        interestsPref.setOnPreferenceClickListener {
            showEditInterestsDialog(context) {
                refreshInterestsSummary()
            }
            true
        }

        val enablePref =
            screen.findPreference<SwitchPreferenceCompat>(enableKey)
                ?: SwitchPreferenceCompat(context).apply {
                    key = enableKey
                    title = context.getString(R.string.zeno_google_news_pref_enable_title)
                    summary = context.getString(R.string.zeno_google_news_pref_enable_summary)
                    isIconSpaceReserved = false
                    order = 1
                    screen.addPreference(this)
                }
        enablePref.isChecked = settings.zenoGoogleNewsEnabled
        enablePref.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as Boolean
            settings.zenoGoogleNewsEnabled = enabled
            visiblePref.isEnabled = enabled
            if (enabled) {
                settings.zenoGoogleNewsFeedVisible = true
                visiblePref.isChecked = true
            }
            if (enabled && !settings.zenoGoogleNewsSetupCompleted) {
                showEditInterestsDialog(context) {
                    refreshInterestsSummary()
                }
            }
            true
        }

        val resetPref =
            screen.findPreference<Preference>(resetKey)
                ?: Preference(context).apply {
                    key = resetKey
                    title = context.getString(R.string.zeno_google_news_pref_reset_title)
                    summary = context.getString(R.string.zeno_google_news_pref_reset_summary)
                    isIconSpaceReserved = false
                    order = 4
                    screen.addPreference(this)
                }
        resetPref.setOnPreferenceClickListener {
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.zeno_google_news_reset_confirm_title)
                .setMessage(R.string.zeno_google_news_reset_confirm_body)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    GoogleNewsRepository.resetPersonalization(context)
                    refreshInterestsSummary()
                    Toast.makeText(
                        context,
                        context.getString(R.string.zeno_google_news_reset_done),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                .show()
            true
        }

        val providersCategory =
            screen.findPreference<PreferenceCategory>(PROVIDERS_CATEGORY_KEY)
                ?: PreferenceCategory(context).apply {
                    key = PROVIDERS_CATEGORY_KEY
                    title = context.getString(R.string.zeno_news_providers_group)
                    isIconSpaceReserved = false
                    order = 10
                    screen.addPreference(this)
                }

        val customCategory =
            screen.findPreference<PreferenceCategory>(CUSTOM_CATEGORY_KEY)
                ?: PreferenceCategory(context).apply {
                    key = CUSTOM_CATEGORY_KEY
                    title = context.getString(R.string.zeno_news_custom_providers_group)
                    isIconSpaceReserved = false
                    order = 20
                    screen.addPreference(this)
                }

        fun rebuildProviders() {
            val activeId = NewsProviderRegistry.getActiveProviderId(context)

            providersCategory.removeAll()
            BuiltInNewsProvider.entries.forEachIndexed { index, provider ->
                val isSelected = provider.id == activeId
                providersCategory.addPreference(
                    Preference(context).apply {
                        key = "$PROVIDER_ROW_PREFIX${provider.id}"
                        title = if (isSelected) "✓ ${provider.displayName}" else provider.displayName
                        summary =
                            if (isSelected) {
                                context.getString(R.string.zeno_news_provider_active)
                            } else {
                                provider.description
                            }
                        isIconSpaceReserved = false
                        order = index
                        setOnPreferenceClickListener {
                            NewsProviderRegistry.setActiveProviderId(context, provider.id)
                            rebuildProviders()
                            true
                        }
                    },
                )
            }

            customCategory.removeAll()
            val customProviders = NewsProviderRegistry.getCustomProviders(context)
            customProviders.forEachIndexed { index, custom ->
                val isSelected = custom.id == activeId
                customCategory.addPreference(
                    Preference(context).apply {
                        key = "$PROVIDER_ROW_PREFIX${custom.id}"
                        title = if (isSelected) "✓ ${custom.name}" else custom.name
                        summary =
                            if (isSelected) {
                                "${context.getString(R.string.zeno_news_provider_active)} · ${custom.feedUrl}"
                            } else {
                                custom.feedUrl
                            }
                        isIconSpaceReserved = false
                        order = index
                        setOnPreferenceClickListener {
                            showCustomProviderActionsDialog(context, custom) {
                                rebuildProviders()
                            }
                            true
                        }
                    },
                )
            }

            customCategory.addPreference(
                Preference(context).apply {
                    key = addProviderKey
                    title = context.getString(R.string.zeno_news_add_more_providers)
                    summary = context.getString(R.string.zeno_news_add_more_providers_summary)
                    isIconSpaceReserved = false
                    order = customProviders.size + 1
                    setOnPreferenceClickListener {
                        showAddProviderDialog(context) {
                            rebuildProviders()
                        }
                        true
                    }
                },
            )
        }

        rebuildProviders()
    }

    private fun showLanguageDialog(
        context: Context,
        onUpdated: () -> Unit,
    ) {
        val languages = NewsLanguage.entries
        val current = GoogleNewsRepository.getSelectedLanguage(context)
        val labels = languages.map { "${it.nativeName}  ·  ${it.displayName}" }.toTypedArray()
        val checkedIndex = languages.indexOf(current).coerceAtLeast(0)
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.zeno_news_language_title)
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                val chosen = languages[which]
                GoogleNewsRepository.saveSelectedLanguage(context, chosen)
                if (chosen == NewsLanguage.MARATHI &&
                    context.components.settings.zenoNewsRegionalSourcesJson.isBlank()
                ) {
                    GoogleNewsRepository.saveEnabledRegionalSourceIds(
                        context,
                        RegionalNewsSource.defaultSourceIdsFor(chosen),
                    )
                }
                NewsProviderRegistry.setActiveProviderId(context, BuiltInNewsProvider.NEWS.id)
                dialog.dismiss()
                onUpdated()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showRegionalSourcesDialog(
        context: Context,
        onUpdated: () -> Unit,
    ) {
        val language = GoogleNewsRepository.getSelectedLanguage(context)
        val available = RegionalNewsSource.sourcesFor(language)
        if (available.isEmpty()) return
        val enabledIds = GoogleNewsRepository.getEnabledRegionalSourceIds(context, language).toMutableSet()
        val labels = available.map { "${it.nativeName} (${it.name})" }.toTypedArray()
        val checked = BooleanArray(available.size) { idx ->
            enabledIds.any { it.equals(available[idx].id, ignoreCase = true) }
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.zeno_news_sources_title)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                val id = available[which].id
                if (isChecked) {
                    enabledIds.add(id)
                } else {
                    enabledIds.removeAll { it.equals(id, ignoreCase = true) }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.zeno_space_save) { _, _ ->
                val finalIds =
                    if (enabledIds.isEmpty()) {
                        RegionalNewsSource.defaultSourceIdsFor(language)
                    } else {
                        enabledIds.toList()
                    }
                GoogleNewsRepository.saveEnabledRegionalSourceIds(context, finalIds)
                onUpdated()
            }
            .show()
    }

    private fun showCustomProviderActionsDialog(
        context: Context,
        provider: CustomNewsProvider,
        onUpdated: () -> Unit,
    ) {
        val options =
            arrayOf(
                context.getString(R.string.zeno_news_provider_set_default),
                context.getString(R.string.zeno_news_provider_rename),
                context.getString(R.string.zeno_news_provider_remove),
            )
        MaterialAlertDialogBuilder(context)
            .setTitle(provider.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        NewsProviderRegistry.setActiveProviderId(context, provider.id)
                        onUpdated()
                    }
                    1 -> showRenameProviderDialog(context, provider, onUpdated)
                    2 -> {
                        NewsProviderRegistry.removeCustomProvider(context, provider.id)
                        onUpdated()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showRenameProviderDialog(
        context: Context,
        provider: CustomNewsProvider,
        onUpdated: () -> Unit,
    ) {
        val density = context.resources.displayMetrics.density
        val pad = (20 * density).toInt()
        val input =
            EditText(context).apply {
                setText(provider.name)
                hint = context.getString(R.string.zeno_news_provider_name_hint)
                inputType = InputType.TYPE_CLASS_TEXT
                setSelection(text.length)
            }
        val wrapper =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, pad / 2, pad, 0)
                addView(input)
            }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.zeno_news_provider_rename)
            .setView(wrapper)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.zeno_space_save) { _, _ ->
                NewsProviderRegistry.renameCustomProvider(context, provider.id, input.text.toString())
                onUpdated()
            }
            .show()
    }

    private fun showAddProviderDialog(
        context: Context,
        onUpdated: () -> Unit,
    ) {
        val density = context.resources.displayMetrics.density
        val pad = (20 * density).toInt()
        val container =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, pad / 2, pad, 0)
            }

        val nameInput =
            EditText(context).apply {
                hint = context.getString(R.string.zeno_news_provider_name_hint)
                inputType = InputType.TYPE_CLASS_TEXT
            }
        val urlInput =
            EditText(context).apply {
                hint = context.getString(R.string.zeno_news_provider_custom_url_hint)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            }

        val customHeader =
            TextView(context).apply {
                text = context.getString(R.string.zeno_news_provider_add_rss)
                setPadding(0, 0, 0, (6 * density).toInt())
            }
        container.addView(customHeader)
        container.addView(nameInput)
        container.addView(urlInput)

        val catalogHeader =
            TextView(context).apply {
                text = context.getString(R.string.zeno_news_provider_supported_directory)
                setPadding(0, (14 * density).toInt(), 0, (6 * density).toInt())
            }
        container.addView(catalogHeader)

        val existingUrls = NewsProviderRegistry.getCustomProviders(context).map { it.feedUrl }.toSet()
        val catalogContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        var dialogRef: androidx.appcompat.app.AlertDialog? = null

        NewsProviderRegistry.supportedCatalog.forEach { entry ->
            val alreadyAdded = existingUrls.contains(entry.feedUrl)
            val rowBtn =
                Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                    text = if (alreadyAdded) "✓ ${entry.name}" else "+ ${entry.name} — ${entry.description}"
                    isEnabled = !alreadyAdded
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    isAllCaps = false
                    setOnClickListener {
                        val added = NewsProviderRegistry.addCustomProvider(context, entry.name, entry.feedUrl)
                        if (added != null) {
                            NewsProviderRegistry.setActiveProviderId(context, added.id)
                            dialogRef?.dismiss()
                            onUpdated()
                        }
                    }
                }
            catalogContainer.addView(rowBtn)
        }

        val scroll = ScrollView(context).apply { addView(catalogContainer) }
        container.addView(
            scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (200 * density).toInt()),
        )

        val dialog =
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.zeno_news_add_more_providers)
                .setView(container)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.zeno_google_news_add_custom_action, null)
                .create()

        dialogRef = dialog
        dialog.show()
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val rawUrl = urlInput.text.toString()
            val added = NewsProviderRegistry.addCustomProvider(context, nameInput.text.toString(), rawUrl)
            if (added == null) {
                urlInput.error = context.getString(R.string.zeno_news_provider_invalid_url)
            } else {
                NewsProviderRegistry.setActiveProviderId(context, added.id)
                dialog.dismiss()
                onUpdated()
            }
        }
    }

    private fun showEditInterestsDialog(
        context: Context,
        onUpdated: () -> Unit,
    ) {
        val currentIds = GoogleNewsRepository.getSelectedTopicIds(context).toMutableSet()
        val builtInItems = GoogleNewsTopic.entries.map { GoogleNewsInterest(it.id, it.emoji, it.label, it.feedUrl, false) }
        val customItems =
            currentIds
                .filter { GoogleNewsTopic.fromIdOrLabel(it) == null }
                .map { GoogleNewsInterest.fromToken(it) }
                .toMutableList()
        val allItems = (builtInItems + customItems).toMutableList()

        val density = context.resources.displayMetrics.density
        val pad = (20 * density).toInt()
        val container =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, pad / 2, pad, 0)
            }

        val addRow =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
        val input =
            EditText(context).apply {
                hint = context.getString(R.string.zeno_google_news_add_custom_hint)
                inputType = InputType.TYPE_CLASS_TEXT
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
        val addButton =
            Button(context).apply {
                text = context.getString(R.string.zeno_google_news_add_custom_action)
            }
        addRow.addView(input)
        addRow.addView(addButton)
        container.addView(addRow)

        val quickActionsRow =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
        val selectAllBtn =
            Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                text = context.getString(R.string.zeno_google_news_select_all)
            }
        val clearAllBtn =
            Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                text = context.getString(R.string.zeno_google_news_clear_all)
            }
        quickActionsRow.addView(selectAllBtn)
        quickActionsRow.addView(clearAllBtn)
        container.addView(quickActionsRow)

        val topicContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun rebuildCheckboxes() {
            topicContainer.removeAllViews()
            allItems.forEach { item ->
                val box =
                    CheckBox(context).apply {
                        text = "${item.emoji} ${item.label}"
                        isChecked = currentIds.any { it.equals(item.id, ignoreCase = true) }
                        setOnCheckedChangeListener { _, checked ->
                            if (checked) {
                                currentIds.add(item.id)
                            } else {
                                currentIds.removeAll { it.equals(item.id, ignoreCase = true) }
                            }
                        }
                    }
                topicContainer.addView(box)
            }
        }
        rebuildCheckboxes()

        selectAllBtn.setOnClickListener {
            currentIds.clear()
            allItems.forEach { currentIds.add(it.id) }
            rebuildCheckboxes()
        }
        clearAllBtn.setOnClickListener {
            currentIds.clear()
            rebuildCheckboxes()
        }
        addButton.setOnClickListener {
            val custom = input.text.toString().trim()
            if (custom.isNotEmpty()) {
                val item = GoogleNewsInterest.fromToken(custom)
                if (allItems.none { it.id.equals(item.id, ignoreCase = true) }) {
                    allItems.add(item)
                }
                currentIds.add(item.id)
                input.setText("")
                rebuildCheckboxes()
            }
        }

        val scroll = ScrollView(context).apply { addView(topicContainer) }
        container.addView(
            scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (280 * density).toInt()),
        )

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.zeno_google_news_pref_interests_title)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.zeno_space_save) { _, _ ->
                val pendingCustom = input.text.toString().trim()
                if (pendingCustom.isNotEmpty()) {
                    currentIds.add(GoogleNewsInterest.fromToken(pendingCustom).id)
                }
                GoogleNewsRepository.saveSelectedTopicIds(context, currentIds.toList())
                context.components.settings.zenoGoogleNewsSetupCompleted = true
                onUpdated()
            }
            .show()
    }
}
