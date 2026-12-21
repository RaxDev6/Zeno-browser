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
 * Regional or national news publisher / aggregator source backed by direct RSS feeds
 * (when available, providing reliable thumbnails and descriptions) and live RSS search feeds.
 */
data class RegionalNewsSource(
    val id: String,
    val name: String,
    val nativeName: String,
    val languageCode: String,
    val siteDomain: String,
    val isDefault: Boolean = false,
    val isCustom: Boolean = false,
    val directRssUrl: String? = null,
    val topicRssUrls: Map<String, String> = emptyMap(),
    val isGoogleNewsAggregator: Boolean = false,
) {
    fun feedUrlFor(
        language: NewsLanguage,
        query: String? = null,
        topic: GoogleNewsTopic? = null,
    ): String {
        if (isGoogleNewsAggregator) {
            return when {
                topic != null -> topic.feedUrlFor(language)
                !query.isNullOrBlank() -> {
                    val encoded = URLEncoder.encode(query.trim(), "UTF-8")
                    "https://news.google.com/rss/search?q=$encoded&hl=${language.hl}&gl=${language.gl}&ceid=${language.ceid}"
                }
                else -> language.topStoriesUrl
            }
        }
        // Prefer direct publisher RSS when available — gives real thumbnails & descriptions
        if (topic != null && topic != GoogleNewsTopic.TOP_STORIES) {
            topicRssUrls[topic.id]?.let { return it }
        }
        if ((topic == null || topic == GoogleNewsTopic.TOP_STORIES) && query.isNullOrBlank() && !directRssUrl.isNullOrBlank()) {
            return directRssUrl
        }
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
        val ENGLISH_SOURCES: List<RegionalNewsSource> =
            listOf(
                RegionalNewsSource(
                    id = "en_google_news",
                    name = "Google News",
                    nativeName = "Google News",
                    languageCode = NewsLanguage.ENGLISH.code,
                    siteDomain = "news.google.com",
                    isDefault = true,
                    isGoogleNewsAggregator = true,
                ),
                RegionalNewsSource(
                    id = "en_bbc",
                    name = "BBC News",
                    nativeName = "BBC News",
                    languageCode = NewsLanguage.ENGLISH.code,
                    siteDomain = "bbc.com",
                    isDefault = true,
                    directRssUrl = "https://feeds.bbci.co.uk/news/rss.xml",
                    topicRssUrls =
                        mapOf(
                            "world_news" to "https://feeds.bbci.co.uk/news/world/rss.xml",
                            "india_news" to "https://feeds.bbci.co.uk/news/world/asia/india/rss.xml",
                            "business" to "https://feeds.bbci.co.uk/news/business/rss.xml",
                            "technology" to "https://feeds.bbci.co.uk/news/technology/rss.xml",
                            "science" to "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml",
                            "health" to "https://feeds.bbci.co.uk/news/health/rss.xml",
                            "entertainment" to "https://feeds.bbci.co.uk/news/entertainment_and_arts/rss.xml",
                            "education" to "https://feeds.bbci.co.uk/news/education/rss.xml",
                            "sports" to "https://feeds.bbci.co.uk/sport/rss.xml",
                        ),
                ),
                RegionalNewsSource(
                    id = "en_the_hindu",
                    name = "The Hindu",
                    nativeName = "The Hindu",
                    languageCode = NewsLanguage.ENGLISH.code,
                    siteDomain = "thehindu.com",
                    isDefault = true,
                    directRssUrl = "https://www.thehindu.com/news/national/feeder/default.rss",
                    topicRssUrls =
                        mapOf(
                            "india_news" to "https://www.thehindu.com/news/national/feeder/default.rss",
                            "world_news" to "https://www.thehindu.com/news/international/feeder/default.rss",
                            "business" to "https://www.thehindu.com/business/feeder/default.rss",
                            "sports" to "https://www.thehindu.com/sport/feeder/default.rss",
                            "science" to "https://www.thehindu.com/sci-tech/science/feeder/default.rss",
                            "technology" to "https://www.thehindu.com/sci-tech/technology/feeder/default.rss",
                            "entertainment" to "https://www.thehindu.com/entertainment/feeder/default.rss",
                            "health" to "https://www.thehindu.com/sci-tech/health/feeder/default.rss",
                        ),
                ),
                RegionalNewsSource(
                    id = "en_ndtv",
                    name = "NDTV",
                    nativeName = "NDTV",
                    languageCode = NewsLanguage.ENGLISH.code,
                    siteDomain = "ndtv.com",
                    isDefault = true,
                    directRssUrl = "https://feeds.feedburner.com/ndtvnews-top-stories",
                    topicRssUrls =
                        mapOf(
                            "india_news" to "https://feeds.feedburner.com/ndtvnews-india-news",
                            "world_news" to "https://feeds.feedburner.com/ndtvnews-world-news",
                            "business" to "https://feeds.feedburner.com/ndtvprofit-latest",
                            "sports" to "https://feeds.feedburner.com/ndtvsports-latest",
                            "technology" to "https://feeds.feedburner.com/gadgets360-latest",
                            "entertainment" to "https://feeds.feedburner.com/ndtvmovies-latest",
                        ),
                ),
                RegionalNewsSource(
                    id = "en_toi",
                    name = "Times of India",
                    nativeName = "Times of India",
                    languageCode = NewsLanguage.ENGLISH.code,
                    siteDomain = "timesofindia.indiatimes.com",
                    directRssUrl = "https://timesofindia.indiatimes.com/rssfeedstopstories.cms",
                    topicRssUrls =
                        mapOf(
                            "india_news" to "https://timesofindia.indiatimes.com/rssfeeds/-2128936835.cms",
                            "world_news" to "https://timesofindia.indiatimes.com/rssfeeds/296589292.cms",
                            "business" to "https://timesofindia.indiatimes.com/rssfeeds/1898055.cms",
                            "sports" to "https://timesofindia.indiatimes.com/rssfeeds/4719148.cms",
                            "technology" to "https://timesofindia.indiatimes.com/rssfeeds/66949542.cms",
                            "science" to "https://timesofindia.indiatimes.com/rssfeeds/-2128672765.cms",
                            "entertainment" to "https://timesofindia.indiatimes.com/rssfeeds/1081479906.cms",
                            "health" to "https://timesofindia.indiatimes.com/rssfeeds/3908999.cms",
                            "education" to "https://timesofindia.indiatimes.com/rssfeeds/913168846.cms",
                        ),
                ),
                RegionalNewsSource(
                    id = "en_indian_express",
                    name = "Indian Express",
                    nativeName = "Indian Express",
                    languageCode = NewsLanguage.ENGLISH.code,
                    siteDomain = "indianexpress.com",
                    directRssUrl = "https://indianexpress.com/feed/",
                    topicRssUrls =
                        mapOf(
                            "india_news" to "https://indianexpress.com/section/india/feed/",
                            "world_news" to "https://indianexpress.com/section/world/feed/",
                            "business" to "https://indianexpress.com/section/business/feed/",
                            "sports" to "https://indianexpress.com/section/sports/feed/",
                            "technology" to "https://indianexpress.com/section/technology/feed/",
                            "entertainment" to "https://indianexpress.com/section/entertainment/feed/",
                            "lifestyle" to "https://indianexpress.com/section/lifestyle/feed/",
                        ),
                ),
                RegionalNewsSource(
                    id = "en_reuters",
                    name = "Reuters",
                    nativeName = "Reuters",
                    languageCode = NewsLanguage.ENGLISH.code,
                    siteDomain = "reuters.com",
                ),
                RegionalNewsSource(
                    id = "en_guardian",
                    name = "The Guardian",
                    nativeName = "The Guardian",
                    languageCode = NewsLanguage.ENGLISH.code,
                    siteDomain = "theguardian.com",
                    directRssUrl = "https://www.theguardian.com/world/rss",
                    topicRssUrls =
                        mapOf(
                            "world_news" to "https://www.theguardian.com/world/rss",
                            "technology" to "https://www.theguardian.com/technology/rss",
                            "science" to "https://www.theguardian.com/science/rss",
                            "business" to "https://www.theguardian.com/business/rss",
                            "sports" to "https://www.theguardian.com/sport/rss",
                        ),
                ),
                RegionalNewsSource(
                    id = "en_yahoo",
                    name = "Yahoo News",
                    nativeName = "Yahoo News",
                    languageCode = NewsLanguage.ENGLISH.code,
                    siteDomain = "news.yahoo.com",
                    directRssUrl = "https://news.yahoo.com/rss/",
                    topicRssUrls =
                        mapOf(
                            "world_news" to "https://news.yahoo.com/rss/world",
                            "business" to "https://finance.yahoo.com/news/rssindex",
                            "technology" to "https://news.yahoo.com/rss/tech",
                            "science" to "https://news.yahoo.com/rss/science",
                            "health" to "https://news.yahoo.com/rss/health",
                            "sports" to "https://sports.yahoo.com/rss/",
                        ),
                ),
            )

        val HINDI_SOURCES: List<RegionalNewsSource> =
            listOf(
                RegionalNewsSource(
                    id = "hi_google_news",
                    name = "Google News",
                    nativeName = "गूगल न्यूज़",
                    languageCode = NewsLanguage.HINDI.code,
                    siteDomain = "news.google.com",
                    isDefault = true,
                    isGoogleNewsAggregator = true,
                ),
                RegionalNewsSource(
                    id = "hi_bbc",
                    name = "BBC Hindi",
                    nativeName = "बीबीसी हिंदी",
                    languageCode = NewsLanguage.HINDI.code,
                    siteDomain = "bbc.com/hindi",
                    isDefault = true,
                    directRssUrl = "https://feeds.bbci.co.uk/hindi/rss.xml",
                ),
                RegionalNewsSource(
                    id = "hi_dainik_bhaskar",
                    name = "Dainik Bhaskar",
                    nativeName = "दैनिक भास्कर",
                    languageCode = NewsLanguage.HINDI.code,
                    siteDomain = "bhaskar.com",
                    isDefault = true,
                    directRssUrl = "https://www.bhaskar.com/rss-v1--category-1061.xml",
                ),
                RegionalNewsSource(
                    id = "hi_aaj_tak",
                    name = "Aaj Tak",
                    nativeName = "आज तक",
                    languageCode = NewsLanguage.HINDI.code,
                    siteDomain = "aajtak.in",
                    isDefault = true,
                    directRssUrl = "https://www.aajtak.in/rssfeeds/?id=home",
                ),
                RegionalNewsSource(
                    id = "hi_amar_ujala",
                    name = "Amar Ujala",
                    nativeName = "अमर उजाला",
                    languageCode = NewsLanguage.HINDI.code,
                    siteDomain = "amarujala.com",
                    directRssUrl = "https://www.amarujala.com/rss/breaking-news.xml",
                ),
                RegionalNewsSource(
                    id = "hi_jagran",
                    name = "Dainik Jagran",
                    nativeName = "दैनिक जागरण",
                    languageCode = NewsLanguage.HINDI.code,
                    siteDomain = "jagran.com",
                ),
                RegionalNewsSource(
                    id = "hi_nbt",
                    name = "Navbharat Times",
                    nativeName = "नवभारत टाइम्स",
                    languageCode = NewsLanguage.HINDI.code,
                    siteDomain = "navbharattimes.indiatimes.com",
                    directRssUrl = "https://navbharattimes.indiatimes.com/rssfeedstopstories.cms",
                ),
                RegionalNewsSource(
                    id = "hi_abp",
                    name = "ABP News",
                    nativeName = "एबीपी न्यूज़",
                    languageCode = NewsLanguage.HINDI.code,
                    siteDomain = "abplive.com",
                    directRssUrl = "https://www.abplive.com/home/feed",
                ),
            )

        val MARATHI_SOURCES: List<RegionalNewsSource> =
            listOf(
                RegionalNewsSource(
                    id = "mr_google_news",
                    name = "Google News",
                    nativeName = "गूगल बातम्या",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "news.google.com",
                    isDefault = true,
                    isGoogleNewsAggregator = true,
                ),
                RegionalNewsSource(
                    id = "sakal",
                    name = "Sakal",
                    nativeName = "सकाळ",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "esakal.com",
                    isDefault = true,
                    directRssUrl = "https://www.esakal.com/rss",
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
                    id = "loksatta",
                    name = "Loksatta",
                    nativeName = "लोकसत्ता",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "loksatta.com",
                    isDefault = true,
                    directRssUrl = "https://www.loksatta.com/feed/",
                    topicRssUrls =
                        mapOf(
                            "maharashtra_news" to "https://www.loksatta.com/maharashtra/feed/",
                            "india_news" to "https://www.loksatta.com/desh-videsh/feed/",
                            "sports" to "https://www.loksatta.com/krida/feed/",
                            "entertainment" to "https://www.loksatta.com/manoranjan/feed/",
                            "business" to "https://www.loksatta.com/arthasatta/feed/",
                            "technology" to "https://www.loksatta.com/tantradnyan/feed/",
                        ),
                ),
                RegionalNewsSource(
                    id = "maharashtratimes",
                    name = "Maharashtra Times",
                    nativeName = "महाराष्ट्र टाइम्स",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "maharashtratimes.com",
                    isDefault = true,
                    directRssUrl = "https://maharashtratimes.com/rssfeedstopstories.cms",
                    topicRssUrls =
                        mapOf(
                            "maharashtra_news" to "https://maharashtratimes.com/maharashtra/rssfeedsection/2429066.cms",
                            "sports" to "https://maharashtratimes.com/sports/rssfeedsection/2429090.cms",
                            "entertainment" to "https://maharashtratimes.com/entertainment/rssfeedsection/2429086.cms",
                            "business" to "https://maharashtratimes.com/business/rssfeedsection/2429082.cms",
                        ),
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
                    directRssUrl = "https://www.tv9marathi.com/feed",
                ),
                RegionalNewsSource(
                    id = "abpmajha",
                    name = "ABP Majha",
                    nativeName = "एबीपी माझा",
                    languageCode = NewsLanguage.MARATHI.code,
                    siteDomain = "marathi.abplive.com",
                    directRssUrl = "https://marathi.abplive.com/home/feed",
                ),
            )

        private fun googleAggregatorFor(language: NewsLanguage): RegionalNewsSource =
            RegionalNewsSource(
                id = "${language.code}_google_news",
                name = "Google News (${language.displayName})",
                nativeName = "Google News",
                languageCode = language.code,
                siteDomain = "news.google.com",
                isDefault = true,
                isGoogleNewsAggregator = true,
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
                NewsLanguage.ENGLISH -> ENGLISH_SOURCES
                NewsLanguage.HINDI -> HINDI_SOURCES
                NewsLanguage.MARATHI -> MARATHI_SOURCES
                NewsLanguage.BENGALI ->
                    listOf(
                        googleAggregatorFor(language),
                        RegionalNewsSource("bn_bbc", "BBC Bangla", "বিবিসি বাংলা", "bn", "bbc.com/bengali", isDefault = true, directRssUrl = "https://feeds.bbci.co.uk/bengali/rss.xml"),
                        RegionalNewsSource("bn_anandabazar", "Anandabazar Patrika", "আনন্দবাজার পত্রিকা", "bn", "anandabazar.com", isDefault = true),
                    )
                NewsLanguage.TAMIL ->
                    listOf(
                        googleAggregatorFor(language),
                        RegionalNewsSource("ta_bbc", "BBC Tamil", "பிபிசி தமிழ்", "ta", "bbc.com/tamil", isDefault = true, directRssUrl = "https://feeds.bbci.co.uk/tamil/rss.xml"),
                        RegionalNewsSource("ta_dinamalar", "Dinamalar", "தினமலர்", "ta", "dinamalar.com", isDefault = true),
                    )
                NewsLanguage.TELUGU ->
                    listOf(
                        googleAggregatorFor(language),
                        RegionalNewsSource("te_bbc", "BBC Telugu", "బీబీసీ తెలుగు", "te", "bbc.com/telugu", isDefault = true, directRssUrl = "https://feeds.bbci.co.uk/telugu/rss.xml"),
                        RegionalNewsSource("te_eenadu", "Eenadu", "ఈనాడు", "te", "eenadu.net", isDefault = true),
                        RegionalNewsSource("te_sakshi", "Sakshi", "సాక్షి", "te", "sakshi.com"),
                    )
                NewsLanguage.KANNADA ->
                    listOf(
                        googleAggregatorFor(language),
                        RegionalNewsSource("kn_vijaykarnataka", "Vijay Karnataka", "ವಿಜಯ ಕರ್ನಾಟಕ", "kn", "vijaykarnataka.com", isDefault = true, directRssUrl = "https://vijaykarnataka.com/rssfeedstopstories.cms"),
                        RegionalNewsSource("kn_prajavani", "Prajavani", "ಪ್ರಜಾವಾಣಿ", "kn", "prajavani.net", isDefault = true),
                    )
                NewsLanguage.MALAYALAM ->
                    listOf(
                        googleAggregatorFor(language),
                        RegionalNewsSource("ml_manorama", "Manorama Online", "മനോരമ", "ml", "manoramaonline.com", isDefault = true, directRssUrl = "https://www.manoramaonline.com/rss/news.xml"),
                        RegionalNewsSource("ml_mathrubhumi", "Mathrubhumi", "മാതൃഭൂമി", "ml", "mathrubhumi.com", isDefault = true),
                    )
                NewsLanguage.GUJARATI ->
                    listOf(
                        googleAggregatorFor(language),
                        RegionalNewsSource("gu_bbc", "BBC Gujarati", "બીબીસી ગુજરાતી", "gu", "bbc.com/gujarati", isDefault = true, directRssUrl = "https://feeds.bbci.co.uk/gujarati/rss.xml"),
                        RegionalNewsSource("gu_divyabhaskar", "Divya Bhaskar", "દિવ્ય ભાસ્કર", "gu", "divyabhaskar.co.in", isDefault = true),
                    )
                NewsLanguage.PUNJABI ->
                    listOf(
                        googleAggregatorFor(language),
                        RegionalNewsSource("pa_bbc", "BBC Punjabi", "ਬੀਬੀਸੀ ਪੰਜਾਬੀ", "pa", "bbc.com/punjabi", isDefault = true, directRssUrl = "https://feeds.bbci.co.uk/punjabi/rss.xml"),
                        RegionalNewsSource("pa_ajit", "Ajit", "ਅਜੀਤ", "pa", "ajitjalandhar.com", isDefault = true),
                    )
                NewsLanguage.ODIA ->
                    listOf(
                        googleAggregatorFor(language),
                        RegionalNewsSource("or_sambad", "Sambad", "ସମ୍ବାଦ", "or", "sambad.in", isDefault = true),
                    )
                NewsLanguage.ASSAMESE ->
                    listOf(
                        googleAggregatorFor(language),
                        RegionalNewsSource("as_pratidin", "Asomiya Pratidin", "অসমীয়া প্ৰতিদিন", "as", "asomiyapratidin.in", isDefault = true),
                    )
                NewsLanguage.URDU ->
                    listOf(
                        googleAggregatorFor(language),
                        RegionalNewsSource("ur_bbc", "BBC Urdu", "بی بی سی اردو", "ur", "bbc.com/urdu", isDefault = true, directRssUrl = "https://feeds.bbci.co.uk/urdu/rss.xml"),
                    )
            }

        fun sourcesForLanguages(languages: List<NewsLanguage>): List<RegionalNewsSource> =
            languages.distinct().flatMap { sourcesFor(it) }

        fun defaultSourceIdsFor(language: NewsLanguage): List<String> =
            sourcesFor(language).filter { it.isDefault }.map { it.id }

        fun defaultSourceIdsForLanguages(languages: List<NewsLanguage>): List<String> =
            languages.distinct().flatMap { defaultSourceIdsFor(it) }.distinct()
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
    val description: String = "",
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
