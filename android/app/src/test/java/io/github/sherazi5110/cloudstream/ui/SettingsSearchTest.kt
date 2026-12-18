package io.github.sherazi5110.cloudstream.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    @Test fun findsSettingsBySectionAndName() {
        assertEquals(Section.METADATA, searchSettings("torbox").first().second)
        assertEquals(Section.PLAYER, searchSettings("subtitle size").first().second)
        assertTrue(searchSettings("Player").any { it.first == "Player" && it.second == Section.PLAYER })
        assertTrue(searchSettings("   ").isEmpty())
        assertTrue(searchSettings("zzqx").isEmpty())
    }
}
