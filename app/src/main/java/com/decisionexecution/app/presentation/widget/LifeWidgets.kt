package com.decisionexecution.app.presentation.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.SizeMode
import androidx.glance.layout.size
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/**
 * Today's habits with checkboxes; ticking one checks it in without opening the app.
 */
class HabitsWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val rows = runCatching {
            val today = LocalDate.now()
            habitWidgetRows(context.widgetEntryPoint().habitRepository().getHabits(today).first(), today)
        }.getOrElse { emptyList() }
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { HabitsContent(context, rows) } }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { HabitsContent(context, WidgetSamples.habits) } }
    }
}

/**
 * Five faces; tapping one logs today's mood. Keeps today's energy if it was already logged.
 */
class MoodWidget : GlanceAppWidget() {

    // The faces are sized to the widget's real width
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val today = runCatching { context.widgetEntryPoint().moodRepository().getEntry(LocalDate.now()).first() }.getOrNull()
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { MoodContent(context, today?.mood) } }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { MoodContent(context, WidgetSamples.MOOD) } }
    }
}

/**
 * One big button into the inbox capture field, with how much is waiting to be sorted.
 */
class CaptureWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val count = runCatching { context.widgetEntryPoint().inboxRepository().getItems().first().size }.getOrElse { 0 }
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { CaptureContent(context, count) } }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { CaptureContent(context, WidgetSamples.INBOX) } }
    }
}

/**
 * Current level, its title and an XP bar towards the next.
 */
class LevelWidget : GlanceAppWidget() {

    // The XP bar is measured against the widget's real width
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val level = runCatching { context.widgetEntryPoint().getProgressUseCase()().first().level }.getOrNull()
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { LevelContent(context, level) } }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { LevelContent(context, WidgetSamples.level) } }
    }
}

class HabitsWidgetReceiver : RefreshedWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitsWidget()
}

class MoodWidgetReceiver : RefreshedWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MoodWidget()
}

class CaptureWidgetReceiver : RefreshedWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CaptureWidget()
}

class LevelWidgetReceiver : RefreshedWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LevelWidget()
}
