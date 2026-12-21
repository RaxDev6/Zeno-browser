/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.news

import java.net.URLEncoder

/**
 * Supported news languages for Zeno's dedicated News section.
 */
enum class NewsLanguage(
    val code: String,
    val nativeName: String,
    val displayName: String,
    val hl: String,
    val gl: String,
    val ceid: String,
) {
    ENGLISH("en", "English", "English", "en-IN", "IN", "IN:en"),
    HINDI("hi", "हिन्दी", "Hindi", "hi", "IN", "IN:hi"),
    MARATHI("mr", "मराठी", "Marathi", "mr", "IN", "IN:mr"),
    BENGALI("bn", "বাংলা", "Bengali", "bn", "IN", "IN:bn"),
    TAMIL("ta", "தமிழ்", "Tamil", "ta", "IN", "IN:ta"),
    TELUGU("te", "తెలుగు", "Telugu", "te", "IN", "IN:te"),
    KANNADA("kn", "ಕನ್ನಡ", "Kannada", "kn", "IN", "IN:kn"),
    MALAYALAM("ml", "മലയാളം", "Malayalam", "ml", "IN", "IN:ml"),
    GUJARATI("gu", "ગુજરાતી", "Gujarati", "gu", "IN", "IN:gu"),
    PUNJABI("pa", "ਪੰਜਾਬੀ", "Punjabi", "pa", "IN", "IN:pa"),
    ODIA("or", "ଓଡ଼ିଆ", "Odia", "or", "IN", "IN:or"),
    ASSAMESE("as", "অসমীয়া", "Assamese", "as", "IN", "IN:as"),
    URDU("ur", "اردو", "Urdu", "ur", "IN", "IN:ur"),
    ;

    val topStoriesUrl: String
        get() = "https://news.google.com/rss?hl=$hl&gl=$gl&ceid=$ceid"

    companion object {
        fun fromCode(code: String?): NewsLanguage =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: ENGLISH
    }
}

/**
 * Regional newspaper / publisher source backed by live RSS search feeds.
 */
data class RegionalNewsSource(
    val id: String,
    val name: String,
    val nativeName: String,
    val languageCode: String,
    val siteDomain: String,
    val isDefault: Boolean = false,
    val isCustom: Boolean = false,
) {
    fun feedUrlFor(language: NewsLanguage, query: String? = null): String {
        val baseQuery =
            if (query.isNullOrBlank()) {
                "site:$siteDomain"
            } else {
                "site:$siteDomain $query"
            }
        val encoded = URLEncoder.encode(baseQuery, "UTF-8")
        return "https://news.google.com/rss/search?q=$encoded&hl=${language.hl}&gl=${language.gl}&ceid=${language.ceid}"
    }

    companion object {
        val MARATHI_SOURCES: List<RegionalNewsSource> =
            listOf(
                RegionalNewsSource(
                    id = "sakal",
                    name = "Sakal",
                    nativeName = "सकाळ",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "esakal.com",
                    isDefault = true,
                ),
                RegionalNewsSource(
                    id = "lokmat",
                    name = "Lokmat",
                    nativeName = "लोकमत",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "lokmat.com",
                    isDefault = true,
                ),
                RegionalNewsSource(
                    id = "pudhari",
                    name = "Pudhari",
                    nativeName = "पुढारी",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "pudhari.news",
                    isDefault = true,
                ),
                RegionalNewsSource(
                    id = "punyanagari",
                    name = "Punyanagari",
                    nativeName = "पुण्यनगरी",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "punyanagari.in",
                    isDefault = true,
                ),
                RegionalNewsSource(
                    id = "maharashtratimes",
                    name = "Maharashtra Times",
                    nativeName = "महाराष्ट्र टाइम्स",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "maharashtratimes.com",
                    isDefault = true,
                ),
                RegionalNewsSource(
                    id = "loksatta",
                    name = "Loksatta",
                    nativeName = "लोकसत्ता",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "loksatta.com",
                    isDefault = true,
                ),
                RegionalNewsSource(
                    id = "divyamarathi",
                    name = "Divya Marathi",
                    nativeName = "दिव्य मराठी",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "divyamarathi.bhaskar.com",
                    isDefault = true,
                ),
                RegionalNewsSource(
                    id = "tv9marathi",
                    name = "TV9 Marathi",
                    nativeName = "टीव्ही९ मराठी",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "tv9marathi.com",
                ),
                RegionalNewsSource(
                    id = "abpmajha",
                    name = "ABP Majha",
                    nativeName = "एबीपी माझा",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "marathi.abplive.com",
                ),
            )

        fun normalizeDomain(rawDomain: String): String? {
            val cleaned =
                rawDomain
                    .trim()
                    .removePrefix("https://")
                    .removePrefix("http://")
                    .removePrefix("www.")
                    .substringBefore("/")
                    .substringBefore("?")
                    .trim()
                    .lowercase()
            return cleaned.takeIf { it.isNotEmpty() && it.contains('.') && !it.contains(' ') }
        }

        fun sourcesFor(language: NewsLanguage): List<RegionalNewsSource> =
            when (language) {
                NewsLanguage.MARATHI -> MARATHI_SOURCES
                else -> emptyList()
            }

        fun defaultSourceIdsFor(language: NewsLanguage): List<String> =
            sourcesFor(language).filter { it.isDefault }.map { it.id }
    }
}

/**
 * Built-in news interest topics shown in News categories, first-time setup, and Settings.
 */
enum class GoogleNewsTopic(
    val id: String,
    val emoji: String,
    val label: String,
    val marathiLabel: String,
    val hindiLabel: String,
    val feedUrl: String,
    private val topicKey: String?,
    private val searchQuery: String,
) {
    TOP_STORIES(
        id = "top_stories",
        emoji = "🔥",
        label = "Top Stories",
        marathiLabel = "ताज्या बातम्या",
        hindiLabel = "प्रमुख समाचार",
        feedUrl = "https://news.google.com/rss?hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = null,
        searchQuery = "",
    ),
    INDIA_NEWS(
        id = "india_news",
        emoji = "🇮🇳",
        label = "India & Politics",
        marathiLabel = "भारत व राजकारण",
        hindiLabel = "भारत और राजनीति",
        feedUrl = "https://news.google.com/rss/headlines/section/GEO/India?hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = "NATION",
        searchQuery = "India politics",
    ),
    MAHARASHTRA_NEWS(
        id = "maharashtra_news",
        emoji = "🗞️",
        label = "Maharashtra News",
        marathiLabel = "महाराष्ट्र बातम्या",
        hindiLabel = "महाराष्ट्र समाचार",
        feedUrl = "https://news.google.com/rss/search?q=Maharashtra+news&hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = null,
        searchQuery = "Maharashtra news",
    ),
    WORLD_NEWS(
        id = "world_news",
        emoji = "🌍",
        label = "World",
        marathiLabel = "जग",
        hindiLabel = "दुनिया",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/WORLD?hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = "WORLD",
        searchQuery = "world news",
    ),
    SPORTS(
        id = "sports",
        emoji = "🏀",
        label = "Sports",
        marathiLabel = "क्रीडा",
        hindiLabel = "खेल",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/SPORTS?hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = "SPORTS",
        searchQuery = "sports cricket",
    ),
    TECHNOLOGY(
        id = "technology",
        emoji = "💻",
        label = "Technology",
        marathiLabel = "तंत्रज्ञान",
        hindiLabel = "तकनीक",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/TECHNOLOGY?hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = "TECHNOLOGY",
        searchQuery = "technology",
    ),
    BUSINESS(
        id = "business",
        emoji = "💼",
        label = "Business",
        marathiLabel = "व्यापार",
        hindiLabel = "व्यापार",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/BUSINESS?hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = "BUSINESS",
        searchQuery = "business",
    ),
    ENTERTAINMENT(
        id = "entertainment",
        emoji = "🎬",
        label = "Entertainment",
        marathiLabel = "मनोरंजन",
        hindiLabel = "मनोरंजन",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/ENTERTAINMENT?hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = "ENTERTAINMENT",
        searchQuery = "entertainment",
    ),
    EDUCATION(
        id = "education",
        emoji = "🎓",
        label = "Education",
        marathiLabel = "शिक्षण",
        hindiLabel = "शिक्षा",
        feedUrl = "https://news.google.com/rss/search?q=education&hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = null,
        searchQuery = "education",
    ),
    SCIENCE(
        id = "science",
        emoji = "🔬",
        label = "Science",
        marathiLabel = "विज्ञान",
        hindiLabel = "विज्ञान",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/SCIENCE?hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = "SCIENCE",
        searchQuery = "science",
    ),
    HEALTH(
        id = "health",
        emoji = "❤️",
        label = "Health",
        marathiLabel = "आरोग्य",
        hindiLabel = "स्वास्थ्य",
        feedUrl = "https://news.google.com/rss/headlines/section/TOPIC/HEALTH?hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = "HEALTH",
        searchQuery = "health",
    ),
    AUTOMOBILE(
        id = "automobile",
        emoji = "🚗",
        label = "Auto",
        marathiLabel = "ऑटोमोबाईल",
        hindiLabel = "ऑटोमोबाइल",
        feedUrl = "https://news.google.com/rss/search?q=automobile+cars+EV&hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = null,
        searchQuery = "automobile",
    ),
    GAMING(
        id = "gaming",
        emoji = "🎮",
        label = "Gaming",
        marathiLabel = "गेमिंग",
        hindiLabel = "गेमिंग",
        feedUrl = "https://news.google.com/rss/search?q=gaming+video+games&hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = null,
        searchQuery = "gaming",
    ),
    LIFESTYLE(
        id = "lifestyle",
        emoji = "🎨",
        label = "Lifestyle",
        marathiLabel = "जीवनशैली",
        hindiLabel = "लाइफस्टाइल",
        feedUrl = "https://news.google.com/rss/search?q=lifestyle+wellness+culture&hl=en-IN&gl=IN&ceid=IN:en",
        topicKey = null,
        searchQuery = "lifestyle",
    ),
    ;

    fun labelFor(language: NewsLanguage): String =
        when (language) {
            NewsLanguage.MARATHI -> marathiLabel
            NewsLanguage.HINDI -> hindiLabel
            else -> label
        }

    fun feedUrlFor(language: NewsLanguage): String {
        if (this == TOP_STORIES) return language.topStoriesUrl
        val localizedQuery =
            when (language) {
                NewsLanguage.MARATHI -> marathiLabel
                NewsLanguage.HINDI -> hindiLabel
                else -> searchQuery
            }
        return if (topicKey != null) {
            "https://news.google.com/rss/headlines/section/TOPIC/$topicKey?hl=${language.hl}&gl=${language.gl}&ceid=${language.ceid}"
        } else {
            val encoded = URLEncoder.encode(localizedQuery, "UTF-8")
            "https://news.google.com/rss/search?q=$encoded&hl=${language.hl}&gl=${language.gl}&ceid=${language.ceid}"
        }
    }

    fun queryFor(language: NewsLanguage): String =
        when (language) {
            NewsLanguage.MARATHI -> marathiLabel
            NewsLanguage.HINDI -> hindiLabel
            else -> searchQuery
        }

    companion object {
        const val TOP_STORIES_URL = "https://news.google.com/rss?hl=en-IN&gl=IN&ceid=IN:en"

        fun fromIdOrLabel(token: String): GoogleNewsTopic? {
            val trimmed = token.trim()
            return entries.firstOrNull {
                it.id.equals(trimmed, ignoreCase = true) ||
                    it.label.equals(trimmed, ignoreCase = true) ||
                    (it == INDIA_NEWS && trimmed.equals("India", ignoreCase = true)) ||
                    (it == AUTOMOBILE && trimmed.equals("Automobile", ignoreCase = true)) ||
                    (it == MAHARASHTRA_NEWS && trimmed.equals("Maharashtra", ignoreCase = true))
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
    fun feedUrlFor(language: NewsLanguage): String {
        val builtIn = GoogleNewsTopic.fromIdOrLabel(id)
        if (builtIn != null) return builtIn.feedUrlFor(language)
        val encoded = URLEncoder.encode(label.trim(), "UTF-8")
        return "https://news.google.com/rss/search?q=$encoded&hl=${language.hl}&gl=${language.gl}&ceid=${language.ceid}"
    }

    companion object {
        fun fromToken(token: String, language: NewsLanguage = NewsLanguage.ENGLISH): GoogleNewsInterest {
            val builtIn = GoogleNewsTopic.fromIdOrLabel(token)
            if (builtIn != null) {
                return GoogleNewsInterest(
                    id = builtIn.id,
                    emoji = builtIn.emoji,
                    label = builtIn.labelFor(language),
                    feedUrl = builtIn.feedUrlFor(language),
                    isCustom = false,
                )
            }
            val clean = token.trim()
            val encoded = URLEncoder.encode(clean, "UTF-8")
            return GoogleNewsInterest(
                id = clean,
                emoji = "📰",
                label = clean,
                feedUrl = "https://news.google.com/rss/search?q=$encoded&hl=${language.hl}&gl=${language.gl}&ceid=${language.ceid}",
                isCustom = true,
            )
        }
    }
}

/**
 * A single article parsed from Google News / RSS.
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
 * UI state for the dedicated News feed.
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
