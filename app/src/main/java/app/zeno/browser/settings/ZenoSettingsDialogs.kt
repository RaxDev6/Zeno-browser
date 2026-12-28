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
        val colors = profileModalColors(context)
        val dp = context.resources.displayMetrics.density
        fun Int.dpPx(): Int = (this * dp).toInt()

        lateinit var dialog: android.app.Dialog
        val card = buildProfileModalCard(context, colors, dp)

        // Header: title on left, subtle Manage action on right.
        val header =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, 10.dpPx())
            }
        val title =
            android.widget.TextView(context).apply {
                text = context.getString(R.string.zeno_profiles_title)
                setTextColor(colors.onSurface)
                textSize = 15f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            }
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val manageBtn =
            android.widget.TextView(context).apply {
                text = context.getString(R.string.zeno_profiles_manage)
                setTextColor(colors.muted)
                textSize = 12.5f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                setPadding(8.dpPx(), 4.dpPx(), 4.dpPx(), 4.dpPx())
                background = roundedRipple(context, colors.hoverBg, 8f * dp)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialog.dismiss()
                    showManageProfilesDialog(context, onUpdated)
                }
            }
        header.addView(manageBtn)
        card.addView(header)

        // Compact selectable workspace rows with tab counts and accent indicators.
        val storeTabs = context.components.core.store.state.tabs
        val assignments = ZenoProfiles.assignments(context)
        profiles.forEach { profile ->
            val isActive = profile.id == active.id
            val tabCount = ZenoProfiles.tabCountFor(profile.id, storeTabs, profiles, assignments)
            val row =
                buildProfileRow(
                    context = context,
                    iconRes = ZenoProfiles.iconResFor(profile),
                    label = profile.name,
                    isActive = isActive,
                    colors = colors,
                    dp = dp,
                    trailingText = if (isActive) null else tabCount.toString(),
                    iconAccent = ZenoProfiles.accentColorOf(profile.effectiveAccentKey).let {
                        android.graphics.Color.argb(
                            (it.alpha * 255).toInt(),
                            (it.red * 255).toInt(),
                            (it.green * 255).toInt(),
                            (it.blue * 255).toInt(),
                        )
                    },
                ) {
                    dialog.dismiss()
                    ZenoProfiles.switchTo(context, profile.id)
                    Toast.makeText(context, context.getString(R.string.zeno_profiles_switch, profile.name), Toast.LENGTH_SHORT).show()
                    onUpdated()
                }
            card.addView(
                row,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 4.dpPx()
                },
            )
        }

        // Hairline divider.
        card.addView(
            android.view.View(context).apply {
                setBackgroundColor(colors.border)
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
                topMargin = 6.dpPx()
                bottomMargin = 6.dpPx()
            },
        )

        // Footer: compact Create Profile action + Close.
        val footer =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
        val createRow =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(8.dpPx(), 8.dpPx(), 10.dpPx(), 8.dpPx())
                background = roundedRipple(context, colors.hoverBg, 10f * dp)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialog.dismiss()
                    showCreateProfileDialog(context, onUpdated)
                }
            }
        val plusIcon =
            android.widget.ImageView(context).apply {
                setImageResource(R.drawable.zeno_ic_profile_plus_24)
                setColorFilter(colors.accent)
            }
        createRow.addView(plusIcon, LinearLayout.LayoutParams(16.dpPx(), 16.dpPx()).apply { marginEnd = 8.dpPx() })
        createRow.addView(
            android.widget.TextView(context).apply {
                text = context.getString(R.string.zeno_profiles_new)
                setTextColor(colors.onSurface)
                textSize = 13.5f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            },
        )
        footer.addView(createRow, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val closeBtn =
            android.widget.TextView(context).apply {
                text = context.getString(android.R.string.cancel)
                setTextColor(colors.muted)
                textSize = 12.5f
                setPadding(10.dpPx(), 8.dpPx(), 6.dpPx(), 8.dpPx())
                background = roundedRipple(context, colors.hoverBg, 8f * dp)
                isClickable = true
                isFocusable = true
                setOnClickListener { dialog.dismiss() }
            }
        footer.addView(closeBtn)
        card.addView(footer)

        dialog = showCompactProfileModal(context, card, dp)
    }

    private fun showManageProfilesDialog(
        context: Context,
        onUpdated: () -> Unit,
    ) {
        val profiles = ZenoProfiles.list(context)
        val colors = profileModalColors(context)
        val dp = context.resources.displayMetrics.density
        fun Int.dpPx(): Int = (this * dp).toInt()

        lateinit var dialog: android.app.Dialog
        val card = buildProfileModalCard(context, colors, dp)

        val header =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, 10.dpPx())
            }
        header.addView(
            android.widget.TextView(context).apply {
                text = context.getString(R.string.zeno_profiles_manage)
                setTextColor(colors.onSurface)
                textSize = 15f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        card.addView(header)

        profiles.forEach { profile ->
            val badge =
                if (profile.id == app.zeno.browser.ZenoProfile.DEFAULT_ID) {
                    context.getString(R.string.zeno_profiles_default_badge)
                } else {
                    null
                }
            val row =
                buildProfileRow(
                    context = context,
                    iconRes = ZenoProfiles.iconResFor(profile),
                    label = profile.name,
                    isActive = false,
                    colors = colors,
                    dp = dp,
                    trailingText = badge,
                    iconAccent = ZenoProfiles.accentColorOf(profile.effectiveAccentKey).let {
                        android.graphics.Color.argb(
                            (it.alpha * 255).toInt(),
                            (it.red * 255).toInt(),
                            (it.green * 255).toInt(),
                            (it.blue * 255).toInt(),
                        )
                    },
                ) {
                    dialog.dismiss()
                    showEditProfileDialog(context, profile, onUpdated)
                }
            card.addView(
                row,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 4.dpPx()
                },
            )
        }

        card.addView(
            android.view.View(context).apply { setBackgroundColor(colors.border) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
                topMargin = 6.dpPx()
                bottomMargin = 6.dpPx()
            },
        )

        val footer =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
        val createRow =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(8.dpPx(), 8.dpPx(), 10.dpPx(), 8.dpPx())
                background = roundedRipple(context, colors.hoverBg, 10f * dp)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialog.dismiss()
                    showCreateProfileDialog(context, onUpdated)
                }
            }
        createRow.addView(
            android.widget.ImageView(context).apply {
                setImageResource(R.drawable.zeno_ic_profile_plus_24)
                setColorFilter(colors.accent)
            },
            LinearLayout.LayoutParams(16.dpPx(), 16.dpPx()).apply { marginEnd = 8.dpPx() },
        )
        createRow.addView(
            android.widget.TextView(context).apply {
                text = context.getString(R.string.zeno_profiles_new)
                setTextColor(colors.onSurface)
                textSize = 13.5f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            },
        )
        footer.addView(createRow, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        footer.addView(
            android.widget.TextView(context).apply {
                text = context.getString(android.R.string.cancel)
                setTextColor(colors.muted)
                textSize = 12.5f
                setPadding(10.dpPx(), 8.dpPx(), 6.dpPx(), 8.dpPx())
                background = roundedRipple(context, colors.hoverBg, 8f * dp)
                isClickable = true
                isFocusable = true
                setOnClickListener { dialog.dismiss() }
            },
        )
        card.addView(footer)

        dialog = showCompactProfileModal(context, card, dp)
    }

    private fun showEditProfileDialog(
        context: Context,
        profile: app.zeno.browser.ZenoProfile,
        onUpdated: () -> Unit,
    ) {
        val colors = profileModalColors(context)
        val dp = context.resources.displayMetrics.density
        fun Int.dpPx(): Int = (this * dp).toInt()

        lateinit var dialog: android.app.Dialog
        val card = buildProfileModalCard(context, colors, dp)

        val header =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, 12.dpPx())
            }
        header.addView(
            android.widget.ImageView(context).apply {
                setImageResource(ZenoProfiles.iconResFor(profile))
                setColorFilter(colors.accent)
            },
            LinearLayout.LayoutParams(18.dpPx(), 18.dpPx()).apply { marginEnd = 8.dpPx() },
        )
        header.addView(
            android.widget.TextView(context).apply {
                text = profile.name
                setTextColor(colors.onSurface)
                textSize = 15f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        if (profile.id != app.zeno.browser.ZenoProfile.DEFAULT_ID) {
            val deleteBtn =
                android.widget.ImageView(context).apply {
                    setImageResource(R.drawable.zeno_ic_profile_trash_24)
                    setColorFilter(colors.muted)
                    setPadding(6.dpPx(), 6.dpPx(), 6.dpPx(), 6.dpPx())
                    background = roundedRipple(context, colors.hoverBg, 8f * dp)
                    contentDescription = context.getString(R.string.zeno_profiles_delete)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        dialog.dismiss()
                        ZenoProfiles.delete(context, profile.id)
                        onUpdated()
                    }
                }
            header.addView(deleteBtn, LinearLayout.LayoutParams(30.dpPx(), 30.dpPx()))
        }
        card.addView(header)

        val input = buildProfileInput(context, profile.name, colors, dp)
        card.addView(
            input,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 14.dpPx()
            },
        )

        val actions =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
            }
        actions.addView(
            android.widget.TextView(context).apply {
                text = context.getString(android.R.string.cancel)
                setTextColor(colors.muted)
                textSize = 13f
                setPadding(12.dpPx(), 7.dpPx(), 12.dpPx(), 7.dpPx())
                background = roundedRipple(context, colors.hoverBg, 8f * dp)
                isClickable = true
                isFocusable = true
                setOnClickListener { dialog.dismiss() }
            },
        )
        actions.addView(
            android.widget.TextView(context).apply {
                text = context.getString(R.string.zeno_space_save)
                setTextColor(colors.onAccent)
                textSize = 13f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                setPadding(14.dpPx(), 7.dpPx(), 14.dpPx(), 7.dpPx())
                background =
                    android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = 8f * dp
                        setColor(colors.accent)
                    }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val name = input.text.toString().trim()
                    if (name.isNotEmpty()) {
                        ZenoProfiles.rename(context, profile.id, name)
                        onUpdated()
                    }
                    dialog.dismiss()
                }
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = 6.dpPx()
            },
        )
        card.addView(actions)

        dialog = showCompactProfileModal(context, card, dp)
    }

    private fun showCreateProfileDialog(
        context: Context,
        onUpdated: () -> Unit,
    ) {
        val colors = profileModalColors(context)
        val dp = context.resources.displayMetrics.density
        fun Int.dpPx(): Int = (this * dp).toInt()

        lateinit var dialog: android.app.Dialog
        val card = buildProfileModalCard(context, colors, dp)

        val header =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, 12.dpPx())
            }
        header.addView(
            android.widget.ImageView(context).apply {
                setImageResource(R.drawable.zeno_ic_profile_plus_24)
                setColorFilter(colors.accent)
            },
            LinearLayout.LayoutParams(18.dpPx(), 18.dpPx()).apply { marginEnd = 8.dpPx() },
        )
        header.addView(
            android.widget.TextView(context).apply {
                text = context.getString(R.string.zeno_profiles_new)
                setTextColor(colors.onSurface)
                textSize = 15f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            },
        )
        card.addView(header)

        val input = buildProfileInput(context, "", colors, dp)
        card.addView(
            input,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 14.dpPx()
            },
        )

        val actions =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
            }
        actions.addView(
            android.widget.TextView(context).apply {
                text = context.getString(android.R.string.cancel)
                setTextColor(colors.muted)
                textSize = 13f
                setPadding(12.dpPx(), 7.dpPx(), 12.dpPx(), 7.dpPx())
                background = roundedRipple(context, colors.hoverBg, 8f * dp)
                isClickable = true
                isFocusable = true
                setOnClickListener { dialog.dismiss() }
            },
        )
        actions.addView(
            android.widget.TextView(context).apply {
                text = context.getString(R.string.zeno_space_create)
                setTextColor(colors.onAccent)
                textSize = 13f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                setPadding(14.dpPx(), 7.dpPx(), 14.dpPx(), 7.dpPx())
                background =
                    android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = 8f * dp
                        setColor(colors.accent)
                    }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val name = input.text.toString().trim()
                    if (name.isNotEmpty()) {
                        val created = ZenoProfiles.create(context, name)
                        ZenoProfiles.switchTo(context, created.id)
                        onUpdated()
                    }
                    dialog.dismiss()
                }
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = 6.dpPx()
            },
        )
        card.addView(actions)

        dialog = showCompactProfileModal(context, card, dp)
    }

    private data class ProfileModalColors(
        val surface: Int,
        val border: Int,
        val onSurface: Int,
        val muted: Int,
        val accent: Int,
        val onAccent: Int,
        val activeRowBg: Int,
        val activeRowBorder: Int,
        val iconBg: Int,
        val hoverBg: Int,
        val inputBg: Int,
    )

    private fun profileModalColors(context: Context): ProfileModalColors {
        val isDark =
            (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        return if (isDark) {
            ProfileModalColors(
                surface = android.graphics.Color.parseColor("#0A0A0A"),
                border = android.graphics.Color.parseColor("#262628"),
                onSurface = android.graphics.Color.parseColor("#F2F2F2"),
                muted = android.graphics.Color.parseColor("#8E8E93"),
                accent = android.graphics.Color.parseColor("#D97757"),
                onAccent = android.graphics.Color.WHITE,
                activeRowBg = android.graphics.Color.parseColor("#181513"),
                activeRowBorder = android.graphics.Color.parseColor("#4D352B"),
                iconBg = android.graphics.Color.parseColor("#161618"),
                hoverBg = android.graphics.Color.parseColor("#22FFFFFF"),
                inputBg = android.graphics.Color.parseColor("#141416"),
            )
        } else {
            ProfileModalColors(
                surface = android.graphics.Color.parseColor("#F8F6F2"),
                border = android.graphics.Color.parseColor("#DDD8D0"),
                onSurface = android.graphics.Color.parseColor("#1D1C21"),
                muted = android.graphics.Color.parseColor("#6E6A63"),
                accent = android.graphics.Color.parseColor("#D97757"),
                onAccent = android.graphics.Color.WHITE,
                activeRowBg = android.graphics.Color.parseColor("#F1E8E2"),
                activeRowBorder = android.graphics.Color.parseColor("#DFC1B4"),
                iconBg = android.graphics.Color.parseColor("#EEEAE3"),
                hoverBg = android.graphics.Color.parseColor("#14000000"),
                inputBg = android.graphics.Color.parseColor("#FFFFFF"),
            )
        }
    }

    private fun buildProfileModalCard(
        context: Context,
        colors: ProfileModalColors,
        dp: Float,
    ): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (12 * dp).toInt())
            background =
                android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 18f * dp
                    setColor(colors.surface)
                    setStroke((1 * dp).toInt().coerceAtLeast(1), colors.border)
                }
        }

    private fun buildProfileRow(
        context: Context,
        iconRes: Int,
        label: String,
        isActive: Boolean,
        colors: ProfileModalColors,
        dp: Float,
        trailingText: String?,
        iconAccent: Int? = null,
        onClick: () -> Unit,
    ): LinearLayout {
        fun Int.dpPx(): Int = (this * dp).toInt()
        val effectiveAccent = iconAccent ?: colors.accent
        val rowBg =
            android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 11f * dp
                if (isActive) {
                    setColor(colors.activeRowBg)
                    setStroke((1 * dp).toInt().coerceAtLeast(1), effectiveAccent)
                } else {
                    setColor(android.graphics.Color.TRANSPARENT)
                }
            }
        val row =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(8.dpPx(), 7.dpPx(), 10.dpPx(), 7.dpPx())
                background =
                    android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf(colors.hoverBg),
                        rowBg,
                        android.graphics.drawable.GradientDrawable().apply {
                            cornerRadius = 11f * dp
                            setColor(android.graphics.Color.WHITE)
                        },
                    )
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }

        val iconBox =
            android.widget.FrameLayout(context).apply {
                background =
                    android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = 8f * dp
                        setColor(if (isActive) effectiveAccent else colors.iconBg)
                    }
            }
        iconBox.addView(
            android.widget.ImageView(context).apply {
                setImageResource(iconRes)
                setColorFilter(if (isActive) colors.onAccent else effectiveAccent)
            },
            android.widget.FrameLayout.LayoutParams(16.dpPx(), 16.dpPx(), android.view.Gravity.CENTER),
        )
        row.addView(iconBox, LinearLayout.LayoutParams(28.dpPx(), 28.dpPx()).apply { marginEnd = 10.dpPx() })

        row.addView(
            android.widget.TextView(context).apply {
                text = label
                setTextColor(colors.onSurface)
                textSize = 14f
                typeface =
                    android.graphics.Typeface.create(
                        "sans-serif-medium",
                        android.graphics.Typeface.NORMAL,
                    )
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )

        if (isActive) {
            row.addView(
                android.widget.ImageView(context).apply {
                    setImageResource(R.drawable.zeno_ic_profile_check_24)
                    setColorFilter(effectiveAccent)
                },
                LinearLayout.LayoutParams(16.dpPx(), 16.dpPx()),
            )
        } else if (!trailingText.isNullOrBlank()) {
            row.addView(
                android.widget.TextView(context).apply {
                    text = trailingText
                    setTextColor(colors.muted)
                    textSize = 11.5f
                },
            )
        }

        return row
    }

    private fun buildProfileInput(
        context: Context,
        initialText: String,
        colors: ProfileModalColors,
        dp: Float,
    ): EditText =
        EditText(context).apply {
            setText(initialText)
            hint = context.getString(R.string.zeno_space_name)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setTextColor(colors.onSurface)
            setHintTextColor(colors.muted)
            textSize = 14f
            setPadding((12 * dp).toInt(), (9 * dp).toInt(), (12 * dp).toInt(), (9 * dp).toInt())
            background =
                android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 10f * dp
                    setColor(colors.inputBg)
                    setStroke((1 * dp).toInt().coerceAtLeast(1), colors.border)
                }
            setSelection(text.length)
        }

    private fun roundedRipple(
        context: Context,
        color: Int,
        radiusPx: Float,
    ): android.graphics.drawable.Drawable =
        android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(color),
            null,
            android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = radiusPx
                setColor(android.graphics.Color.WHITE)
            },
        )

    private fun showCompactProfileModal(
        context: Context,
        card: android.view.View,
        dp: Float,
    ): android.app.Dialog {
        val dialog = android.app.Dialog(context)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setContentView(card)
        dialog.window?.let { window ->
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            val widthPx = (312 * dp).toInt().coerceAtMost((context.resources.displayMetrics.widthPixels - (32 * dp).toInt()))
            window.setLayout(widthPx, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            window.setDimAmount(0.42f)
        }
        card.alpha = 0f
        card.scaleX = 0.95f
        card.scaleY = 0.95f
        dialog.setOnShowListener {
            card.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(app.zeno.browser.theme.ZenoMotion.DIALOG_ENTER_MS.toLong())
                .setInterpolator(app.zeno.browser.ui.ZenoAnimations.SettleInterpolator)
                .start()
        }
        dialog.show()
        return dialog
    }
}
