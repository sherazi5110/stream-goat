package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Test

/** MDBList: a list's link becomes its JSON address; both the public lists' and the API's item formats are read. */
class MdbListTest {
    @Test fun `a list's link`() {
        assertEquals("https://mdblist.com/lists/garycrawfordgc/latest-tv-shows/json",
            MdbList.publicJson("https://mdblist.com/lists/garycrawfordgc/latest-tv-shows"))
        assertEquals("https://mdblist.com/lists/a/b/json", MdbList.publicJson("mdblist.com/lists/a/b?sort=rank"))
        assertEquals(null, MdbList.publicJson("https://example.com/x"))
    }

    @Test fun `public list items and API items`() {
        val public = MdbList.parseItems("""[{"id":1,"rank":1,"title":"Dune","imdb_id":"tt1160419","mediatype":"movie","release_year":2021},
            {"title":"Shogun","imdb_id":"tt2788316","mediatype":"show","release_year":2024},{"title":"no id"}]""")
        assertEquals(listOf("tt1160419", "tt2788316"), public.map { it.imdb })
        assertEquals(listOf(false, true), public.map { it.series })
        val api = MdbList.parseItems("""{"movies":[{"title":"Dune","imdb_id":"tt1160419","mediatype":"movie"}],"shows":[{"title":"Shogun","ids":{"imdb":"tt2788316"},"mediatype":"show"}]}""")
        assertEquals(listOf("tt1160419", "tt2788316"), api.map { it.imdb })
    }

    @Test fun `lists to browse`() {
        val l = MdbList.parseLists("""[{"id":1,"name":"Latest TV Shows","slug":"latest-tv-shows","user_name":"garycrawfordgc","items":120,"likes":900},{"name":"no user","slug":"x"}]""")
        assertEquals(1, l.size)
        assertEquals("https://mdblist.com/lists/garycrawfordgc/latest-tv-shows", l[0].link)
        assertEquals(120, l[0].items)
    }
}
