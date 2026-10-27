package com.verto.android.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.verto.android.reminders.AlarmReminderScheduler
import com.verto.android.reminders.ReminderNotifications
import com.verto.data.reminders.ReminderActions
import org.koin.core.context.GlobalContext

/** The widget's done circle: the same as "Feito" on a reminder, with the app closed or not. */
class CompleteTaskAction : ActionCallback {

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val taskId = parameters[TaskKey] ?: return
        val koin = GlobalContext.get()
        koin.get<ReminderActions>().onDone(taskId)
        ReminderNotifications.cancelTask(context, taskId)
        koin.get<AlarmReminderScheduler>().rescheduleNow()
        VertoWidget().updateAll(context)
    }

    companion object {
        val TaskKey = ActionParameters.Key<String>("taskId")
    }
}
