package io.github.sherazi5110.cloudstream

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sync: metadata (TMDB key), the MDBList key and lists, and each profile's theme are shared; device settings aren't. */
class SyncSharedSettingsTest {
    private fun s(v: String) = JSONObject().put("s", v)

    @Test fun `shared settings go into the synced backup`() {
        val stores = JSONObject()
            .put("metadata", JSONObject().put("tmdb_key", s("abc")).put("language", s("en-US")))
            .put("app_settings", JSONObject().put("mdblist_key", s("k")).put("mdblist_links", s("https://mdblist.com/lists/a/b")).put("buffer_mb", s("64")))
            .put("profile_settings@kid", JSONObject().put("theme_mode", s("GLASS")).put("theme_accent", s("#ff0000")).put("theme_blur", s("false")).put("layout", s("tv")))
            .put("crash", JSONObject().put("x", s("y")))
        val c = BackupMerge.content(stores)
        assertEquals("abc", c.getJSONObject("metadata").getJSONObject("tmdb_key").getString("s"))
        val app = c.getJSONObject("app_settings")
        assertTrue(app.has("mdblist_key") && app.has("mdblist_links"))
        assertFalse(app.has("buffer_mb"))
        val theme = c.getJSONObject("profile_settings@kid")
        assertTrue(theme.has("theme_mode") && theme.has("theme_accent"))
        assertFalse(theme.has("theme_blur") || theme.has("layout"))
        assertFalse(c.has("crash"))
    }
}
