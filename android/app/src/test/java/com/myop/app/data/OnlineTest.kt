package com.myop.app.data

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class OnlineTest {
    @Test
    fun cleansTitles() {
        assertEquals("Song", Online.cleanTitle("Song (Official Video) [HD]"))
        assertEquals("Song (feat. X)", Online.cleanTitle("Song (feat. X) (Clip officiel)"))
        assertEquals("Song (Live)", Online.cleanTitle("Song (Live)"))
    }

    @Test
    fun splitsArtist() {
        val f = Online.found(
            JSONObject("""{"id":"abc","title":"Daft Punk - One More Time (Official Video)","channel":"Daft Punk","duration":320.0}"""),
            "youtube",
        )!!
        assertEquals(listOf("Daft Punk", "One More Time", "320000"), listOf(f.artist, f.title, f.durationMs.toString()))
        assertEquals("https://www.youtube.com/watch?v=abc", f.url)
        val g = Online.found(JSONObject("""{"id":"x","title":"Around the World","channel":"Daft Punk - Topic"}"""), "youtube")!!
        assertEquals("Daft Punk" to "Around the World", g.artist to g.title)
    }

    @Test
    fun matchesHostsStrictly() {
        assertTrue(LinkResolver.isHost("open.spotify.com", "spotify.com"))
        assertFalse(LinkResolver.isHost("notspotify.com", "spotify.com"))
        assertTrue(LinkResolver.storeHost("tidal.com", "tidal.com"))
        assertFalse(LinkResolver.storeHost("tidal.com.evil.x", "tidal.com"))
        assertTrue(LinkResolver.storeHost("music.amazon.fr", "music.amazon."))
        assertTrue(LinkResolver.storeHost("music.amazon.co.uk", "music.amazon."))
        assertFalse(LinkResolver.storeHost("music.amazon.evil.example", "music.amazon."))
    }

    @Test
    fun cleansInput() {
        assertEquals("https://youtu.be/abc", LinkResolver.clean("regarde <https://youtu.be/abc> !"))
        assertEquals("https://open.spotify.com/track/x", LinkResolver.clean("open.spotify.com/track/x merci"))
        assertEquals("daft punk", LinkResolver.clean("  daft punk "))
        assertEquals("deezer.com", LinkResolver.domain("https://www.Deezer.com/track/1?x"))
    }

    private fun online() = runCatching { java.net.InetAddress.getByName("api.deezer.com") }.isSuccess

    @Test
    fun resolvesDeezerAndSpotify() = runBlocking {
        assumeTrue(online())
        val deezer = LinkResolver.resolve("https://www.deezer.com/track/3135556")
        assertTrue(deezer.toString(), (deezer.single() as Query.Search).text.contains("Harder", ignoreCase = true))
        val album = LinkResolver.resolve("https://www.deezer.com/album/302127")
        assertTrue(album.size > 5)
        val spotify = LinkResolver.resolve("https://open.spotify.com/track/0DiWol3AO6WpXZgp0goxAV")
        assertTrue(spotify.toString(), (spotify.single() as Query.Search).text.contains("One More Time", ignoreCase = true))
        val link = LinkResolver.resolve("https://www.youtube.com/watch?v=FGBhQbmPwH8")
        assertEquals(Query.Link("https://www.youtube.com/watch?v=FGBhQbmPwH8"), link.single())
        assertEquals(Query.Search("daft punk"), LinkResolver.resolve("daft punk").single())
    }
}
