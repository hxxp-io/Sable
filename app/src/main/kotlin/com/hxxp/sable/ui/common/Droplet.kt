package com.hxxp.sable.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * The teardrop [Path] for a given box [size]: apex at top-centre, a circular bulb of radius width/2 at
 * the bottom, and two cubic shoulders joining them. Pure geometry — no drawable asset, so it needs no
 * density-bucketed raster and scales cleanly at any size.
 *
 * Draw it in a box TALLER than it is wide (see [DROPLET_WIDTH]/[DROPLET_HEIGHT]) or the bulb fills the
 * box and it reads as a circle.
 *
 * Arc convention: Compose measures 0° along +x with +y pointing DOWN and a positive sweep going
 * clockwise, so `0° → 180°` traverses the BOTTOM half of the bulb — which is what closes the teardrop.
 * `DropletShapeTest` reads the rendered pixels to prove this stays a teardrop and stays point-up.
 */
internal fun dropletPath(size: Size): Path {
    val w = size.width
    val h = size.height
    val r = w / 2f          // bulb radius
    val cy = h - r          // bulb centre y
    return Path().apply {
        moveTo(r, 0f)                                           // apex, top-centre
        cubicTo(w * 0.60f, h * 0.20f, w, h * 0.40f, w, cy)      // right shoulder → bulb's right edge
        arcTo(                                                  // sweep through the BOTTOM of the bulb
            rect = Rect(left = 0f, top = cy - r, right = w, bottom = cy + r),
            startAngleDegrees = 0f,
            sweepAngleDegrees = 180f,
            forceMoveTo = false,
        )
        cubicTo(0f, h * 0.40f, w * 0.40f, h * 0.20f, r, 0f)     // left shoulder → back to the apex
        close()
    }
}

/**
 * A droplet filled with [tint] and stroked with the ambient content colour.
 *
 * The stroke is not decoration — it is the silhouette that keeps the mark perceivable when a fill sits
 * close to its backdrop (a pale pink on a light surface, a dark "black" on a dark one). It uses
 * [LocalContentColor], i.e. whatever the enclosing component considers its foreground: inside a selected
 * chip that is `onSecondaryContainer`, inside an unselected one `onSurfaceVariant`, inside the explainer
 * dialog `onSurfaceVariant`. Every one of those pairs is already gated at ≥4.5:1 by `ThemeContrastTest`,
 * so the outline is contrast-guaranteed by construction in all nine palettes.
 *
 * This deliberately does NOT use `colorScheme.outline`, which was the first choice: `outline` is a fixed
 * neutral with no guaranteed relationship to `secondaryContainer`, and measures ~2.94:1 against it in
 * dark mode — i.e. it would have failed exactly on a selected chip, the one place the fill is also
 * closest to its backdrop.
 *
 * Decorative by design: `Canvas` contributes no semantics, and the caller always renders the option's
 * WORD alongside it, so a screen-reader user and a user who cannot distinguish the hues both get the full
 * meaning from text (WCAG 1.4.1 — colour is never a lone cue).
 */
@Composable
fun Droplet(tint: Color, modifier: Modifier = Modifier) {
    val stroke = LocalContentColor.current
    // requiredSize, not size: a chip's leading-icon slot imposes its own (square) constraints, and a
    // teardrop squashed to a square reads as a circle. requiredSize keeps the aspect ratio regardless.
    Canvas(modifier = modifier.requiredSize(width = DROPLET_WIDTH, height = DROPLET_HEIGHT)) {
        val path = dropletPath(size)
        drawPath(path = path, color = tint)
        drawPath(path = path, color = stroke, style = Stroke(width = DROPLET_STROKE.toPx()))
    }
}

// Droplet geometry — UI-rendering constants, NOT clinical values (guardrail #8). Sized to sit in a
// FilterChip's leading-icon slot (M3 reserves 18dp there) without forcing the chip taller.
private val DROPLET_WIDTH = 14.dp
private val DROPLET_HEIGHT = 18.dp
private val DROPLET_STROKE = 1.dp
