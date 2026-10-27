package com.verto.ui.tasks

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Something outside the app (the home-screen widget) asked the task list to open the sheet. */
sealed interface LaunchRequest {
    data object NewTask : LaunchRequest
    data class OpenTask(val taskId: String) : LaunchRequest
}

/**
 * Held until the task list takes it, so a request made before the list is on screen is not lost.
 * Process-wide on purpose: the activity posts it and the screen, wherever it is, consumes it.
 */
object LaunchRequests {
    private val pending = MutableStateFlow<LaunchRequest?>(null)
    val current: StateFlow<LaunchRequest?> = pending.asStateFlow()

    fun post(request: LaunchRequest) {
        pending.value = request
    }

    /** Only the request that was seen is cleared, so a newer one posted meanwhile survives. */
    fun consume(request: LaunchRequest) = pending.update { if (it == request) null else it }
}
