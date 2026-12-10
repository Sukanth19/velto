package com.decisionexecution.app.presentation.widget

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.background
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.color.ColorProviders
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.decisionexecution.app.R
import com.decisionexecution.app.domain.model.ThemePalette
import com.decisionexecution.app.domain.model.UserPreferences
import com.decisionexecution.app.presentation.theme.paletteColorScheme
import kotlinx.coroutines.flow.first

/**
 * The colours a widget is drawn in: the wallpaper's on Android 12+ when that's the user's choice,
 * otherwise Velto's own palette, light or dark with the system.
 */
fun widgetColors(palette: ThemePalette): ColorProviders? {
    if (palette == ThemePalette.WALLPAPER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return null
    // Before Android 12 there are no wallpaper colours, so the default palette stands in
    val own = if (palette == ThemePalette.WALLPAPER) ThemePalette.HOT_PINK else palette
    return ColorProviders(
        light = paletteColorScheme(own, dark = false, pureBlack = false),
        dark = paletteColorScheme(own, dark = true, pureBlack = false)
    )
}

/** The palette chosen in Settings, or the default when it can't be read */
internal suspend fun Context.widgetPalette(): ThemePalette =
    runCatching { widgetEntryPoint().preferencesRepository().getPreferences().first().themePalette }
        .getOrElse { UserPreferences().themePalette }

@Composable
fun VeltoWidgetTheme(palette: ThemePalette, content: @Composable () -> Unit) {
    val colors = widgetColors(palette)
    if (colors == null) GlanceTheme(content = content) else GlanceTheme(colors = colors, content = content)
}

/**
 * The card every widget sits on: the launcher's widget radius, generous padding, and a tap that
 * goes to [action] unless something inside handles it first. [highlighted] uses the primary
 * container colour, for a widget that's showing something live.
 */
@Composable
fun WidgetCard(
    action: Action?,
    modifier: GlanceModifier = GlanceModifier,
    highlighted: Boolean = false,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val base = GlanceModifier
        .fillMaxSize()
        .rounded(if (highlighted) GlanceTheme.colors.primaryContainer else GlanceTheme.colors.widgetBackground, WidgetShape.CARD)
    Column(
        modifier = (if (action != null) base.clickable(action) else base).padding(padding).then(modifier),
        content = content
    )
}

/**
 * An icon on one of the app's expressive shapes (cookie, flower, sunburst), tinted to the theme:
 * the widgets' version of the shapes used across the app.
 */
@Composable
fun ShapeBadge(
    icon: Int,
    size: Dp,
    shape: Int = R.drawable.widget_shape_cookie,
    container: ColorProvider = GlanceTheme.colors.primaryContainer,
    content: ColorProvider = GlanceTheme.colors.onPrimaryContainer,
    iconScale: Float = 0.5f
) {
    Box(GlanceModifier.size(size), contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(shape),
            contentDescription = null,
            modifier = GlanceModifier.size(size),
            colorFilter = ColorFilter.tint(container)
        )
        Image(
            ImageProvider(icon),
            contentDescription = null,
            modifier = GlanceModifier.size(size * iconScale),
            colorFilter = ColorFilter.tint(content)
        )
    }
}

/** A short label in caps over a widget's content, with an optional icon before it */
@Composable
fun WidgetLabel(text: String, icon: Int? = null, color: ColorProvider = GlanceTheme.colors.primary) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Image(ImageProvider(icon), contentDescription = null, modifier = GlanceModifier.size(14.dp), colorFilter = ColorFilter.tint(color))
            Spacer(GlanceModifier.width(4.dp))
        }
        Text(text.uppercase(), maxLines = 1, style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold))
    }
}

/** A rounded chip with an icon and a few words, for stats like a streak */
@Composable
fun WidgetPill(
    text: String,
    icon: Int?,
    container: ColorProvider = GlanceTheme.colors.secondaryContainer,
    content: ColorProvider = GlanceTheme.colors.onSecondaryContainer,
    modifier: GlanceModifier = GlanceModifier
) {
    Row(
        modifier.rounded(container, WidgetShape.PILL).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Image(ImageProvider(icon), contentDescription = null, modifier = GlanceModifier.size(14.dp), colorFilter = ColorFilter.tint(content))
            Spacer(GlanceModifier.width(4.dp))
        }
        Text(text, maxLines = 1, style = TextStyle(color = content, fontSize = 12.sp, fontWeight = FontWeight.Medium))
    }
}

/** A filled, fully rounded button: the one main thing a widget offers */
@Composable
fun WidgetButton(text: String, icon: Int?, action: Action, modifier: GlanceModifier = GlanceModifier, fontSize: TextUnit = 14.sp) {
    Row(
        modifier
            .rounded(GlanceTheme.colors.primary, WidgetShape.PILL)
            .clickable(action)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (icon != null) {
            Image(ImageProvider(icon), contentDescription = null, modifier = GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary))
            Spacer(GlanceModifier.width(6.dp))
        }
        Text(text, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onPrimary, fontSize = fontSize, fontWeight = FontWeight.Bold))
    }
}

/** A thick rounded progress bar, drawn from two boxes so it looks the same on every launcher */
@Composable
fun WidgetBar(progress: Float, color: ColorProvider, track: ColorProvider, width: Dp, height: Dp = 10.dp) {
    Box(GlanceModifier.width(width).height(height).rounded(track, WidgetShape.PILL)) {
        val filled = (width * progress.coerceIn(0f, 1f)).coerceAtLeast(if (progress > 0f) height else 0.dp)
        if (filled > 0.dp) Box(GlanceModifier.width(filled).height(height).rounded(color, WidgetShape.PILL)) {}
    }
}

@Composable
fun VSpace(height: Dp) = Spacer(GlanceModifier.height(height))

/**
 * A round tick button like the task list's: an empty ring, or filled in with a tick when done.
 * Tapping runs [action]; [description] is what screen readers say.
 */
@Composable
fun TickCircle(done: Boolean, action: Action, description: String, color: ColorProvider = GlanceTheme.colors.primary, size: Dp = 24.dp) {
    Box(
        GlanceModifier
            .size(size + 16.dp)
            .clickable(action)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        if (done) {
            Box(GlanceModifier.size(size).rounded(color, WidgetShape.CIRCLE), contentAlignment = Alignment.Center) {
                Image(ImageProvider(R.drawable.ic_widget_tick), contentDescription = null, modifier = GlanceModifier.size(size * 0.75f), colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary))
            }
        } else {
            Image(ImageProvider(R.drawable.widget_ring), contentDescription = null, modifier = GlanceModifier.size(size), colorFilter = ColorFilter.tint(color))
        }
    }
}

/** The rounded fills widgets use, as tinted drawables so their corners show on every Android version */
enum class WidgetShape(val drawable: Int) {
    CARD(R.drawable.widget_bg_card),
    ROW(R.drawable.widget_bg_row),
    PILL(R.drawable.widget_bg_pill),
    CIRCLE(R.drawable.widget_bg_circle)
}

fun GlanceModifier.rounded(color: ColorProvider, shape: WidgetShape): GlanceModifier =
    background(ImageProvider(shape.drawable), colorFilter = ColorFilter.tint(color))

/** Matches system_app_widget_background_radius, so widgets sit right next to others */
val WIDGET_RADIUS = 24.dp
