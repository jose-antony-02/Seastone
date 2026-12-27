package com.joseantony.seastone.ui.theme

import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlin.math.sqrt

/** Width of a pointed-top hexagon for each dp of its radius. */
val HEX_WIDTH = sqrt(3f)

/** True when the phone's text is so large that names no longer fit in stones. */
@Composable
fun largeText(): Boolean = LocalDensity.current.fontScale > 1.3f

/** A hexagon with a point at the top, filling its box. */
fun hexPath(size: Size, inset: Float = 0f): Path {
    val cx = size.width / 2
    val cy = size.height / 2
    val r = size.height / 2 - inset
    val half = r * HEX_WIDTH / 2
    return Path().apply {
        moveTo(cx, cy - r)
        lineTo(cx + half, cy - r / 2)
        lineTo(cx + half, cy + r / 2)
        lineTo(cx, cy + r)
        lineTo(cx - half, cy + r / 2)
        lineTo(cx - half, cy - r / 2)
        close()
    }
}

object HexShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Generic(hexPath(size))
}

/** The part [fraction] of a path, clockwise from the top. */
fun DrawScope.drawPart(path: Path, fraction: Float, color: Color, width: Float) {
    if (fraction <= 0f) return
    val measure = PathMeasure().apply { setPath(path, false) }
    val part = Path()
    measure.getSegment(0f, measure.length * fraction.coerceAtMost(1f), part, true)
    drawPath(part, color, style = Stroke(width))
}

/** A stone of radius [radius]. [edge] is how much of its dark edge has grown. */
@Composable
fun HexStone(
    radius: Dp,
    fill: Color,
    modifier: Modifier = Modifier,
    edge: Float = 0f,
    edgeColor: Color = Sea.Dark,
    outline: Color? = null,
    content: @Composable () -> Unit = {}
) {
    Box(
        modifier
            .size(radius * HEX_WIDTH, radius * 2)
            .drawBehind {
                drawPath(hexPath(size), fill)
                outline?.let { drawPath(hexPath(size, 1.dp.toPx()), it, style = Stroke(2.dp.toPx())) }
                // Less than this is only a stray mark.
                if (edge >= 0.03f) {
                    val inset = size.height / 2 * 6 / 66
                    drawPart(hexPath(size, inset), edge, edgeColor, size.height / 2 * 9 / 66)
                }
            },
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Stones in rows that nest into each other. Every child gets a stone's box. */
@Composable
fun Honeycomb(rows: List<Int>, radius: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier.fillMaxWidth()) { measurables, constraints ->
        val width = (radius * HEX_WIDTH).roundToPx()
        val height = (radius * 2).roundToPx()
        val gap = 8.dp.roundToPx()
        // Rows nest when one is odd and the next even. Otherwise the stones would
        // stand straight on top of each other, so the row goes fully below.
        val tops = rows.indices.runningFold(0) { top, row ->
            val nests = row + 1 < rows.size && (rows[row] - rows[row + 1]) % 2 != 0
            top + if (nests) height * 3 / 4 + gap else height + gap
        }
        val cells = measurables.map { it.measure(Constraints.fixed(width, height)) }
        val total = if (rows.isEmpty()) 0 else tops[rows.size - 1] + height
        layout(constraints.maxWidth, total) {
            var index = 0
            rows.forEachIndexed { row, count ->
                val rowWidth = count * width + (count - 1) * gap
                repeat(count) { column ->
                    cells.getOrNull(index++)
                        ?.place((constraints.maxWidth - rowWidth) / 2 + column * (width + gap), tops[row])
                }
            }
        }
    }
}

/** The logo: a cut stone seen from above. */
@Composable
fun StoneMark(size: Dp, plate: Boolean = true) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 100
        if (plate) drawRoundRect(
            Sea.Dark, cornerRadius = androidx.compose.ui.geometry.CornerRadius(24 * s)
        )
        fun face(color: Color, vararg points: Float) = drawPath(Path().apply {
            moveTo(points[0] * s, points[1] * s)
            for (i in 2 until points.size step 2) lineTo(points[i] * s, points[i + 1] * s)
            close()
        }, color)
        face(Sea.Lime, 50f, 16f, 79.4f, 33f, 79.4f, 67f, 50f, 84f, 20.6f, 67f, 20.6f, 33f)
        face(Color(0xFFE9FFA8), 50f, 50f, 50f, 16f, 20.6f, 33f)
        face(Color(0xFF8FB52B), 50f, 50f, 79.4f, 67f, 50f, 84f, 20.6f, 67f)
    }
}

/** A tick in a small stone: filled when on, an outline when off. */
@Composable
fun HexMark(on: Boolean, onDark: Boolean = false) {
    val stone = if (onDark) Sea.Lime else Sea.Dark
    val tick = if (onDark) Sea.Dark else Sea.Lime
    Canvas(Modifier.size(32.dp, 36.dp)) {
        val inset = 1.dp.toPx()
        if (on) {
            drawPath(hexPath(size, inset), stone)
            val path = Path().apply {
                moveTo(size.width * 0.28f, size.height * 0.50f)
                lineTo(size.width * 0.44f, size.height * 0.63f)
                lineTo(size.width * 0.72f, size.height * 0.36f)
            }
            drawPath(path, tick, style = Stroke(3.5.dp.toPx()))
        } else {
            drawPath(hexPath(size, inset), stone, style = Stroke(2.5.dp.toPx()))
        }
    }
}

@Composable
fun Label(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start
) = BasicText(text, modifier, style.copy(textAlign = align))

/**
 * Text that gets smaller instead of breaking inside a word. Words that are
 * joined with a no-break space, as in "12:15 AM", stay on one line together.
 * [box] places it; [modifier] belongs to the text itself.
 */
@Composable
fun FitText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    box: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    smallest: Float = 0.3f
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(box, propagateMinConstraints = true) {
        fun sized(scale: Float) = style.copy(
            textAlign = align,
            fontSize = style.fontSize * scale,
            lineHeight = if (style.lineHeight.isSpecified) style.lineHeight * scale else style.lineHeight
        )
        val words = text.split(' ', '\n')
        fun fits(scale: Float) = !constraints.hasBoundedWidth || words.all {
            measurer.measure(it, sized(scale), softWrap = false, maxLines = 1).size.width <= constraints.maxWidth
        }
        // Tried out step by step: large text sizes do not shrink in proportion.
        var scale = 1f
        while (scale > smallest && !fits(scale)) scale = (scale * 0.92f).coerceAtLeast(smallest)
        // A word too long even for the smallest size is cut short, not broken.
        val whole = fits(scale)
        BasicText(
            text, modifier, sized(scale), softWrap = whole, overflow = TextOverflow.Ellipsis,
            maxLines = if (whole) maxLines else 1
        )
    }
}

/** A big headline, announced to screen readers as one. */
@Composable
fun Headline(text: String, size: Int = 56, color: Color = Sea.Dark, modifier: Modifier = Modifier) =
    FitText(text.uppercase(), display(size, color), Modifier.semantics { heading() }, modifier)

/**
 * A full screen. It scrolls when the text is large, and a Spacer with weight
 * still pushes what follows to the bottom when there is room.
 */
@Composable
fun Screen(
    background: Color = Sea.Stone,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    SystemBars(light = background == Sea.Stone || background == Sea.Lime)
    BoxWithConstraints(
        Modifier.fillMaxSize().background(background).windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val sizing = if (scroll) {
            Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().heightIn(min = maxHeight)
        } else {
            Modifier.fillMaxSize()
        }
        Column(sizing.padding(horizontal = 24.dp, vertical = 16.dp), content = content)
    }
}

/** Dark icons on a light screen, light icons on a dark one. */
@Composable
private fun SystemBars(light: Boolean) {
    val view = LocalView.current
    val window = (view.context as? Activity)?.window ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}

/** The logo and name at the top of a screen, with room for links on the right. */
@Composable
fun Brand(color: Color = Sea.Dark, links: @Composable () -> Unit = {}) {
    // With very large text the links go on their own line, so no word is broken.
    val large = largeText()
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        StoneMark(36.dp)
        Spacer(Modifier.width(10.dp))
        FitText("Seastone", body(18, color, FontWeight.Bold), box = Modifier.weight(1f))
        if (!large) links()
    }
    if (large) Row(Modifier.fillMaxWidth()) { links() }
}

/** A word that can be tapped, big enough to hit. */
@Composable
fun Link(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Sea.Dark) {
    Box(
        modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) { FitText(text, body(16, color, FontWeight.Bold)) }
}

@Composable
fun BackLink(text: String, onClick: () -> Unit, color: Color = Sea.Dark) {
    Box(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Go back to $text", onClick = onClick),
        contentAlignment = Alignment.CenterStart
    ) { FitText("\u2190 $text", body(16, color, FontWeight.Bold)) }
}

@Composable
fun BigButton(
    text: String,
    fill: Color,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outline: Color? = null
) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(fill)
            .then(if (outline != null) Modifier.border(2.dp, outline) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        // An app's name can be on a button: a long word shrinks, it is not broken.
        FitText(text, body(17, color, FontWeight.Bold), align = TextAlign.Center)
    }
}

/** A light card holding one row. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().background(Sea.Light).heightIn(min = 68.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) { content() }
}

/** A row that is on or off. The whole row is the button. */
@Composable
fun CheckRow(
    title: String,
    note: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: Role = Role.Checkbox
) {
    Card(modifier.toggleable(checked, enabled = enabled, role = role, onValueChange = onChange)) {
        Column(Modifier.weight(1f)) {
            FitText(title, body(18, weight = FontWeight.Bold))
            if (note != null) Label(note, body(15))
        }
        Box(Modifier.clearAndSetSemantics { }) { HexMark(checked) }
    }
}
