package com.verto.domain

import com.verto.domain.model.Step
import com.verto.domain.model.Task
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.time.Instant

val SaoPaulo: TimeZone = TimeZone.of("America/Sao_Paulo")
val FourAm = LocalTime(4, 0)

/** Thursday. */
val Oct15 = LocalDate(2026, 10, 15)

fun at(day: Int, hour: Int, minute: Int = 0): Instant =
    LocalDateTime(2026, 10, day, hour, minute).toInstant(SaoPaulo)

fun taskStep(id: String, taskId: String, order: Int = 0, doneAt: Instant? = null) =
    Step(id, taskId, order, id, doneAt)

fun task(
    id: String,
    dueDate: LocalDate? = null,
    doneAt: Instant? = null,
    position: Int = 0,
    seriesId: String? = null,
    repeat: com.verto.domain.model.Repeat? = null,
) = Task(id, id, null, dueDate, doneAt, position = position, seriesId = seriesId, repeat = repeat)
