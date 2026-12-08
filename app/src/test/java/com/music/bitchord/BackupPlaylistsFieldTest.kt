package com.music.bitchord

import com.music.bitchord.data.stats.Backup
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupPlaylistsFieldTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun anOlderBackupWithoutPlaylistsStillReads() {
        val old = """{"app":"bitchord","version":1,"settings":{},"listening":[]}"""
        val file = json.decodeFromString(Backup.BackupFile.serializer(), old)
        assertNull(file.playlists)
    }

    @Test
    fun playlistsRoundTripAsText() {
        val file = Backup.BackupFile("bitchord", 1, settings = emptyMap(), listening = emptyList(), playlists = "[{\"id\":\"a\"}]")
        val back = json.decodeFromString(Backup.BackupFile.serializer(), json.encodeToString(Backup.BackupFile.serializer(), file))
        assertEquals("[{\"id\":\"a\"}]", back.playlists)
    }

    @Test
    fun unknownFutureKeysAreIgnored() {
        val future = """{"app":"bitchord","version":1,"settings":{},"listening":[],"pins":["x"]}"""
        assertEquals("bitchord", json.decodeFromString(Backup.BackupFile.serializer(), future).app)
    }
}
