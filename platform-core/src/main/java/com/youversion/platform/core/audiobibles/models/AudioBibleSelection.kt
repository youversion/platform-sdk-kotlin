package com.youversion.platform.core.audiobibles.models

import com.youversion.platform.core.bibles.domain.BibleReference

/**
 * Chooses and orders the Audio Bible recordings a component may play for a passage.
 *
 * The component calls it with the passage's [BibleReference] and every recording the catalog lists for that
 * passage's Bible version, across all pages, in the server's order. Return the recordings to try, in preference
 * order: the component plays the first one that has audio and verse timings for the whole passage and skips the
 * rest. Return a subset of the list given; a recording that is not in it is ignored, and a repeated one is tried
 * once. An empty list hides audio for the passage.
 *
 * The same selection works for every component that plays Audio Bibles, such as `BibleCard`.
 */
public typealias AudioBibleSelection = (
    reference: BibleReference,
    audioBibles: List<AudioBible>,
) -> List<AudioBible>
