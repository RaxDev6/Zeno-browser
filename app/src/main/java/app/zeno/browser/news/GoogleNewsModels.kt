/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.news

import java.net.URLEncoder

/**
 * Built-in Google News interest topics shown during first-time setup and in Settings.
 */
enum class GoogleNewsTopic(
    val id: String,
    val emoji: String,
    val label: String,
    val feedUrl: String,
) {
    SPORTS(
        id = "sports",
        emoji = "🏀",
        label = "Sports",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/SPORTS?hl=en&gl=US&ceid=US:en",
    ),
    EDUCATION(
        id = "education",
        emoji = "🎓",
        label = "Education",
        feedUrl = "https://news.google.com/rss/search?q=education&hl=en&gl=US&ceid=US:en",
    ),
    TECHNOLOGY(
        id = "technology",
        emoji = "💻",
        label = "Technology",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/TECHNOLOGY?hl=en&gl=US&ceid=US:en",
    ),
    SCIENCE(
        id = "science",
        emoji = "🔬",
        label = "Science",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/SCIENCE?hl=en&gl=US&ceid=US:en",
    ),
    WORLD_NEWS(
        id = "world_news",
        emoji = "🌍",
        label = "World",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/WORLD?hl=en&gl=US&ceid=US:en",
    ),
    INDIA_NEWS(
        id = "india_news",
        emoji = "🇮🇳",
        label = "India",
        feedUrl = "https://news.google.com/rss/headlines/section/GEO/India?hl=en-IN&gl=IN&ceid=IN:en",
    ),
    BUSINESS(
        id = "business",
        emoji = "💼",
        label = "Business",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/BUSINESS?hl=en&gl=US&ceid=US:en",
    ),
    GAMING(
        id = "gaming",
        emoji = "🎮",
        label = "Gaming",
        feedUrl = "https://news.google.com/rss/search?q=gaming+video+games&hl=en&gl=US&ceid=US:en",
    ),
    ENTERTAINMENT(
        id = "entertainment",
        emoji = "🎬",
        label = "Entertainment",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/ENTERTAINMENT?hl=en&gl=US&ceid=US:en",
    ),
    HEALTH(
        id = "health",
        emoji = "❤️",
        label = "Health",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/HEALTH?hl=en&gl=US&ceid=US:en",
    ),
    AUTOMOBILE(
        id = "automobile",
        emoji = "🚗",
        label = "Automobile",
        feedUrl = "https://news.google.com/rss/search?q=automobile+cars+EV&hl=en&gl=US&ceid=US:en",
    ),
    LIFESTYLE(
        id = "lifestyle",
        emoji = "🎨",
        label = "Lifestyle",
        feedUrl = "https://news.google.com/rss/search?q=lifestyle+wellness+culture&hl=en&gl=US&ceid=US:en",
    ),
    ;

    companion object {
        const val TOP_STORIES_URL = "https://news.google.com/rss?hl=en&gl=US&ceid=US:en"

        fun fromIdOrLabel(token: String): GoogleNewsTopic? {
            val trimmed = token.trim()
            return entries.firstOrNull {
                it.id.equals(trimmed, ignoreCase = true) ||
                    it.label.equals(trimmed, ignoreCase = true)
            }
        }
    }
}

/**
 * Unified representation of either a built-in [GoogleNewsTopic] or a user-added custom topic.
 */
data class GoogleNewsInterest(
    val id: String,
    val emoji: String,
    val label: String,
    val feedUrl: String,
    val isCustom: Boolean,
) {
    companion object {
        fun fromToken(token: String): GoogleNewsInterest {
            val builtIn = GoogleNewsTopic.fromIdOrLabel(token)
            if (builtIn != null) {
                return GoogleNewsInterest(
                    id = builtIn.id,
                    emoji = builtIn.emoji,
                    label = builtIn.label,
                    feedUrl = builtIn.feedUrl,
                    isCustom = false,
                )
            }
            val clean = token.trim()
            val encoded = URLEncoder.encode(clean, "UTF-8")
            return GoogleNewsInterest(
                id = clean,
                emoji = "📰",
                label = clean,
                feedUrl = "https://news.google.com/rss/search?q=$encoded&hl=en&gl=US&ceid=US:en",
                isCustom = true,
            )
        }
    }
}

/**
 * A single article parsed from Google News RSS.
 */
data class GoogleNewsArticle(
    val id: String,
    val title: String,
    val link: String,
    val source: String,
    val topicLabel: String,
    val publishedAtMillis: Long,
    val relativeTime: String,
    val imageUrl: String?,
)

/**
 * UI state for the homepage Google News feed.
 */
sealed interface GoogleNewsFeedState {
    data object Idle : GoogleNewsFeedState

    data object Loading : GoogleNewsFeedState

    data class Success(
        val articles: List<GoogleNewsArticle>,
        val isEmpty: Boolean = articles.isEmpty(),
    ) : GoogleNewsFeedState

    data class Error(
        val message: String? = null,
    ) : GoogleNewsFeedState
}
