/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleCoroutineScope
import app.zeno.browser.ZenoInterests
import app.zeno.browser.ZenoProfiles
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components

/**
 * Material dialogs for Zeno's Interests, Browser Profiles, and Firebase Google Sign-In in Settings.
 */
object ZenoSettingsDialogs {
    fun showInterestsDialog(
        context: Context,
        onRequestNotificationPermission: () -> Unit,
        onUpdated: () -> Unit,
    ) {
        val current = ZenoInterests.getTopics(context).toMutableSet()
        val allTopics = (ZenoInterests.suggestedTopics + current).distinct().toMutableList()
        var notifEnabled = context.components.settings.zenoInterestsNotifications

        val container =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                val pad = (20 * context.resources.displayMetrics.density).toInt()
                setPadding(pad, pad / 2, pad, 0)
            }

        val notifSwitch =
            CheckBox(context).apply {
                text = context.getString(R.string.zeno_interests_notifications_title)
                isChecked = notifEnabled
                setOnCheckedChangeListener { _, checked ->
                    notifEnabled = checked
                    if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        onRequestNotificationPermission()
                    }
                }
            }
        container.addView(notifSwitch)

        val addRow =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
        val input =
            EditText(context).apply {
                hint = context.getString(R.string.zeno_interests_add_hint)
                inputType = InputType.TYPE_CLASS_TEXT
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
        addRow.addView(input)
        container.addView(addRow)

        val topicContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun rebuildTopicBoxes() {
            topicContainer.removeAllViews()
            allTopics.forEach { topic ->
                val box =
                    CheckBox(context).apply {
                        text = topic
                        isChecked = current.any { it.equals(topic, ignoreCase = true) }
                        setOnCheckedChangeListener { _, checked ->
                            if (checked) {
                                current.add(topic)
                            } else {
                                current.removeAll { it.equals(topic, ignoreCase = true) }
                            }
                        }
                    }
                topicContainer.addView(box)
            }
        }
        rebuildTopicBoxes()

        val scroll = ScrollView(context).apply { addView(topicContainer) }
        container.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (260 * context.resources.displayMetrics.density).toInt()))

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.zeno_interests_title)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.zeno_space_save) { _, _ ->
                val custom = input.text.toString().trim()
                if (custom.isNotEmpty()) {
                    current.add(custom)
                }
                ZenoInterests.saveTopics(context, current.toList())
                ZenoInterests.setNotificationsEnabled(context, notifEnabled)
                onUpdated()
            }
            .show()
    }

    fun showProfilesDialog(
        context: Context,
        onUpdated: () -> Unit,
    ) {
        val profiles = ZenoProfiles.list(context)
        val active = ZenoProfiles.activeProfile(context)
        val labels =
            profiles.map { p ->
                val suffix = if (p.id == active.id) " ✓" else ""
                "${p.emoji} ${p.name}$suffix"
            }.toTypedArray()

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.zeno_profiles_title)
            .setItems(labels) { _, index ->
                val chosen = profiles[index]
                ZenoProfiles.switchTo(context, chosen.id)
                Toast.makeText(context, context.getString(R.string.zeno_profiles_switch, chosen.name), Toast.LENGTH_SHORT).show()
                onUpdated()
            }
            .setNeutralButton(R.string.zeno_profiles_new) { _, _ ->
                showCreateProfileDialog(context, onUpdated)
            }
            .setPositiveButton(R.string.zeno_profiles_manage) { _, _ ->
                showManageProfilesDialog(context, onUpdated)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showManageProfilesDialog(
        context: Context,
        onUpdated: () -> Unit,
    ) {
        val profiles = ZenoProfiles.list(context)
        val labels =
            profiles.map { p ->
                val badge =
                    if (p.id == app.zeno.browser.ZenoProfile.DEFAULT_ID) {
                        " (${context.getString(R.string.zeno_profiles_default_badge)})"
                    } else {
                        ""
                    }
                "${p.emoji} ${p.name}$badge"
            }.toTypedArray()

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.zeno_profiles_manage)
            .setItems(labels) { _, index ->
                showEditProfileDialog(context, profiles[index], onUpdated)
            }
            .setNeutralButton(R.string.zeno_profiles_new) { _, _ ->
                showCreateProfileDialog(context, onUpdated)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showEditProfileDialog(
        context: Context,
        profile: app.zeno.browser.ZenoProfile,
        onUpdated: () -> Unit,
    ) {
        val input =
            EditText(context).apply {
                setText(profile.name)
                hint = context.getString(R.string.zeno_space_name)
                inputType = InputType.TYPE_CLASS_TEXT
                setSelection(text.length)
            }
        val pad = (20 * context.resources.displayMetrics.density).toInt()
        val wrapper =
            LinearLayout(context).apply {
                setPadding(pad, pad / 2, pad, 0)
                addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        val builder =
            MaterialAlertDialogBuilder(context)
                .setTitle("${profile.emoji} ${profile.name}")
                .setView(wrapper)
                .setPositiveButton(R.string.zeno_space_save) { _, _ ->
                    val name = input.text.toString().trim()
                    if (name.isNotEmpty()) {
                        ZenoProfiles.rename(context, profile.id, name)
                        onUpdated()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
        if (profile.id != app.zeno.browser.ZenoProfile.DEFAULT_ID) {
            builder.setNeutralButton(R.string.zeno_profiles_delete) { _, _ ->
                ZenoProfiles.delete(context, profile.id)
                onUpdated()
            }
        }
        builder.show()
    }

    private fun showCreateProfileDialog(
        context: Context,
        onUpdated: () -> Unit,
    ) {
        val input =
            EditText(context).apply {
                hint = context.getString(R.string.zeno_space_name)
                inputType = InputType.TYPE_CLASS_TEXT
            }
        val pad = (20 * context.resources.displayMetrics.density).toInt()
        val wrapper =
            LinearLayout(context).apply {
                setPadding(pad, pad / 2, pad, 0)
                addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.zeno_profiles_new)
            .setView(wrapper)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.zeno_space_create) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val created = ZenoProfiles.create(context, name)
                    ZenoProfiles.switchTo(context, created.id)
                    onUpdated()
                }
            }
            .show()
    }
}
