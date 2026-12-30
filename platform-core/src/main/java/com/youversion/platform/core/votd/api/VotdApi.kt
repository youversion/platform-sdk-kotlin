package com.youversion.platform.core.votd.api

import com.youversion.platform.core.votd.models.YouVersionVerseOfTheDay

/**
 * Fetches the verse of the day. Reach it through [com.youversion.platform.core.api.YouVersionApi.votd].
 */
public interface VotdApi {
    /**
     * Retrieves the Verse of the Day from YouVersion.
     *
     * A valid [com.youversion.platform.core.YouVersionPlatformConfiguration.appKey] must be set before calling this function.
     *
     * @param dayOfTheYear Which verse of the day to get
     * @return The day's [YouVersionVerseOfTheDay], whose [YouVersionVerseOfTheDay.imageId] is `null` when the day
     *     has no image.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response.
     */
    public suspend fun verseOfTheDay(dayOfTheYear: Int = 1): YouVersionVerseOfTheDay

    /**
     * Retrieves the verse of the day for [dayOfTheYear], with its image chosen for [languageRanges].
     *
     * A valid [com.youversion.platform.core.YouVersionPlatformConfiguration.appKey] must be set before calling this
     * function.
     *
     * @param dayOfTheYear Which verse of the day to get, starting at 1.
     * @param languageRanges BCP 47 language ranges, most preferred first, such as `["es-MX", "en"]`, used to pick
     *     the day's image. An empty list sends none and lets the server pick its default.
     * @return The day's [YouVersionVerseOfTheDay], whose [YouVersionVerseOfTheDay.imageId] is `null` when the day
     *     has no image.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response.
     */
    public suspend fun verseOfTheDay(
        dayOfTheYear: Int,
        languageRanges: List<String>,
    ): YouVersionVerseOfTheDay

    /**
     * Retrieves the verse of the day for every day of the year.
     *
     * @return Each day's [YouVersionVerseOfTheDay], whose [YouVersionVerseOfTheDay.imageId] is `null` when that day
     *     has no image.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response.
     */
    public suspend fun verseOfTheDays(): List<YouVersionVerseOfTheDay>

    /**
     * Retrieves the verse of the day for every day of the year, with images chosen for [languageRanges].
     *
     * A valid [com.youversion.platform.core.YouVersionPlatformConfiguration.appKey] must be set before calling this
     * function.
     *
     * @param languageRanges BCP 47 language ranges, most preferred first, used to pick each day's image. An empty
     *     list sends none and lets the server pick its default.
     * @return Each day's [YouVersionVerseOfTheDay], whose [YouVersionVerseOfTheDay.imageId] is `null` when that day
     *     has no image.
     * @throws [com.youversion.platform.core.api.YouVersionNetworkException] for any invalid request or response.
     */
    public suspend fun verseOfTheDays(languageRanges: List<String>): List<YouVersionVerseOfTheDay>
}
