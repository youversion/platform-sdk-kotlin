package com.youversion.platform.ui.views.versions

import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.os.ConfigurationCompat
import com.youversion.platform.ui.R
import java.text.NumberFormat
import java.util.Locale

private const val FIRST_ARGUMENT = "%1\$s"
private const val PLURAL_QUANTITY = 4

/** The "3 Versions in 2 Languages" text for the composition's locale. */
@Composable
internal fun versionsStatisticsText(
    versionsCount: Int,
    languagesCount: Int,
): String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val resources = LocalResources.current
    val englishResources =
        remember(context, configuration) {
            val englishConfiguration = Configuration(configuration).apply { setLocale(Locale.ENGLISH) }
            context.createConfigurationContext(englishConfiguration).resources
        }
    return remember(resources, englishResources, configuration, versionsCount, languagesCount) {
        versionsStatisticsText(resources, englishResources, versionsCount, languagesCount)
    }
}

/**
 * The versions and languages counts, formatted for the locale of [resources] and each with its own plural form. A
 * locale whose plural resources are not translated yet gets its translated `yv_versions_statistics` sentence instead. A
 * locale the SDK has no translations for shows English text, so it takes its plural forms and digits from
 * [englishResources] too.
 */
internal fun versionsStatisticsText(
    resources: Resources,
    englishResources: Resources,
    versionsCount: Int,
    languagesCount: Int,
): String {
    val isEnglishText =
        resources.getString(R.string.yv_versions_statistics) ==
            englishResources.getString(R.string.yv_versions_statistics)
    val textResources = if (isEnglishText) englishResources else resources
    val locale = ConfigurationCompat.getLocales(textResources.configuration)[0] ?: Locale.getDefault()
    val numberFormat = NumberFormat.getIntegerInstance(locale)
    val versionsCountText = numberFormat.format(versionsCount)
    val languagesCountText = numberFormat.format(languagesCount)
    if (!hasTranslatedPlurals(textResources, englishResources)) {
        return textResources.getString(R.string.yv_versions_statistics, versionsCountText, languagesCountText)
    }
    return textResources.getString(
        R.string.yv_versions_in_languages,
        textResources.getQuantityString(R.plurals.yv_versions_count, versionsCount, versionsCountText),
        textResources.getQuantityString(R.plurals.yv_languages_count, languagesCount, languagesCountText),
    )
}

/**
 * Whether every text of the pluralized sentence is in the language of [resources]. Android does not report that a
 * resource fell back to English, so a text equal to the English one counts as translated only when the locale's
 * `yv_versions_statistics` uses the same words, like "Versions" in French, "in" in German, or all of them in English.
 *
 * Delete this function and the `yv_versions_statistics` fallback once every shipped locale has synced plural resources.
 * Keep the switch to English resources for locales the SDK has no translations for.
 */
private fun hasTranslatedPlurals(
    resources: Resources,
    englishResources: Resources,
): Boolean {
    val statistics = resources.getString(R.string.yv_versions_statistics)
    return pluralizedTexts(resources).zip(pluralizedTexts(englishResources)).all { (text, englishText) ->
        text != englishText || text.removePrefix(FIRST_ARGUMENT) in statistics
    }
}

private fun pluralizedTexts(resources: Resources): List<String> =
    listOf(
        resources.getQuantityText(R.plurals.yv_versions_count, PLURAL_QUANTITY).toString(),
        resources.getQuantityText(R.plurals.yv_languages_count, PLURAL_QUANTITY).toString(),
        resources.getString(R.string.yv_versions_in_languages),
    )
