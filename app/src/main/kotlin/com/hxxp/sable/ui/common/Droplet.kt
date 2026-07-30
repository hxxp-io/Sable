package com.hxxp.sable.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.hxxp.sable.ui.theme.DROPLET_OUTLINE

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
 * A droplet filled with [tint] — the true, theme-independent colour of the option — and ringed in white.
 *
 * The white ring is the reason the fill can stay accurate. A droplet's fill depicts something the user
 * observed, so it must not be lightened to suit the background; but a near-black droplet on a near-black
 * surface would otherwise be invisible. The ring separates the mark from any dark surface, in every
 * palette and under Material You (where Sable does not choose the surface colour at all). On light
 * surfaces the ring recedes into the background and the dark fill carries the boundary instead — so
 * across the two regimes the mark always has an edge. `FlowSwatchContrastTest` asserts that pairing.
 *
 * White specifically, rather than a theme role: `colorScheme.outline` is a mid neutral with no guaranteed
 * relationship to the surfaces a chip uses (it measures ~2.94:1 against dark `secondaryContainer`, the
 * fill of a *selected* chip), and `LocalContentColor` flips to a dark colour in light mode, which is
 * exactly when the fill is already dark. Only a fixed light ring solves the dark-surface case.
 *
 * Decorative by design: `Canvas` contributes no semantics, and the caller always renders the option's
 * WORD alongside it, so a screen-reader user and a user who cannot distinguish the hues both get the full
 * meaning from text (WCAG 1.4.1 — colour is never a lone cue).
 */
@Composable
fun Droplet(tint: Color, modifier: Modifier = Modifier) {
    // requiredSize, not size: a chip's leading-icon slot imposes its own (square) constraints, and a
    // teardrop squashed to a square reads as a circle. requiredSize keeps the aspect ratio regardless.
    Canvas(modifier = modifier.requiredSize(width = DROPLET_WIDTH, height = DROPLET_HEIGHT)) {
        val path = dropletPath(size)
        drawPath(path = path, color = tint)
        // Stroke is centred on the path, so half its width sits inside the shape; the fill is drawn first
        // and the ring over it, giving a clean edge with no seam between the two.
        drawPath(path = path, color = DROPLET_OUTLINE, style = Stroke(width = DROPLET_STROKE.toPx()))
    }
}

// Droplet geometry — UI-rendering constants, NOT clinical values (guardrail #8). Sized to sit in a
// FilterChip's leading-icon slot (M3 reserves 18dp there) without forcing the chip taller.
private val DROPLET_WIDTH = 14.dp
private val DROPLET_HEIGHT = 18.dp
// 1.5dp rather than a 1dp hairline: this ring is load-bearing on dark surfaces, and a hairline is a weak
// edge at this size — but thick enough to start eating the fill it is meant to reveal.
private val DROPLET_STROKE = 1.5.dp
