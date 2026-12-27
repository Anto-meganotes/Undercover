package com.meganotes.undercover.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordRepositoryTest {
    @Test
    fun repositoryContainsTwelveCompleteThemes() {
        assertEquals(12, WordRepository.themes.size)
        assertEquals(240, WordRepository.totalPairs)
        assertEquals(12, WordRepository.themes.map { it.id }.distinct().size)

        WordRepository.themes.forEach { theme ->
            assertEquals(theme.name, 20, theme.pairs.size)
            assertTrue(theme.name, theme.emoji.isNotBlank())
            assertEquals(
                theme.name,
                theme.pairs.size,
                theme.pairs.map { it.civilian.lowercase() }.distinct().size
            )
            assertEquals(
                theme.name,
                theme.pairs.size,
                theme.pairs.map { it.undercover.lowercase() }.distinct().size
            )
            theme.pairs.forEach { pair ->
                assertTrue(theme.name, pair.civilian.isNotBlank())
                assertTrue(theme.name, pair.undercover.isNotBlank())
                assertTrue(theme.name, !pair.civilian.equals(pair.undercover, ignoreCase = true))
            }
        }
    }
}
