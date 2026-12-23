package com.music.bitchord.data.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The Recents shelf reads the newest twenty rows of the history page. It used
 * to read the whole page — a recursive walk of every node — and take twenty.
 * [InnertubeParser.collectSongsUntil] stops at twenty, and must give exactly
 * the rows and order the deep walk gives.
 */
class HistoryShelfParseTest {

    private fun row(index: Int) = buildJsonObject {
        put("playlistItemData", buildJsonObject { put("videoId", "vid$index") })
        put(
            "flexColumns",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put(
                            "musicResponsiveListItemFlexColumnRenderer",
                            buildJsonObject {
                                put(
                                    "text",
                                    buildJsonObject {
                                        put(
                                            "runs",
                                            buildJsonArray { add(buildJsonObject { put("text", "Song $index") }) },
                                        )
                                    },
                                )
                            },
                        )
                    },
                )
                add(
                    buildJsonObject {
                        put(
                            "musicResponsiveListItemFlexColumnRenderer",
                            buildJsonObject {
                                put(
                                    "text",
                                    buildJsonObject {
                                        put(
                                            "runs",
                                            buildJsonArray { add(buildJsonObject { put("text", "Artist $index") }) },
                                        )
                                    },
                                )
                            },
                        )
                    },
                )
            },
        )
    }

    private fun page(rows: Int) = buildJsonObject {
        put("contents", buildJsonObject {
            put("singleColumnBrowseResultsRenderer", buildJsonObject {
                put("tabs", buildJsonArray {
                    add(buildJsonObject {
                        put("tabRenderer", buildJsonObject {
                            put("content", buildJsonObject {
                                put("sectionListRenderer", buildJsonObject {
                                    put("contents", buildJsonArray {
                                        add(buildJsonObject {
                                            put("musicShelfRenderer", buildJsonObject {
                                                put("contents", buildJsonArray {
                                                    (0 until rows).forEach { index -> add(buildJsonObject { put("musicResponsiveListItemRenderer", row(index)) }) }
                                                })
                                            })
                                        })
                                    })
                                })
                            })
                        })
                    })
                })
            })
        })
    }

    @Test
    fun stopsAtTheLimitAndKeepsTheDeepWalksAnswer() {
        val response = page(60)

        val deep = InnertubeParser.collectSongsDeep(response).take(20)
        val until = InnertubeParser.collectSongsUntil(response, 20)

        assertEquals(deep.map { it.videoId }, until.map { it.videoId })
        assertEquals(deep.map { it.title }, until.map { it.title })
        assertEquals(20, until.size)
    }

    @Test
    fun aPageWithFewerRowsThanTheLimitStillAnswers() {
        val response = page(7)

        val deep = InnertubeParser.collectSongsDeep(response)
        val until = InnertubeParser.collectSongsUntil(response, 20)

        assertEquals(deep.map { it.videoId }, until.map { it.videoId })
    }

    /**
     * A page that lists one track twice, the second copy after the row the
     * shelf stops at.
     *
     * Inside the window the walk still sees a repeat and overwrites it, exactly
     * as the full read does. Past the window the walk has stopped, so a repeat
     * there never lands and the earlier copy's metadata stands. Same track in
     * the same position either way; this records which copy's title the shelf
     * shows rather than leaving it to be discovered on a device.
     */
    @Test
    fun aTrackListedTwicePastTheLimitKeepsTheFirstCopysMetadata() {
        fun rowOf(videoId: String, title: String) = buildJsonObject {
            put("playlistItemData", buildJsonObject { put("videoId", videoId) })
            put(
                "flexColumns",
                buildJsonArray {
                    add(buildJsonObject {
                        put("musicResponsiveListItemFlexColumnRenderer", buildJsonObject {
                            put("text", buildJsonObject {
                                put("runs", buildJsonArray { add(buildJsonObject { put("text", title) }) })
                            })
                        })
                    })
                },
            )
        }
        val response = buildJsonObject {
            put("contents", buildJsonObject {
                put("musicShelfRenderer", buildJsonObject {
                    put("contents", buildJsonArray {
                        add(buildJsonObject { put("musicResponsiveListItemRenderer", rowOf("same", "First filing")) })
                        add(buildJsonObject { put("musicResponsiveListItemRenderer", rowOf("other", "Another song")) })
                        add(buildJsonObject { put("musicResponsiveListItemRenderer", rowOf("same", "Second filing")) })
                    })
                })
            })
        }

        val deep = InnertubeParser.collectSongsDeep(response)
        val until = InnertubeParser.collectSongsUntil(response, 1)

        assertEquals(listOf("same", "other"), deep.map { it.videoId })
        assertEquals(listOf("same"), until.map { it.videoId })
        assertEquals("Second filing", deep.first().title)
        assertEquals("First filing", until.first().title)
    }

    /**
     * Not a test of the parser but of what it costs: set SPOOL_HISTORY_FIXTURE
     * to a real browse response (a playlist page carries the same row renderer
     * a history page does) and this prints the parse cost of both walks over it.
     */
    @Test
    fun measureAgainstARealPage() {
        val path = System.getenv("SPOOL_HISTORY_FIXTURE") ?: return
        val file = File(path)
        if (!file.isFile) return
        val text = file.readText()
        val root = Json.parseToJsonElement(text)

        val nodes = countNodes(root)
        val firstTwenty = countNodes(firstRows(root, 20))

        val untilRepeat = 5
        var untilBest = Long.MAX_VALUE
        repeat(untilRepeat) {
            val start = System.nanoTime()
            val songs = InnertubeParser.collectSongsUntil(root as JsonObject, 20)
            val took = (System.nanoTime() - start) / 1_000_000
            check(songs.size == 20) { "expected 20 rows, got ${songs.size}" }
            untilBest = minOf(untilBest, took)
        }
        var deepBest = Long.MAX_VALUE
        repeat(untilRepeat) {
            val start = System.nanoTime()
            InnertubeParser.collectSongsDeep(root)
            deepBest = minOf(deepBest, (System.nanoTime() - start) / 1_000_000)
        }
        println(
            "HISTORY-PARSE bytes=${text.length} nodes=$nodes first20Nodes=$firstTwenty " +
                "deepMs=$deepBest until20Ms=$untilBest",
        )
    }

    private fun countNodes(node: JsonElement): Int = when (node) {
        is JsonObject -> 1 + node.values.sumOf(::countNodes)
        is JsonArray -> 1 + node.sumOf(::countNodes)
        else -> 1
    }

    /** The first [rows] row renderers of a page, as their own little document. */
    private fun firstRows(root: JsonElement, rows: Int): JsonElement {
        val found = mutableListOf<JsonElement>()
        fun walk(node: JsonElement) {
            if (found.size >= rows) return
            if (node is JsonObject) {
                node["musicResponsiveListItemRenderer"]?.let { found.add(it) }
                node.values.forEach(::walk)
            } else if (node is JsonArray) {
                node.forEach(::walk)
            }
        }
        walk(root)
        return buildJsonArray { found.forEach { add(it) } }
    }
}
