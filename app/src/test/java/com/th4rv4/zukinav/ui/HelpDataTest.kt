package com.th4rv4.zukinav.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpDataTest {
    @Test fun topicsCoverAllCategories() {
        assertTrue(HelpData.topics.size >= 30)
        HelpData.categories.drop(1).forEach { c ->
            assertTrue(c, HelpData.topics.any { it.category == c })
        }
    }
    @Test fun searchFindsChainAndFiltersCategory() {
        assertTrue(HelpData.search("chain", "All").isNotEmpty())
        assertTrue(HelpData.search("chain", "Failure").all { it.category == "Failure" })
        assertEquals(HelpData.topics.size, HelpData.search("", "All").size)
    }
    @Test fun everyTopicHasArtworkAndManualRef() {
        HelpData.topics.forEach {
            assertTrue(it.art.isNotBlank()); assertTrue(it.manual.isNotBlank())
            assertTrue(it.checks.isNotEmpty()); assertTrue(it.steps.isNotEmpty())
        }
    }
}
