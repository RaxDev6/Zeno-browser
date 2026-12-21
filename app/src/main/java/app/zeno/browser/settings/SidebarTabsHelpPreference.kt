/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.settings

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import org.mozilla.fenix.R
import org.mozilla.fenix.theme.FirefoxTheme

/**
 * Permanent, compact help card inside Settings → Tabs showing the left-edge sidebar pull-handle
 * position (~60% height), animated swipe-right indicator, and a "Try it now" button.
 */
class SidebarTabsHelpPreference @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : Preference(context, attrs, defStyleAttr) {
    var onTryItNow: (() -> Unit)? = null

    init {
        isSelectable = false
        isPersistent = false
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val container = holder.itemView as? ViewGroup ?: return
        val existing = container.findViewWithTag<ComposeView>("zeno_sidebar_help_compose")
        val composeView =
            existing ?: ComposeView(context).apply {
                tag = "zeno_sidebar_help_compose"
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                container.removeAllViews()
                container.setPadding(0, 0, 0, 0)
                container.addView(
                    this,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }
        composeView.setContent {
            FirefoxTheme {
                SidebarTabsHelpCard(onTryItNow = { onTryItNow?.invoke() })
            }
        }
    }
}

@Composable
private fun SidebarTabsHelpCard(onTryItNow: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .border(1.dp, colors.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            MiniSidebarDiagram()
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.zeno_tabs_sidebar_help_title),
                    style =
                        MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                        ),
                    color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.zeno_tabs_sidebar_help_body),
                    style =
                        MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        ),
                    color = colors.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = onTryItNow,
                    modifier = Modifier.align(Alignment.Start),
                ) {
                    Text(
                        text = stringResource(R.string.zeno_tabs_sidebar_help_try),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniSidebarDiagram() {
    val colors = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "mini_sidebar_swipe")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
        label = "swipe_progress",
    )

    Box(
        modifier =
            Modifier
                .size(width = 56.dp, height = 88.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceContainerLowest)
                .border(1.5.dp, colors.outlineVariant, RoundedCornerShape(10.dp)),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val handleY = h * 0.60f
            val handleH = h * 0.22f
            val handleW = 5.dp.toPx()

            // Mini bottom toolbar hint
            drawRoundRect(
                color = colors.surfaceContainerHigh,
                topLeft = Offset(4.dp.toPx(), h - 11.dp.toPx()),
                size = Size(w - 8.dp.toPx(), 7.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )

            // Handle at left edge (~60% vertical height)
            drawRoundRect(
                color = colors.primary,
                topLeft = Offset(0f, handleY - handleH / 2f),
                size = Size(handleW, handleH),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )

            // Animated left-to-right swipe arrow
            val startX = handleW + 4.dp.toPx()
            val endX = startX + (w * 0.50f) * progress
            val arrowColor = colors.primary.copy(alpha = (1f - progress * 0.35f).coerceIn(0.25f, 1f))
            drawLine(
                color = arrowColor,
                start = Offset(startX, handleY),
                end = Offset(endX, handleY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            if (endX - startX > 6.dp.toPx()) {
                val head = 4.dp.toPx()
                drawLine(
                    color = arrowColor,
                    start = Offset(endX, handleY),
                    end = Offset(endX - head, handleY - head),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = arrowColor,
                    start = Offset(endX, handleY),
                    end = Offset(endX - head, handleY + head),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
