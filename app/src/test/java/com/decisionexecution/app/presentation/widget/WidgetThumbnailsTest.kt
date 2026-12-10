package com.decisionexecution.app.presentation.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import com.decisionexecution.app.domain.model.ThemePalette
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.roundToInt

/**
 * Draws every widget with its sample data, the same way a launcher would. Normally it only checks
 * they all build; with -PwidgetAssets=true it saves them as the picker thumbnails Android 14 and
 * older show (newer versions draw the live preview instead).
 */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "xxhdpi")
class WidgetThumbnailsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val out = File("src/main/res/drawable-nodpi")

    private class Thumb(val name: String, val size: DpSize, val content: @Composable (Context) -> Unit)

    private val thumbs = listOf(
        Thumb("widget_preview_best_task", DpSize(250.dp, 160.dp)) { BestTaskContent(it, WidgetSamples.bestTask) },
        Thumb("widget_preview_focus_timer", DpSize(170.dp, 170.dp)) { TimerContent(it, WidgetSamples.timer) },
        Thumb("widget_preview_today", DpSize(250.dp, 160.dp)) { TodayContent(it, WidgetSamples.today) },
        Thumb("widget_preview_top_tasks", DpSize(250.dp, 250.dp)) { TopTasksContent(it, WidgetSamples.topTasks) },
        Thumb("widget_preview_habits", DpSize(170.dp, 170.dp)) { HabitsContent(it, WidgetSamples.habits) },
        Thumb("widget_preview_mood", DpSize(170.dp, 170.dp)) { MoodContent(it, WidgetSamples.MOOD) },
        Thumb("widget_preview_capture", DpSize(170.dp, 170.dp)) { CaptureContent(it, WidgetSamples.INBOX) },
        Thumb("widget_preview_level", DpSize(170.dp, 170.dp)) { LevelContent(it, WidgetSamples.level) }
    )

    @Test
    fun everyWidgetDrawsItsSample() = runBlocking {
        val write = System.getProperty("widgetAssets") == "true"
        if (write) out.mkdirs()
        thumbs.forEach { thumb ->
            val bitmap = render(thumb)
            // Something was drawn, not an empty frame
            assertTrue(thumb.name, (0 until bitmap.width step 8).any { x -> (0 until bitmap.height step 8).any { y -> bitmap.getPixel(x, y) != 0 } })
            File("build/screenshots").mkdirs()
            File("build/screenshots/${thumb.name}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (write) File(out, "${thumb.name}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private suspend fun render(thumb: Thumb): Bitmap {
        val result = GlanceRemoteViews().compose(context, thumb.size) {
            VeltoWidgetTheme(ThemePalette.HOT_PINK) { thumb.content(context) }
        }
        val density = context.resources.displayMetrics.density
        val width = (thumb.size.width.value * density).roundToInt()
        val height = (thumb.size.height.value * density).roundToInt()
        val parent = FrameLayout(context)
        val view = result.remoteViews.apply(context, parent)
        parent.addView(view, FrameLayout.LayoutParams(width, height))
        parent.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, width, height)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { parent.draw(Canvas(it)) }
    }
}
