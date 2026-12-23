package com.music.bitchord

import com.music.bitchord.data.innertube.InnertubeParser
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Where the account photo is read from.
 *
 * The header renderer is the first place to look and not the only one: the
 * photo is optional there, and a session can answer a header with no
 * `accountPhoto` while the same response lists the active channel as an
 * `accountItem` carrying one. Reading only the header is what left the settings
 * row drawing initials on a phone whose picture the app already had.
 *
 * The fixtures are built rather than typed as string literals: a hand-written
 * brace in one of these makes the test fail on JSON syntax instead of on the
 * thing it is meant to pin, which is what the first version of this file did.
 */
class AccountPhotoParseTest {

    @Test
    fun `the header's own photo is used`() {
        val account = InnertubeParser.parseAccount(
            menu(header("Ada Lovelace", "ada@example.com", "https://yt3.ggpht.com/header")),
        )
        assertEquals("Ada Lovelace", account?.name)
        assertEquals("ada@example.com", account?.email)
        assertEquals("https://yt3.ggpht.com/header", account?.thumbnailUrl)
    }

    @Test
    fun `a header without a photo takes the active channel's`() {
        val account = InnertubeParser.parseAccount(
            menu(
                header("Ada Lovelace", "ada@example.com", photo = null),
                items = listOf(item("Ada Lovelace", "https://yt3.ggpht.com/item")),
            ),
        )
        assertEquals("Ada Lovelace", account?.name)
        assertEquals("https://yt3.ggpht.com/item", account?.thumbnailUrl)
    }

    @Test
    fun `no photo anywhere is no photo`() {
        val account = InnertubeParser.parseAccount(
            menu(
                header("Ada Lovelace", "ada@example.com", photo = null),
                items = listOf(item("Ada Lovelace", photo = null)),
            ),
        )
        assertEquals("Ada Lovelace", account?.name)
        assertNull(account?.thumbnailUrl)
    }

    @Test
    fun `a name given as simple text still parses`() {
        val simpleTextName = buildJsonObject {
            putJsonObject("accountName") { put("simpleText", "Ada Lovelace") }
        }
        val account = InnertubeParser.parseAccount(menu(simpleTextName))
        assertEquals("Ada Lovelace", account?.name)
    }

    /** One `activeAccountHeaderRenderer`, as the menu's header carries it. */
    private fun header(name: String, email: String?, photo: String?): JsonObject = buildJsonObject {
        putJsonObject("accountName") { putJsonArray("runs") { add(text(name)) } }
        if (email != null) putJsonObject("email") { putJsonArray("runs") { add(text(email)) } }
        if (photo != null) {
            putJsonObject("accountPhoto") {
                putJsonArray("thumbnails") {
                    addJsonObject {
                        put("url", "$photo-small")
                        put("width", 88)
                    }
                    addJsonObject {
                        put("url", photo)
                        put("width", 176)
                    }
                }
            }
        }
    }

    /** One `accountItem`, as the menu's sections list the active channel. */
    private fun item(name: String, photo: String?): JsonObject = buildJsonObject {
        putJsonObject("accountName") { putJsonArray("runs") { add(text(name)) } }
        if (photo != null) {
            putJsonObject("accountPhoto") {
                putJsonArray("thumbnails") { addJsonObject { put("url", photo) } }
            }
        }
    }

    /** The envelope both endpoints wrap the renderers in. */
    private fun menu(header: JsonObject, items: List<JsonObject> = emptyList()): JsonObject = buildJsonObject {
        putJsonArray("actions") {
            addJsonObject {
                putJsonObject("openPopupAction") {
                    putJsonObject("popup") {
                        putJsonObject("multiPageMenuRenderer") {
                            putJsonObject("header") { put("activeAccountHeaderRenderer", header) }
                            if (items.isNotEmpty()) {
                                putJsonArray("sections") {
                                    addJsonObject {
                                        putJsonObject("accountItemSectionRenderer") {
                                            putJsonArray("contents") {
                                                items.forEach { entry ->
                                                    addJsonObject { put("accountItem", entry) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun text(value: String): JsonObject = buildJsonObject { put("text", value) }
}
