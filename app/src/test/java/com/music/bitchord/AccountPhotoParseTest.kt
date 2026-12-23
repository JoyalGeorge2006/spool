package com.music.bitchord

import com.music.bitchord.data.innertube.InnertubeParser
import kotlinx.serialization.json.Json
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
 */
class AccountPhotoParseTest {

    private fun parse(json: String) =
        InnertubeParser.parseAccount(Json.parseToJsonElement(json))

    @Test
    fun `the header's own photo is used`() {
        val account = parse(HEADER_WITH_PHOTO)
        assertEquals("Ada Lovelace", account?.name)
        assertEquals("ada@example.com", account?.email)
        assertEquals("https://yt3.ggpht.com/header", account?.thumbnailUrl)
    }

    @Test
    fun `a header without a photo takes the active channel's`() {
        val account = parse(HEADER_WITHOUT_PHOTO_ITEM_WITH)
        assertEquals("Ada Lovelace", account?.name)
        assertEquals("https://yt3.ggpht.com/item", account?.thumbnailUrl)
    }

    @Test
    fun `no photo anywhere is no photo`() {
        val account = parse(HEADER_WITHOUT_PHOTO_AND_ITEM_WITHOUT)
        assertEquals("Ada Lovelace", account?.name)
        assertNull(account?.thumbnailUrl)
    }

    @Test
    fun `a name given as simple text still parses`() {
        val account = parse(HEADER_SIMPLE_TEXT_NAME)
        assertEquals("Ada Lovelace", account?.name)
    }

    private companion object {
        const val HEADER_WITH_PHOTO = """
        {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":
          {"activeAccountHeaderRenderer":{
            "accountName":{"runs":[{"text":"Ada Lovelace"}]},
            "email":{"runs":[{"text":"ada@example.com"}]},
            "accountPhoto":{"thumbnails":[
              {"url":"https://yt3.ggpht.com/header-small","width":88},
              {"url":"https://yt3.ggpht.com/header","width":176}]}}}}}}}]}
        """

        const val HEADER_WITHOUT_PHOTO_ITEM_WITH = """
        {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{
          "header":{"activeAccountHeaderRenderer":{
            "accountName":{"runs":[{"text":"Ada Lovelace"}]},
            "email":{"runs":[{"text":"ada@example.com"}]}}},
          "sections":[{"accountItemSectionRenderer":{"contents":[{"accountItem":{
            "accountName":{"runs":[{"text":"Ada Lovelace"}]},
            "channelHandle":{"runs":[{"text":"@ada"}]},
            "accountPhoto":{"thumbnails":[{"url":"https://yt3.ggpht.com/item"}]}}}}]}}}}}}]}
        """

        const val HEADER_WITHOUT_PHOTO_AND_ITEM_WITHOUT = """
        {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{
          "header":{"activeAccountHeaderRenderer":{
            "accountName":{"runs":[{"text":"Ada Lovelace"}]}}},
          "sections":[{"accountItemSectionRenderer":{"contents":[{"accountItem":{
            "accountName":{"runs":[{"text":"Ada Lovelace"}]}}}}]}}}}}]}
        """

        const val HEADER_SIMPLE_TEXT_NAME = """
        {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":
          {"activeAccountHeaderRenderer":{
            "accountName":{"simpleText":"Ada Lovelace"}}}}}}}]}
        """
    }
}
