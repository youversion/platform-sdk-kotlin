package com.youversion.platform.ui.views.versions

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.icu.text.PluralRules
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.os.ConfigurationCompat
import com.youversion.platform.ui.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class VersionsStatisticsTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context get() = composeTestRule.activity

    private val englishResources: Resources get() = localizedContext("en").resources

    // ----- English

    @Test
    fun `English counts use their singular and plural forms`() {
        assertEquals("1 Version in 1 Language", statistics(englishResources, 1, 1))
        assertEquals("2 Versions in 1 Language", statistics(englishResources, 2, 1))
        assertEquals("2 Versions in 2 Languages", statistics(englishResources, 2, 2))
        assertEquals("5 Versions in 5 Languages", statistics(englishResources, 5, 5))
    }

    @Test
    fun `counts over a thousand are grouped for the locale`() {
        assertEquals("1,234 Versions in 1,000 Languages", statistics(englishResources, 1234, 1000))
        assertEquals("1.234 Übersetzungen in 1.000 Sprachen", statistics(germanResources(), 1234, 1000))
    }

    @Test
    fun `a locale the SDK has no translations for uses the English plurals`() {
        assertEquals("1 Version in 1 Language", statistics(localizedContext("da").resources, 1, 1))
    }

    @Test
    fun `English text keeps the English plural forms in a locale with other plural rules`() {
        assertEquals("5 Versions in 3 Languages", statistics(localizedContext("fil-PH").resources, 5, 3))
        assertEquals("21 Versions in 21 Languages", statistics(localizedContext("hr").resources, 21, 21))
    }

    @Test
    fun `English text keeps the English digits in a locale with other digits`() {
        assertEquals("1,234 Versions in 5 Languages", statistics(localizedContext("fa").resources, 1234, 5))
    }

    @Test
    @Suppress("DEPRECATION")
    fun `resources without a locale format counts for the default locale`() {
        val base = englishResources
        val localelessResources =
            object : Resources(base.assets, base.displayMetrics, base.configuration) {
                override fun getConfiguration(): Configuration = Configuration().apply { setLocales(LocaleList()) }
            }
        assertNull(ConfigurationCompat.getLocales(localelessResources.configuration)[0])

        val defaultLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)

            assertEquals(
                "1.234 Versions in 1.000 Languages",
                versionsStatisticsText(localelessResources, localelessResources, 1234, 1000),
            )
        } finally {
            Locale.setDefault(defaultLocale)
        }
    }

    // ----- Plurals not translated yet

    @Test
    fun `a locale without translated plurals keeps its translated sentence`() {
        val arabic = FakeResources("ar-SA", strings = mapOf(R.string.yv_versions_statistics to ARABIC_STATISTICS))
        val spanish = FakeResources("es", strings = mapOf(R.string.yv_versions_statistics to SPANISH_STATISTICS))

        assertEquals("٥ إصدار بـ ٢ لغة", statistics(arabic, 5, 2))
        assertEquals("1 Versiones en 1 Idiomas", statistics(spanish, 1, 1))
        assertEquals("3 Versiones en 2 Idiomas", statistics(spanish, 3, 2))
    }

    @Test
    fun `a locale missing any one of the plural resources keeps its translated sentence`() {
        val statistics = R.string.yv_versions_statistics to SPANISH_STATISTICS
        val sentence = R.string.yv_versions_in_languages to "%1\$s en %2\$s"
        val versions = R.plurals.yv_versions_count to spanishVersions
        val languages = R.plurals.yv_languages_count to spanishLanguages

        listOf(
            FakeResources("es", strings = mapOf(statistics, sentence), plurals = mapOf(versions)),
            FakeResources("es", strings = mapOf(statistics, sentence), plurals = mapOf(languages)),
            FakeResources("es", strings = mapOf(statistics), plurals = mapOf(versions, languages)),
        ).forEach { spanish ->
            assertEquals("1 Versiones en 1 Idiomas", statistics(spanish, 1, 1))
        }
    }

    @Test
    fun `a locale whose rules use the singular for two does not count English plurals as translated`() {
        val filipino =
            FakeResources(
                "fil-PH",
                strings =
                    mapOf(
                        R.string.yv_versions_statistics to "%1\$s Bersyon sa %2\$s Wika",
                        R.string.yv_versions_in_languages to "%1\$s sa %2\$s",
                    ),
            )

        assertEquals("5 Bersyon sa 3 Wika", statistics(filipino, 5, 3))
    }

    // ----- Translated plurals

    @Test
    fun `Arabic uses its own plural forms once they are translated`() {
        val arabic = arabicResources()

        assertEquals("إصدار واحد بـ لغة واحدة", statistics(arabic, 1, 1))
        assertEquals("إصداران بـ لغتان", statistics(arabic, 2, 2))
        assertEquals("٥ إصدارات بـ ٥ لغات", statistics(arabic, 5, 5))
        assertEquals("١١ إصدارًا بـ ٥ لغات", statistics(arabic, 11, 5))
    }

    @Test
    fun `a translation that shares a word with English still counts as translated`() {
        val french =
            FakeResources(
                "fr",
                strings =
                    mapOf(
                        R.string.yv_versions_statistics to "%1\$s Versions en %2\$s Langues",
                        R.string.yv_versions_in_languages to "%1\$s en %2\$s",
                    ),
                plurals =
                    mapOf(
                        R.plurals.yv_versions_count to mapOf("one" to "%1\$s Version", "other" to "%1\$s Versions"),
                        R.plurals.yv_languages_count to mapOf("one" to "%1\$s Langue", "other" to "%1\$s Langues"),
                    ),
            )

        assertEquals("1 Version en 1 Langue", statistics(french, 1, 1))
        assertEquals("3 Versions en 2 Langues", statistics(french, 3, 2))
        assertEquals("1 Übersetzung in 1 Sprache", statistics(germanResources(), 1, 1))
    }

    @Test
    fun `the composable reads the resources of the composition`() {
        val arabic = arabicResources()
        val arabicContext =
            object : ContextWrapper(context) {
                override fun getResources(): Resources = arabic
            }

        composeTestRule.setContent {
            CompositionLocalProvider(LocalContext provides arabicContext) {
                Text(versionsStatisticsText(versionsCount = 2, languagesCount = 5))
            }
        }

        composeTestRule.onNodeWithText("إصداران بـ ٥ لغات").assertIsDisplayed()
    }

    // ----- Helpers

    private fun statistics(
        resources: Resources,
        versionsCount: Int,
        languagesCount: Int,
    ): String = versionsStatisticsText(resources, englishResources, versionsCount, languagesCount)

    private fun localizedContext(languageTag: String): Context =
        context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(languageTag)) },
        )

    private fun arabicResources(): Resources =
        FakeResources(
            "ar-SA",
            strings =
                mapOf(
                    R.string.yv_versions_statistics to ARABIC_STATISTICS,
                    R.string.yv_versions_in_languages to "%1\$s بـ %2\$s",
                ),
            plurals =
                mapOf(
                    R.plurals.yv_versions_count to
                        mapOf(
                            "one" to "إصدار واحد",
                            "two" to "إصداران",
                            "few" to "%1\$s إصدارات",
                            "many" to "%1\$s إصدارًا",
                            "other" to "%1\$s إصدار",
                        ),
                    R.plurals.yv_languages_count to
                        mapOf(
                            "one" to "لغة واحدة",
                            "two" to "لغتان",
                            "few" to "%1\$s لغات",
                            "many" to "%1\$s لغة",
                            "other" to "%1\$s لغة",
                        ),
                ),
        )

    private fun germanResources(): Resources =
        FakeResources(
            "de",
            strings =
                mapOf(
                    R.string.yv_versions_statistics to "%1\$s Übersetzungen in %2\$s Sprachen",
                    R.string.yv_versions_in_languages to "%1\$s in %2\$s",
                ),
            plurals =
                mapOf(
                    R.plurals.yv_versions_count to
                        mapOf("one" to "%1\$s Übersetzung", "other" to "%1\$s Übersetzungen"),
                    R.plurals.yv_languages_count to mapOf("one" to "%1\$s Sprache", "other" to "%1\$s Sprachen"),
                ),
        )

    private val spanishVersions = mapOf("one" to "%1\$s Versión", "other" to "%1\$s Versiones")

    private val spanishLanguages = mapOf("one" to "%1\$s Idioma", "other" to "%1\$s Idiomas")

    /**
     * Resources for [languageTag] that hold only the given translations and fall back to English for the rest, so these
     * tests do not depend on which translations have been synced.
     */
    @Suppress("DEPRECATION")
    private inner class FakeResources(
        languageTag: String,
        private val strings: Map<Int, String> = emptyMap(),
        private val plurals: Map<Int, Map<String, String>> = emptyMap(),
        base: Resources = localizedContext(languageTag).resources,
    ) : Resources(base.assets, base.displayMetrics, base.configuration) {
        private val english = englishResources
        private val pluralRules = PluralRules.forLocale(Locale.forLanguageTag(languageTag))

        override fun getText(id: Int): CharSequence = strings[id] ?: english.getText(id)

        override fun getQuantityText(
            id: Int,
            quantity: Int,
        ): CharSequence {
            val category = pluralRules.select(quantity.toDouble())
            val forms = plurals[id] ?: return english.getQuantityText(id, if (category == "one") 1 else 2)
            return forms[category] ?: forms.getValue("other")
        }
    }

    private companion object {
        const val ARABIC_STATISTICS = "%1\$s إصدار بـ %2\$s لغة"
        const val SPANISH_STATISTICS = "%1\$s Versiones en %2\$s Idiomas"
    }
}
