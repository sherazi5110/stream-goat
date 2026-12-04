package io.github.sherazi5110.cloudstream

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tablet and TV both add to the library between syncs: after syncing, both have everything. */
class SyncMergeScenarioTest {
    private fun entry(url: String, t: Long) = JSONObject().put("apiName", "X").put("url", url).put("name", url).put("updatedAt", t)
    private fun store(history: List<JSONObject>, progress: Map<String, Long>) = JSONObject().put("library@p1", JSONObject()
        .put("history", JSONObject().put("s", JSONArray(history).toString()))
        .put("progress", JSONObject().put("s", JSONObject(progress as Map<*, *>).toString())))
    private fun urls(stores: JSONObject) = JSONArray(stores.getJSONObject("library@p1").getJSONObject("history").getString("s"))
        .let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("url") }.toSet() }
    private fun progress(stores: JSONObject) = JSONObject(stores.getJSONObject("library@p1").getJSONObject("progress").getString("s")).keys().asSequence().toSet()

    @Test fun `both devices keep what each added`() {
        val base = store(listOf(entry("old", 1)), mapOf("old" to 10))
        val tablet = store(listOf(entry("tabletNew", 5), entry("old", 1)), mapOf("old" to 10, "tabletNew" to 20))
        // The tablet syncs first: the shared file is the tablet's.
        val shared = BackupMerge.merge(base, tablet, base)
        val tv = store(listOf(entry("tvNew", 6), entry("old", 1)), mapOf("old" to 10, "tvNew" to 30))
        val tvMerged = BackupMerge.merge(base, tv, shared)
        assertEquals(setOf("old", "tabletNew", "tvNew"), urls(tvMerged))
        assertEquals(setOf("old", "tabletNew", "tvNew"), progress(tvMerged))
    }

    @Test fun `a device that never synced adds to the shared file, it doesn't replace it`() {
        val shared = store(listOf(entry("tabletNew", 5), entry("old", 1)), mapOf("old" to 10, "tabletNew" to 20))
        val tv = store(listOf(entry("tvOnly", 6)), mapOf("tvOnly" to 30))
        val merged = BackupMerge.merge(null, tv, shared)
        assertEquals(setOf("old", "tabletNew", "tvOnly"), urls(merged))
    }

    @Test fun `the same title changed on both keeps the newer one`() {
        val base = store(listOf(entry("a", 1)), emptyMap())
        val tablet = store(listOf(entry("a", 5)), emptyMap())
        val tv = store(listOf(entry("a", 3)), emptyMap())
        val merged = BackupMerge.merge(base, tv, tablet)
        val a = JSONArray(merged.getJSONObject("library@p1").getJSONObject("history").getString("s")).getJSONObject(0)
        assertEquals(5L, a.getLong("updatedAt"))
    }
}
