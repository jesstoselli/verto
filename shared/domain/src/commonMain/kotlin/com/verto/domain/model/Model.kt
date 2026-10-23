package com.verto.domain.model

import kotlinx.datetime.LocalDate
import kotlin.time.Instant

enum class InboxSource { Widget, Tile, Share, App }

enum class InboxState { Raw, Processed, Incubated, Discarded }

data class InboxItem(
    val id: String,
    val text: String,
    val createdAt: Instant,
    val source: InboxSource,
    val state: InboxState,
    /** When it last became raw: a restored item starts its incubation clock over. */
    val rawSince: Instant = createdAt,
)

data class Task(
    val id: String,
    val title: String,
    val notes: String?,
    val dueDate: LocalDate?,
    val doneAt: Instant?,
    val urgent: Boolean = false,
    val position: Int = 0,
)

data class Step(
    val id: String,
    val taskId: String,
    val order: Int,
    val title: String,
    val doneAt: Instant?,
)
