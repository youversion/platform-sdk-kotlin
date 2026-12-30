package com.youversion.platform.core.languages.domain

import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.api.languageSubtag
import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.languages.models.Language
import java.util.Locale

/**
 * Responsible for fetching, caching, and retrieving languages
 */
public class LanguageRepository(
    private val bibleVersionRepository: BibleVersionRepository,
) {
    private val localeCountryCode: String
        get() = Locale.getDefault().country.takeIf { it.isNotEmpty() } ?: "US"
    private val localeLanguageCode: String
        get() = Locale.getDefault().languageSubtag().orEmpty()

    /** The device's language preference as BCP 47 ranges, most specific first, or empty when it names no language. */
    private val languageRanges: List<String>
        get() {
            val locale = Locale.forLanguageTag(Locale.getDefault().toLanguageTag())
            val language = locale.languageSubtag() ?: return emptyList()
            val subtags = listOf(language, locale.script, locale.country).filter { it.isNotEmpty() }

            val primary = subtags.joinToString("-")
            return when (subtags.size) {
                1 -> listOf(primary)
                else -> listOf(primary, subtags.dropLast(1).joinToString("-"))
            }
        }

    private var suggestedLanguageTags: List<String>? = null

    private var languageNames: Map<String, String> = emptyMap()

    /**
     * Returns a list of languages based on the given country.
     */
    public suspend fun suggestedLanguages(country: String): List<Language> =
        YouVersionApi
            .languages
            .languages(
                country = country,
                fields = listOf(Language.CodingKey.LANGUAGE, Language.CodingKey.DISPLAY_NAMES),
                languageRanges = languageRanges,
            ).data

    /**
     * Returns a list of all languages, paginated
     */
    public suspend fun languages(): List<Language> =
        YouVersionApi
            .languages
            .languages(
                fields = listOf(Language.CodingKey.LANGUAGE, Language.CodingKey.DISPLAY_NAMES),
                languageRanges = languageRanges,
            ).data

    /**
     * Returns the distinct language tags across all permitted versions, awaiting the
     * permitted-versions load if it has not yet completed.
     */
    public suspend fun allPermittedLanguageTags(): List<String> =
        bibleVersionRepository
            .permittedVersionsListing()
            .mapNotNull { it.languageTag }
            .distinct()

    /**
     * Returns the language subtags suggested for the device's country, or for `US` when the device names no country.
     * Falls back to `en` and `es` when the platform suggests none. When any permitted version is listed, keeps only
     * the languages that match a permitted version's language tag, which can leave the list empty. The first result
     * is kept for the lifetime of this repository.
     *
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] if the server answers with an error or
     *     a response cannot be decoded.
     * @throws java.io.IOException if the connection fails.
     */
    public suspend fun suggestedLanguageTags(): List<String> {
        suggestedLanguageTags?.let { return it }

        val data = suggestedLanguages(localeCountryCode)
        val codes = if (data.isEmpty()) listOf("en", "es") else extractLanguageCodes(data)

        val permittedVersions = bibleVersionRepository.permittedVersionsListing()
        val result =
            if (permittedVersions.isEmpty()) {
                codes
            } else {
                codes.filter { languageCode ->
                    permittedVersions.any { it.languageTag == languageCode }
                }
            }

        suggestedLanguageTags = result
        return result
    }

    private fun extractLanguageCodes(languages: List<Language>): List<String> =
        languages
            .mapNotNull { it.language }
            .distinct()

    /**
     * Fetches every language's display names and keeps one name per language subtag for [languageName]. A language
     * with one name keeps that name; otherwise the name in the device's language is kept, then the name in
     * [version]'s language, then the English name, then the first name listed. Does nothing once names are loaded.
     *
     * @param version The Bible version whose language to prefer after the device's, or `null` to skip that step.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] if the server answers with an error or
     *     the response cannot be decoded.
     * @throws java.io.IOException if the connection fails.
     */
    public suspend fun loadLanguageNames(version: BibleVersion?) {
        if (languageNames.isNotEmpty()) return

        val result = languages()

        val langNames =
            result
                .mapNotNull { language ->
                    language.language?.let { code ->
                        language.displayNames?.let { displayNames ->
                            bestDisplayName(displayNames, version)?.let { name ->
                                code to name
                            }
                        }
                    }
                }.toMap()

        languageNames = langNames
    }

    /**
     * Returns the display name for the language subtag [lang]: the name [loadLanguageNames] loaded when there is one,
     * otherwise the language's name in the device's locale, otherwise [lang] itself.
     */
    public fun languageName(lang: String): String {
        languageNames[lang]?.let { return it }
        val displayName = Locale.forLanguageTag(lang).getDisplayLanguage(Locale.getDefault())
        return displayName.takeIf { it.isNotBlank() } ?: lang
    }

    private fun bestDisplayName(
        names: Map<String, String?>,
        version: BibleVersion?,
    ): String? {
        if (names.isEmpty()) return null
        if (names.size < 2) return names.entries.firstOrNull()?.value

        names[localeLanguageCode]?.let { return it }
        version?.languageTag?.let { names[it] }?.let { return it }
        names["en"]?.let { return it }

        return names.entries.firstOrNull()?.value
    }
}
