package com.adityamathur.treattown.feature.meta.town

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.adityamathur.treattown.core.data.Chapter
import com.adityamathur.treattown.feature.meta.R

/** Story cast. Avatars are drawn as coloured circles with an initial for now. */
enum class Speaker(@StringRes val nameRes: Int, val color: Color) {
    LILY(R.string.speaker_lily, Color(0xFFE85D8F)),
    GRANDMA(R.string.speaker_grandma, Color(0xFF8E6BBF)),
    BAKER_BUN(R.string.speaker_baker_bun, Color(0xFFE0A86B)),
    CAPTAIN_COCOA(R.string.speaker_captain_cocoa, Color(0xFF6B4226)),
}

data class Line(val speaker: Speaker, @StringRes val text: Int)

/** A short story beat shown once. */
data class StoryBeat(val id: String, val lines: List<Line>)

object TownContent {

    @StringRes
    fun chapterName(chapter: Chapter): Int = when (chapter) {
        Chapter.BAKERY_STREET -> R.string.district_bakery_street
        Chapter.CHOCOLATE_HARBOR -> R.string.district_chocolate_harbor
    }

    @StringRes
    fun taskTitle(id: String): Int = when (id) {
        "bakery_rubble" -> R.string.task_bakery_rubble
        "bakery_path" -> R.string.task_bakery_path
        "bakery_bench" -> R.string.task_bakery_bench
        "bakery_walls" -> R.string.task_bakery_walls
        "bakery_awning" -> R.string.task_bakery_awning
        "bakery_flowers" -> R.string.task_bakery_flowers
        "bakery_fountain" -> R.string.task_bakery_fountain
        "bakery_lamps" -> R.string.task_bakery_lamps
        "bakery_tree" -> R.string.task_bakery_tree
        "bakery_lights" -> R.string.task_bakery_lights
        "bakery_sign" -> R.string.task_bakery_sign
        "bakery_open" -> R.string.task_bakery_open
        "harbor_pier" -> R.string.task_harbor_pier
        "harbor_water" -> R.string.task_harbor_water
        "harbor_boat" -> R.string.task_harbor_boat
        "harbor_crates" -> R.string.task_harbor_crates
        "harbor_shop" -> R.string.task_harbor_shop
        "harbor_sail" -> R.string.task_harbor_sail
        "harbor_lighthouse" -> R.string.task_harbor_lighthouse
        "harbor_beacon" -> R.string.task_harbor_beacon
        "harbor_flags" -> R.string.task_harbor_flags
        "harbor_lanterns" -> R.string.task_harbor_lanterns
        "harbor_cafe" -> R.string.task_harbor_cafe
        "harbor_fountain" -> R.string.task_harbor_fountain
        else -> R.string.task_unknown
    }

    /** Intro when a chapter opens, a beat halfway (6 tasks), and an outro when it is restored. */
    fun beats(chapter: Chapter): Triple<StoryBeat, StoryBeat, StoryBeat> = when (chapter) {
        Chapter.BAKERY_STREET -> Triple(
            StoryBeat(
                "bakery_intro",
                listOf(
                    Line(Speaker.LILY, R.string.story_bakery_intro_1),
                    Line(Speaker.GRANDMA, R.string.story_bakery_intro_2),
                    Line(Speaker.LILY, R.string.story_bakery_intro_3),
                ),
            ),
            StoryBeat(
                "bakery_mid",
                listOf(
                    Line(Speaker.BAKER_BUN, R.string.story_bakery_mid_1),
                    Line(Speaker.LILY, R.string.story_bakery_mid_2),
                ),
            ),
            StoryBeat(
                "bakery_outro",
                listOf(
                    Line(Speaker.BAKER_BUN, R.string.story_bakery_outro_1),
                    Line(Speaker.LILY, R.string.story_bakery_outro_2),
                ),
            ),
        )
        Chapter.CHOCOLATE_HARBOR -> Triple(
            StoryBeat(
                "harbor_intro",
                listOf(
                    Line(Speaker.CAPTAIN_COCOA, R.string.story_harbor_intro_1),
                    Line(Speaker.LILY, R.string.story_harbor_intro_2),
                ),
            ),
            StoryBeat(
                "harbor_mid",
                listOf(
                    Line(Speaker.CAPTAIN_COCOA, R.string.story_harbor_mid_1),
                    Line(Speaker.LILY, R.string.story_harbor_mid_2),
                ),
            ),
            StoryBeat(
                "harbor_outro",
                listOf(
                    Line(Speaker.CAPTAIN_COCOA, R.string.story_harbor_outro_1),
                    Line(Speaker.LILY, R.string.story_harbor_outro_2),
                ),
            ),
        )
    }
}
