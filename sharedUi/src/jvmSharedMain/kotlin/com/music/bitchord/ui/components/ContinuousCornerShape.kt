package com.music.bitchord.ui.components

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * A G3 corner: the curvature has no step in it anywhere, not at the join with
 * the straight edge and not in the middle of the corner.
 *
 * A plain [androidx.compose.foundation.shape.RoundedCornerShape] is G1 only: it
 * meets its edge with a jump in curvature, from nothing to all of it, which is
 * the hard shoulder a rounded rectangle shows beside a drawn squircle. Figma's
 * smoothing - the 60.7% construction this class used to build - matches
 * curvature at its joins but not the curvature's own rate of change, so it is
 * G2: the curvature steps in slope where its ramps meet its arc.
 *
 * Here each corner is two mirrored halves and no arc at all. A half leaves the
 * straight edge with curvature zero and its rate of change zero, ramps along a
 * profile that keeps that rate at zero at both ends, and reaches the corner's
 * bisector at exactly the corner's own curvature with the rate still zero. Its
 * mirror takes over from there. Curvature and its rate of change are therefore
 * continuous at the edge, at the bisector and at every point between, which is
 * G3 - and the curve has no circular stretch in it, so there is no radius whose
 * curvature could step.
 *
 * The profile is the smoothstep plus a bump that vanishes at both ends with its
 * slope, which lets the half be shorter than the smoothstep alone would need
 * (1.12 radii instead of 1.57) at the cost of a curvature 5.5% over the corner's
 * own mid-blend, which is not visible. The half is integrated numerically, 24
 * steps, and its end lands on the bisector by construction - see [G3_EDGE],
 * which was solved for exactly that.
 *
 * A capsule end - a radius that fills half the short side - is left as an exact
 * circle: there is no straight run for a blend to live in, and a semicircle is
 * already the tightest curve a corner of that size can be.
 *
 * A [CornerBasedShape], so the backdrop's lens and highlight shaders, which read
 * corner radii off one, take it as they would the plain shape.
 */
class ContinuousCornerShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
    /**
     * Kept for the call sites that named it. The curve no longer apportions
     * anything between ramps and an arc - it has no arc - so this only scales
     * how far the blend reaches in from the edge, 1 being the solved blend.
     */
    val smoothing: Float = GLASS_CORNER_SMOOTHING,
) : CornerBasedShape(topStart, topEnd, bottomEnd, bottomStart) {

    constructor(percent: Int, smoothing: Float = GLASS_CORNER_SMOOTHING) :
        this(CornerSize(percent), CornerSize(percent), CornerSize(percent), CornerSize(percent), smoothing)

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize,
    ): CornerBasedShape = ContinuousCornerShape(topStart, topEnd, bottomEnd, bottomStart, smoothing)

    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection,
    ): Outline {
        if (topStart + topEnd + bottomEnd + bottomStart == 0f) return Outline.Rectangle(size.toRect())
        val ltr = layoutDirection == LayoutDirection.Ltr
        val maxRadius = size.minDimension / 2f
        val topLeft = (if (ltr) topStart else topEnd).coerceAtMost(maxRadius)
        val topRight = (if (ltr) topEnd else topStart).coerceAtMost(maxRadius)
        val bottomRight = (if (ltr) bottomEnd else bottomStart).coerceAtMost(maxRadius)
        val bottomLeft = (if (ltr) bottomStart else bottomEnd).coerceAtMost(maxRadius)
        val w = size.width
        val h = size.height
        // A radius that fills the short side is a capsule end: an exact circle.
        val capsule = maxRadius
        val scale = smoothing.coerceIn(0.2f, 1f)

        val path = Path()
        // Clockwise from the top edge, each corner drawn from the edge running
        // into it ([inward] along that edge) to the edge leaving it ([outward]).
        path.moveTo(topLeft * edgeReach(scale), 0f)
        path.corner(
            corner = Offset(w, 0f), radius = topRight,
            inward = Offset(1f, 0f), outward = Offset(0f, 1f),
            capsuleRadius = capsule, scale = scale,
        )
        path.corner(
            corner = Offset(w, h), radius = bottomRight,
            inward = Offset(0f, 1f), outward = Offset(-1f, 0f),
            capsuleRadius = capsule, scale = scale,
        )
        path.corner(
            corner = Offset(0f, h), radius = bottomLeft,
            inward = Offset(-1f, 0f), outward = Offset(0f, -1f),
            capsuleRadius = capsule, scale = scale,
        )
        path.corner(
            corner = Offset.Zero, radius = topLeft,
            inward = Offset(0f, -1f), outward = Offset(1f, 0f),
            capsuleRadius = capsule, scale = scale,
        )
        path.close()
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ContinuousCornerShape) return false
        return topStart == other.topStart && topEnd == other.topEnd &&
            bottomEnd == other.bottomEnd && bottomStart == other.bottomStart &&
            smoothing == other.smoothing
    }

    override fun hashCode(): Int {
        var result = topStart.hashCode()
        result = 31 * result + topEnd.hashCode()
        result = 31 * result + bottomEnd.hashCode()
        result = 31 * result + bottomStart.hashCode()
        result = 31 * result + smoothing.hashCode()
        return result
    }

    override fun toString(): String =
        "ContinuousCornerShape(topStart = $topStart, topEnd = $topEnd, bottomEnd = " +
            "$bottomEnd, bottomStart = $bottomStart, smoothing = $smoothing)"
}

/**
 * The same corners as this shape, cut continuous — see [ContinuousCornerShape].
 * A [SquirclePillShape] is already as continuous as it is meant to be.
 */
fun CornerBasedShape.continuous(smoothing: Float = GLASS_CORNER_SMOOTHING): CornerBasedShape =
    when (this) {
        is ContinuousCornerShape, is SquirclePillShape -> this
        else -> ContinuousCornerShape(topStart, topEnd, bottomEnd, bottomStart, smoothing)
    }

/**
 * Kept as the name the three surfaces that were already continuous pass in. The
 * G3 corner does not use it as a share of anything; see the class docs.
 */
const val GLASS_CORNER_SMOOTHING = 0.607f

/** How far over the corner's own curvature the blend rises mid-way, at most. */
private const val G3_BUMP = 6.0f

/** Mean of the curvature profile over the half: the smoothstep's half, plus the bump's share. */
private const val G3_MEAN = 0.5f + G3_BUMP / 30f

/**
 * Path length of one half of a corner, in radii. The half turns exactly 45°, so
 * it is a quarter turn divided by the profile's mean curvature.
 */
private const val G3_HALF_LENGTH = (Math.PI / 4.0).toFloat() / G3_MEAN

/**
 * Where the blend leaves the straight edge, in radii, measured from the corner.
 * Solved so the half lands exactly on the bisector: a plain corner leaves its
 * edge at 1 radius and puts its apex 0.414 out, this leaves at 1.344 and puts
 * its apex 0.424 out, which is why a G3 corner reads the same size as the
 * rounded one it replaces.
 */
private const val G3_EDGE = 1.3444f

/** How many steps the half is integrated in. 24 is sub-pixel at every radius here. */
private const val G3_STEPS = 24

/**
 * The curvature along a half, in units of the corner's own: zero at the edge
 * with zero slope, one at the bisector with zero slope, and a bump between that
 * vanishes at both ends so neither slope moves.
 */
private fun g3Curvature(t: Float): Float =
    (3f * t * t - 2f * t * t * t) + G3_BUMP * t * t * (1f - t) * (1f - t)

/** How far in from the edge a corner of [radius] reaches, for the path's start. */
private fun edgeReach(scale: Float): Float = 1f + (G3_EDGE - 1f) * scale

/**
 * One corner, from the end of the straight edge running into it to the start of
 * the straight edge leaving it: two mirrored G3 halves that meet on the bisector.
 * A capsule end is drawn as the exact circle it is.
 */
private fun Path.corner(
    corner: Offset,
    radius: Float,
    inward: Offset,
    outward: Offset,
    capsuleRadius: Float,
    scale: Float,
) {
    if (radius <= 0f) {
        lineTo(corner.x, corner.y)
        return
    }
    if (radius >= capsuleRadius - 0.01f) {
        arcCorner(corner, radius, inward, outward)
        return
    }
    val reach = edgeReach(scale) * radius
    val start = corner + inward * reach
    lineTo(start.x, start.y)
    // In from the incoming edge to the bisector, then its mirror out to the
    // outgoing edge: the same half walked twice, the second time backwards.
    g3Half(corner, radius, inward, outward, scale).forEach { lineTo(it.x, it.y) }
    val back = g3Half(corner, radius, outward, inward, scale)
    for (i in back.indices.reversed()) {
        val p = back[i]
        lineTo(p.x, p.y)
    }
}

/**
 * Half a corner: from the point on the straight edge [from] runs along, turning
 * 45° toward [to], ending on the bisector at the corner's own curvature.
 *
 * Integrated rather than drawn as one cubic: a cubic cannot hold curvature and
 * its rate of change at both ends at once, which is the whole point here.
 */
private fun g3Half(
    corner: Offset,
    radius: Float,
    from: Offset,
    to: Offset,
    scale: Float,
): List<Offset> {
    val length = G3_HALF_LENGTH * radius * (0.4f + 0.6f * scale)
    val ds = length / G3_STEPS
    // Heading starts straight along the edge, toward the corner.
    var hx = -from.x
    var hy = -from.y
    var x = corner.x + from.x * edgeReach(scale) * radius
    var y = corner.y + from.y * edgeReach(scale) * radius
    // Which way the heading turns to come round toward [to].
    val sign = if (hx * to.y - hy * to.x > 0f) 1f else -1f
    val points = ArrayList<Offset>(G3_STEPS)
    for (i in 0 until G3_STEPS) {
        val t = (i + 0.5f) / G3_STEPS
        val angle = sign * g3Curvature(t) * ds / radius
        val c = cos(angle)
        val sn = sin(angle)
        val nx = hx * c - hy * sn
        val ny = hx * sn + hy * c
        hx = nx
        hy = ny
        x += hx * ds
        y += hy * ds
        points += Offset(x, y)
    }
    return points
}

/** A capsule end: the exact quarter circle a corner of half the short side is. */
private fun Path.arcCorner(corner: Offset, radius: Float, inward: Offset, outward: Offset) {
    val center = corner - inward * radius + outward * radius
    val start = corner - inward * radius
    val end = corner + outward * radius
    lineTo(start.x, start.y)
    arcTo(
        rect = Rect(center, radius),
        startAngleDegrees = angleOf(start - center),
        sweepAngleDegrees = 90f,
        forceMoveTo = false,
    )
    lineTo(end.x, end.y)
}

private fun angleOf(v: Offset): Float = Math.toDegrees(atan2(v.y, v.x).toDouble()).toFloat()

private fun Path.lineTo(p: Offset) = lineTo(p.x, p.y)

private fun Path.cubicTo(p1: Offset, p2: Offset, p3: Offset) = cubicTo(p1.x, p1.y, p2.x, p2.y, p3.x, p3.y)
