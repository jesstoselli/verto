package com.verto.android.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.verto.android.MainActivity
import com.verto.android.R
import com.verto.data.widget.TodayDigest
import com.verto.data.widget.TodayDigestSource
import com.verto.data.widget.TodayRow
import com.verto.ui.theme.BettaInk
import com.verto.ui.theme.BettaMist
import com.verto.ui.theme.BettaViolet
import com.verto.ui.theme.UrgentCoral
import com.verto.ui.theme.UrgentCoralLight
import com.verto.ui.theme.swatch
import com.verto.ui.tasks.dayHeader
import org.koin.core.context.GlobalContext

/** Today's pending tasks on the home screen, overdue ones first, in the list's order and colours. */
class VertoWidget : GlanceAppWidget() {

    // Collected, not read once: Glance keeps a session alive across updates and taps, and a snapshot
    // would keep drawing tasks that were already finished.
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val source = GlobalContext.get().get<TodayDigestSource>()
        val first = source.current()
        provideContent {
            val digest by source.observe().collectAsState(initial = first)
            Content(context, digest)
        }
    }
}

// The app's own light and dark values (Theme.kt), so the widget reads as Verto on either wallpaper.
private val Surface = ColorProvider(day = Color(0xFFF8F6FC), night = Color(0xFF11111F))
private val OnSurface = ColorProvider(day = BettaInk, night = BettaMist)
private val OnSurfaceVariant = ColorProvider(day = Color(0xFF575167), night = Color(0xFFC9C5D8))
private val Primary = ColorProvider(day = Color(0xFF5B46B1), night = BettaViolet)
private val Coral = ColorProvider(day = UrgentCoralLight, night = UrgentCoral)
private val Neutral = ColorProvider(day = Color(0xFF7A7389), night = Color(0xFF8E8A9E))

@Composable
private fun Content(context: Context, digest: TodayDigest) {
    Column(
        GlanceModifier.fillMaxSize().background(Surface).cornerRadius(16.dp).padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Hoje", style = TextStyle(color = OnSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.width(6.dp))
            Text(
                dayHeader(digest.date, digest.date).detail,
                style = TextStyle(color = OnSurfaceVariant, fontSize = 13.sp),
                modifier = GlanceModifier.defaultWeight(),
            )
            Box(
                GlanceModifier
                    .size(36.dp)
                    .cornerRadius(8.dp)
                    .background(Primary)
                    .clickable(actionStartActivity(WidgetIntents.newTask(context)))
                    .semantics { contentDescription = "Nova tarefa" },
                contentAlignment = Alignment.Center,
            ) {
                Text("+", style = TextStyle(color = Surface, fontSize = 20.sp, fontWeight = FontWeight.Bold))
            }
        }
        Spacer(GlanceModifier.height(6.dp))
        if (digest.rows.isEmpty()) {
            Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Image(
                    ImageProvider(R.drawable.widget_betta),
                    contentDescription = null,
                    modifier = GlanceModifier.size(36.dp),
                    colorFilter = ColorFilter.tint(OnSurfaceVariant),
                )
                Text("Nada pra hoje.", style = TextStyle(color = OnSurfaceVariant, fontSize = 14.sp))
            }
        } else {
            LazyColumn(GlanceModifier.fillMaxSize()) {
                items(digest.rows, itemId = { it.id.hashCode().toLong() }) { row -> TaskRow(context, row) }
            }
        }
    }
}

@Composable
private fun TaskRow(context: Context, row: TodayRow) {
    val stripe: ColorProvider = row.color?.let { ColorProvider(day = it.swatch(false), night = it.swatch(true)) } ?: Neutral
    Row(GlanceModifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.width(4.dp).fillMaxHeight().padding(vertical = 8.dp)) {
            Box(GlanceModifier.fillMaxSize().cornerRadius(2.dp).background(stripe)) {}
        }
        Row(
            GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 10.dp).clickable(actionStartActivity(WidgetIntents.openTask(context, row.id))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                row.title,
                maxLines = 1,
                style = TextStyle(color = if (row.overdue) Coral else OnSurface, fontSize = 15.sp),
                modifier = GlanceModifier.defaultWeight(),
            )
            if (row.urgent) {
                Text(
                    "URGENTE",
                    style = TextStyle(color = Coral, fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    modifier = GlanceModifier.padding(start = 6.dp),
                )
            }
        }
        Box(
            GlanceModifier
                .size(44.dp)
                .clickable(actionRunCallback<CompleteTaskAction>(actionParametersOf(CompleteTaskAction.TaskKey to row.id)))
                .semantics { contentDescription = "Concluir ${row.title}" },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                ImageProvider(R.drawable.widget_circle),
                contentDescription = null,
                modifier = GlanceModifier.size(22.dp),
                colorFilter = ColorFilter.tint(OnSurfaceVariant),
            )
        }
    }
}

/** What the widget asks MainActivity to open; the activity hands it to the task list. */
object WidgetIntents {
    const val EXTRA_NEW_TASK = "com.verto.android.widget.NEW_TASK"
    const val EXTRA_OPEN_TASK = "com.verto.android.widget.OPEN_TASK"

    // Brings the running app forward instead of recreating it, so nothing open there is thrown away;
    // MainActivity gets the request in onNewIntent.
    private fun base(context: Context) = Intent(context, MainActivity::class.java)
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun newTask(context: Context): Intent = base(context).putExtra(EXTRA_NEW_TASK, true)

    // Distinct data per task, or Android would reuse one PendingIntent for every row.
    fun openTask(context: Context, taskId: String): Intent =
        base(context).setData(android.net.Uri.parse("verto://task/$taskId")).putExtra(EXTRA_OPEN_TASK, taskId)
}
