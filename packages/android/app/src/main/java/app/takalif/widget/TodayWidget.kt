package app.takalif.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.takalif.MainActivity
import app.takalif.R
import app.takalif.core.Occurrence
import app.takalif.core.OccurrenceStatus
import app.takalif.core.Rule
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import app.takalif.ui.localizedContext

/**
 * Home-screen widget showing today's ledger at a glance. Tapping opens Today
 * (on the snapshot's date); the widget is refreshed on every ledger mutation.
 */
class TodayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val localized = localizedContext(context)
        val snapshot = runCatching {
            val repo = TakalifRepository(TakalifDatabase.get(context))
            repo.day()
        }.getOrNull()
        val model = snapshot?.let { snap ->
            buildTodayWidgetModel(snap.occurrences, snap.rules)
        }
        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val date = snapshot?.date
        val openIntent = Intent(context, MainActivity::class.java).apply {
            if (date != null) putExtra(MainActivity.EXTRA_DATE, date)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        provideContent {
            TodayWidgetContent(
                model = model,
                date = date,
                isNight = isNight,
                openIntent = openIntent,
            )
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

private val LightBackground = Color(0xFFF6FAF8)
private val LightSurface = Color(0xFFEAF0EC)
private val LightText = Color(0xFF171D1A)
private val LightMuted = Color(0xFF3F4944)
private val DarkBackground = Color(0xFF101513)
private val DarkSurface = Color(0xFF1A211D)
private val DarkText = Color(0xFFDFE4DF)
private val DarkMuted = Color(0xFFBFC9C3)
private val BrandGreen = Color(0xFF0E6B52)
private val BrandGreenLight = Color(0xFF6FCF97)

@Composable
private fun TodayWidgetContent(
    model: WidgetTodayModel?,
    date: String?,
    isNight: Boolean,
    openIntent: Intent,
) {
    val context = LocalContext.current
    val localized = localizedContext(context)
    val background = ColorProvider(if (isNight) DarkBackground else LightBackground)
    val surface = ColorProvider(if (isNight) DarkSurface else LightSurface)
    val text = ColorProvider(if (isNight) DarkText else LightText)
    val muted = ColorProvider(if (isNight) DarkMuted else LightMuted)
    val accent = ColorProvider(if (isNight) BrandGreenLight else BrandGreen)

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(background)
            .cornerRadius(16.dp)
            .padding(12.dp)
            .clickable(actionStartActivity(openIntent)),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = localized.getString(R.string.widget_title),
                style = TextStyle(color = accent, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.defaultWeight(),
            )
            if (model != null && model.total > 0) {
                Text(
                    text = "${model.done}/${model.total}",
                    style = TextStyle(color = muted),
                )
            }
        }
        Spacer(GlanceModifier.padding(top = 6.dp))
        when {
            model == null -> Text(
                text = localized.getString(R.string.widget_loading),
                style = TextStyle(color = muted),
            )
            model.rows.isEmpty() -> Text(
                text = localized.getString(R.string.widget_nothing_due),
                style = TextStyle(color = muted),
            )
            else -> {
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    model.rows.forEach { row ->
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = statusGlyph(row.status),
                                style = TextStyle(
                                    color = if (row.status == OccurrenceStatus.DONE) accent else muted,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                            Spacer(GlanceModifier.width(6.dp))
                            Text(
                                text = row.title,
                                style = TextStyle(color = text),
                                maxLines = 1,
                                modifier = GlanceModifier.defaultWeight(),
                            )
                            row.dueTime?.let { time ->
                                Text(
                                    text = time,
                                    style = TextStyle(color = muted),
                                )
                            }
                        }
                    }
                    if (model.overflow > 0) {
                        Text(
                            text = localized.getString(R.string.widget_more, model.overflow),
                            style = TextStyle(color = muted),
                        )
                    }
                }
            }
        }
    }
}

private fun statusGlyph(status: OccurrenceStatus): String = when (status) {
    OccurrenceStatus.DONE -> "✓"
    OccurrenceStatus.MISSED -> "✕"
    OccurrenceStatus.SKIPPED -> "–"
    OccurrenceStatus.PENDING -> "○"
}
