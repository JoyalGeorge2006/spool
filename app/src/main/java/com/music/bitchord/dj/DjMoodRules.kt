package com.music.bitchord.dj

import java.util.Locale

/**
 * The two mood rules [DjShelves] asks the planner for, lifted out so the planner file itself is
 * untouched: Spool's planner is the engine and is not to be rewritten for a screen.
 *
 * Both are copied verbatim from Auden's DjPlanner so the shelves rank and filter moods exactly as
 * Auden's page does.
 */
internal object DjMoodRules {
    fun matchesMood(t: DjTrack, mood: DjMood, genres: List<String>): Boolean {
        val text = (listOfNotNull(t.genre, t.title, t.album) + genres).joinToString(" ").lowercase(Locale.ROOT)
        return mood.keywords.any { it in text }
    }

    fun moodPrior(mood: DjMood, hour: Int, weekend: Boolean): Double {
        val morning = hour in 5..11
        val afternoon = hour in 12..18
        val evening = hour in 19..22
        return when (mood) {
            DjMood.ENERGY -> when {
                morning -> 1.0
                afternoon -> if (weekend) 0.9 else 0.6
                evening -> if (weekend) 0.9 else 0.5
                else -> 0.2
            }
            DjMood.FOCUS -> when {
                afternoon && !weekend -> 1.0
                morning && !weekend -> 0.7
                else -> 0.3
            }
            DjMood.CHILL -> when {
                evening || hour !in 5..11 -> 1.0
                else -> 0.5
            }
            DjMood.ACOUSTIC -> when {
                evening || hour !in 5..11 -> 0.9
                else -> 0.6
            }
            DjMood.PARTY -> when {
                weekend && (evening || !(morning || afternoon)) -> 1.0
                evening -> 0.5
                else -> 0.15
            }
            DjMood.WORKOUT -> when {
                morning -> if (weekend) 0.8 else 1.0
                afternoon -> 0.8
                evening -> 0.6
                else -> 0.1
            }
            DjMood.ROMANTIC -> if (evening || hour !in 5..18) 1.0 else 0.4
            DjMood.MELANCHOLY -> when {
                hour !in 5..22 -> 0.9
                evening -> 0.8
                else -> 0.35
            }
            DjMood.HAPPY -> when {
                morning -> 1.0
                afternoon -> 0.9
                evening -> 0.6
                else -> 0.2
            }
            DjMood.SLEEP -> when {
                hour !in 5..22 -> 1.0
                evening -> 0.6
                else -> 0.1
            }
            DjMood.ROAD_TRIP -> when {
                weekend -> 1.0
                afternoon -> 0.6
                else -> 0.4
            }
            DjMood.NOSTALGIC -> if (evening) 0.8 else 0.5
            DjMood.LATIN -> when {
                weekend && evening -> 1.0
                else -> 0.6
            }
            DjMood.NIGHT -> when {
                hour !in 5..22 -> 1.0
                evening -> 0.8
                else -> 0.15
            }
            DjMood.COFFEE -> when {
                morning -> 1.0
                afternoon -> 0.7
                else -> 0.3
            }
            DjMood.RAINY -> if (evening || hour !in 5..22) 0.7 else 0.4
        }
    }
}
