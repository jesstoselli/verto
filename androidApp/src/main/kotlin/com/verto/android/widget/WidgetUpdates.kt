package com.verto.android.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.verto.data.repository.CategoryRepository
import com.verto.data.repository.TaskRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

/**
 * While the app process lives, any change to tasks, steps or categories (an edit, a sync, a reminder's
 * "Feito") redraws the widget. With the process gone, the widget's own update period covers the day turn.
 */
object WidgetUpdates {
    @OptIn(FlowPreview::class)
    fun start(context: Context, scope: CoroutineScope, tasks: TaskRepository, categories: CategoryRepository) {
        scope.launch {
            // The first emission redraws too: the day may have turned while the process was gone.
            combine(tasks.observeTasks(), tasks.observeAllSteps(), categories.observeCategories()) { _, _, _ -> }
                .debounce(500)
                .collect { runCatching { VertoWidget().updateAll(context) } }
        }
    }
}
