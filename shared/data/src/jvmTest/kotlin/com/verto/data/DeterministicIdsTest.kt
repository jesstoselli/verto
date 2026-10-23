package com.verto.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DeterministicIdsTest {

    private val guid = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-8[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")

    @Test
    fun occurrenceId_isStableAndAValidGuid() {
        val id = DeterministicIds.of("occurrence", "series-1", "2026-10-22")

        assertEquals(id, DeterministicIds.of("occurrence", "series-1", "2026-10-22"))
        assertNotEquals(id, DeterministicIds.of("occurrence", "series-1", "2026-10-29"))
        assertTrue(guid.matches(id), id)
    }

    @Test
    fun partBoundaries_matter() {
        assertNotEquals(DeterministicIds.of("ab", "c"), DeterministicIds.of("a", "bc"))
    }
}
