package com.verto.domain

import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days

class VertoSettingsTest {

    @Test
    fun defaultsMatchTheSpec() {
        val settings = VertoSettings()

        assertEquals(LocalTime(4, 0), settings.dayStartsAt)
        assertEquals(3.days, settings.incubationAfter)
        assertEquals(LocalTime(22, 0), settings.quietStart)
        assertEquals(LocalTime(8, 0), settings.quietEnd)
    }
}
