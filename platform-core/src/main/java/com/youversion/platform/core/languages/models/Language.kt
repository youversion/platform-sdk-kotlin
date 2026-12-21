package com.youversion.platform.core.languages.models

import com.youversion.platform.core.di.PlatformInternalApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A language the YouVersion Platform supports. Every property except [textDirection] is `null` when the response
 * omits it, as it does for each field a request's `fields` leaves out. Two languages are equal when their [id]s
 * are equal.
 *
 * @property id The language's canonical BCP 47 id, such as `en` or `sr-Latn`.
 * @property language The language's ISO 639 subtag, such as `sr`.
 * @property script The ISO 15924 script code in [id], such as `Latn`, or `null` when [id] names no script.
 * @property scriptName The English name of [script], such as `Latin`.
 * @property aliases Deprecated or legacy subtags the platform maps to this language.
 * @property displayNames The language's name in each locale, keyed by the language tag of the locale the name is
 *     written in, such as `en` to `English`.
 * @property scripts Every ISO 15924 script code known for the language, such as `Cyrl` and `Latn`.
 * @property variants The variant subtags associated with the language, such as `1996`.
 * @property countries The ISO 3166 two-letter codes of the countries where the language is used, such as `US`.
 * @property textDirection The language's default text direction: `ltr` for left to right or `rtl` for right to
 *     left. `ltr` when the response omits it.
 * @property defaultBibleVersionId The id of the Bible version the platform chose as this language's default.
 */
@Serializable
public class Language
    @PlatformInternalApi
    constructor(
        @SerialName(CodingKey.ID) public val id: String? = null,
        @SerialName(CodingKey.LANGUAGE) public val language: String? = null,
        @SerialName(CodingKey.SCRIPT) public val script: String? = null,
        @SerialName(CodingKey.SCRIPT_NAME) public val scriptName: String? = null,
        @SerialName(CodingKey.ALIASES) public val aliases: List<String>? = null,
        @SerialName(CodingKey.DISPLAY_NAMES) public val displayNames: Map<String, String>? = null,
        @SerialName(CodingKey.SCRIPTS) public val scripts: List<String>? = null,
        @SerialName(CodingKey.VARIANTS) public val variants: List<String>? = null,
        @SerialName(CodingKey.COUNTRIES) public val countries: List<String>? = null,
        @SerialName(CodingKey.TEXT_DIRECTION) public val textDirection: String = "ltr",
        @SerialName(CodingKey.DEFAULT_BIBLE_VERSION_ID) public val defaultBibleVersionId: Int? = null,
    ) {
        /** The JSON field names a [Language] is read from, also accepted as `fields` when requesting languages. */
        public object CodingKey {
            /** The field for [Language.id]. */
            public const val ID: String = "id"

            /** The field for [Language.language]. */
            public const val LANGUAGE: String = "language"

            /** The field for [Language.script]. */
            public const val SCRIPT: String = "script"

            /** The field for [Language.scriptName]. */
            public const val SCRIPT_NAME: String = "script_name"

            /** The field for [Language.aliases]. */
            public const val ALIASES: String = "aliases"

            /** The field for [Language.displayNames]. */
            public const val DISPLAY_NAMES: String = "display_names"

            /** The field for [Language.scripts]. */
            public const val SCRIPTS: String = "scripts"

            /** The field for [Language.variants]. */
            public const val VARIANTS: String = "variants"

            /** The field for [Language.countries]. */
            public const val COUNTRIES: String = "countries"

            /** The field for [Language.textDirection]. */
            public const val TEXT_DIRECTION: String = "text_direction"

            /** The field for [Language.defaultBibleVersionId]. */
            public const val DEFAULT_BIBLE_VERSION_ID: String = "default_bible_version_id"
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Language) return false
            return id == other.id
        }

        override fun hashCode(): Int = id.hashCode()

        override fun toString(): String =
            "Language(id=$id, language=$language, script=$script, scriptName=$scriptName, aliases=$aliases, " +
                "displayNames=$displayNames, scripts=$scripts, variants=$variants, countries=$countries, " +
                "textDirection=$textDirection, defaultBibleVersionId=$defaultBibleVersionId)"
    }
