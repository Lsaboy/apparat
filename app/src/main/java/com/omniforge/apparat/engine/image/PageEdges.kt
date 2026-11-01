package com.omniforge.apparat.engine.image

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Finds the four corners of a sheet of paper in a photo, so Scan Document can start with its crop
 * in the right place. Like [DocScan] it's free of Android types so it can be unit-tested.
 *
 * It looks for straight edges (a Hough transform on the photo's gradients), tries the strong ones as
 * the sides of a page, and keeps the biggest four-sided shape whose whole outline is really there.
 * A sheet has the same kind of edge all the way round (lighter or darker than what it lies on),
 * which is what tells it apart from text, a table on the page, or the edge of the desk.
 *
 * A sheet too long for the photo has no edge where it leaves the frame, so if no whole outline turns
 * up it tries again with the rim of the photo standing in for the missing sides.
 */
object PageEdges {

    /** Longest side of the copy to search. Small enough to blur text away, big enough to place a corner. */
    const val WORK_SIZE = 360

    private const val MIN_GRADIENT = 7f

    /** A stronger edge counts for more in the search, up to here: wood grain shouldn't crowd out the sheet. */
    private const val MAX_VOTE_WEIGHT = 40f
    private const val VOTE_SPREAD_DEGREES = 5
    private const val MAX_LINES = 24
    private const val SAME_LINE_PIXELS = 6
    private const val MAX_SIDE_TILT_DEGREES = 45.0
    private const val MIN_CORNER_DEGREES = 50.0
    private const val MIN_AREA = 0.08f
    private const val MIN_SIDE_RATIO = 0.35

    /** A corner may lie this far off the photo (as a fraction of it) and still count, moved to the rim. */
    private const val FRAME_SLACK = 0.03f

    /** How much of the outline has to be real for us to trust a shape. */
    private const val MIN_MEAN_SUPPORT = 0.7f
    private const val MIN_SIDE_SUPPORT = 0.45f

    /** With fewer sides to go on, each one that is there has to be nearly complete. */
    private const val MIN_CUT_OFF_SIDE_SUPPORT = 0.75f

    /**
     * What lies beyond a side has to differ by this much, looking this many pixels away. A printed line
     * has edges too, but the same paper on both sides of it.
     */
    private const val MIN_STEP_ACROSS_SIDE = 8f
    private val STEP_DISTANCES = 6..12

    /** How far either way of a rough side to look for where its edge really is, in pixels of the searched copy. */
    private const val REFINE_REACH = 5
    private const val REFINE_MIN_POINTS = 8

    /**
     * How far in to pull each side once it's placed. One pixel here is ten or more in the full photo, so
     * a crop right on the edge can still leave a dark line of desk along the scan.
     */
    private const val INSET_PIXELS = 1.0

    private class Line(val theta: Double, val rho: Double)

    private class Gradients(
        val width: Int,
        val height: Int,
        val magnitude: FloatArray,
        val direction: FloatArray,
        val brightness: FloatArray
    )

    /**
     * The page's corners (top-left, top-right, bottom-right, bottom-left, as fractions of the photo),
     * or null when nothing in [argb], a [width] x [height] photo, is confidently a page.
     */
    fun find(argb: IntArray, width: Int, height: Int): List<ScanPoint>? {
        if (width < 32 || height < 32) return null
        val gradients = gradients(argb, width, height)
        val lines = strongestLines(gradients)
        val rim = listOf(
            Line(0.0, 0.0),
            Line(0.0, width.toDouble()),
            Line(PI / 2, 0.0),
            Line(PI / 2, height.toDouble())
        )
        val page = biggestPage(lines, lines.size, gradients) ?: biggestPage(lines + rim, lines.size, gradients)
        return page?.let { fitted(it, gradients) }
    }

    /**
     * [quad] with each side that isn't on the photo's rim fitted to the edge it follows and pulled in by
     * [INSET_PIXELS]. The search only knows a side to the nearest degree, which is pixels out at its ends.
     */
    private fun fitted(quad: List<ScanPoint>, g: Gradients): List<ScanPoint> {
        val px = quad.map { Pair(it.x * g.width.toDouble(), it.y * g.height.toDouble()) }
        val cx = px.map { it.first }.average()
        val cy = px.map { it.second }.average()
        val sides = (0 until 4).map { i ->
            val (x0, y0) = px[i]
            val (x1, y1) = px[(i + 1) % 4]
            val rough = lineThrough(x0, y0, x1, y1)
            if (onRim(quad[i], quad[(i + 1) % 4])) return@map rough
            val line = edgeNear(x0, y0, x1, y1, g) ?: rough
            val inward = if (cx * cos(line.theta) + cy * sin(line.theta) > line.rho) 1 else -1
            Line(line.theta, line.rho + inward * INSET_PIXELS)
        }
        val corners = (0 until 4).map { i ->
            val (x, y) = intersection(sides[(i + 3) % 4], sides[i]) ?: return quad
            ScanPoint((x / g.width).toFloat().coerceIn(0f, 1f), (y / g.height).toFloat().coerceIn(0f, 1f))
        }
        return if (DocScan.isValidQuad(corners)) corners else quad
    }

    private fun lineThrough(x0: Double, y0: Double, x1: Double, y1: Double): Line {
        val theta = atan2(y1 - y0, x1 - x0) + PI / 2
        return Line(theta, x0 * cos(theta) + y0 * sin(theta))
    }

    /** The straight line best fitting the edge close to the side from (x0, y0) to (x1, y1), or null if too little of it shows. */
    private fun edgeNear(x0: Double, y0: Double, x1: Double, y1: Double, g: Gradients): Line? {
        val length = hypot(x1 - x0, y1 - y0)
        val nx = -(y1 - y0) / length
        val ny = (x1 - x0) / length
        val minAlignment = cos(Math.toRadians(20.0))
        var points = ArrayList<Pair<Double, Double>>()
        // Corners are left out: the other side's edge is there too.
        for (step in (length * 0.1).toInt()..(length * 0.9).toInt()) {
            val x = x0 + (x1 - x0) * step / length
            val y = y0 + (y1 - y0) * step / length
            val strengths = (-REFINE_REACH..REFINE_REACH).map { offset ->
                val sx = (x + nx * offset).roundToInt()
                val sy = (y + ny * offset).roundToInt()
                if (sx !in 0 until g.width || sy !in 0 until g.height) return@map 0f
                val i = sy * g.width + sx
                if (g.magnitude[i] < MIN_GRADIENT) return@map 0f
                val along = cos(g.direction[i].toDouble()) * nx + sin(g.direction[i].toDouble()) * ny
                if (abs(along) >= minAlignment) g.magnitude[i] else 0f
            }
            val top = strengths.indices.maxByOrNull { strengths[it] } ?: continue
            if (strengths[top] <= 0f) continue
            // The peak falls between pixels; a parabola through it and its neighbours says where.
            val before = strengths.getOrElse(top - 1) { 0f }
            val after = strengths.getOrElse(top + 1) { 0f }
            val curve = before - 2 * strengths[top] + after
            val shift = if (curve < 0f) ((before - after) / (2 * curve)).toDouble().coerceIn(-0.5, 0.5) else 0.0
            val offset = top - REFINE_REACH + shift
            // A pixel's middle is half a pixel in from the corner that fractions of the photo count from.
            points.add(Pair(x + nx * offset + 0.5, y + ny * offset + 0.5))
        }
        var fit: Line? = null
        repeat(3) {
            if (points.size < REFINE_MIN_POINTS) return fit
            val line = leastSquaresLine(points)
            fit = line
            points = points.filterTo(ArrayList()) { (x, y) -> abs(x * cos(line.theta) + y * sin(line.theta) - line.rho) <= 1.0 }
        }
        return fit
    }

    /** The line closest to all of [points], measured square to the line. */
    private fun leastSquaresLine(points: List<Pair<Double, Double>>): Line {
        val mx = points.map { it.first }.average()
        val my = points.map { it.second }.average()
        var xx = 0.0
        var xy = 0.0
        var yy = 0.0
        for ((x, y) in points) {
            xx += (x - mx) * (x - mx)
            xy += (x - mx) * (y - my)
            yy += (y - my) * (y - my)
        }
        val theta = 0.5 * atan2(2 * xy, xx - yy) + PI / 2
        return Line(theta, mx * cos(theta) + my * sin(theta))
    }

    /**
     * The best page made of [lines], of which those from [realLines] on are the photo's rim. A shape
     * may use the rim for one side, or for two opposite ones, but needs a real edge everywhere else.
     */
    private fun biggestPage(lines: List<Line>, realLines: Int, gradients: Gradients): List<ScanPoint>? {
        val width = gradients.width
        val height = gradients.height
        val cutOff = realLines < lines.size
        var best: List<ScanPoint>? = null
        var bestScore = 0f
        for (a in lines.indices) for (b in a + 1 until lines.size) {
            if (!roughlyParallel(lines[a], lines[b])) continue
            for (c in a + 1 until lines.size) {
                if (c == b) continue
                for (d in c + 1 until lines.size) {
                    if (d == b || !roughlyParallel(lines[c], lines[d])) continue
                    if (cutOff) {
                        // a is never on the rim, being the lowest index; c and d are opposite each other.
                        val rimSides = listOf(b, c, d).count { it >= realLines }
                        if (rimSides == 0 || rimSides == 3 || (rimSides == 2 && b >= realLines)) continue
                    }
                    if (angleBetween(lines[a], lines[c]) < 45.0) continue
                    val quad = quadFrom(lines[a], lines[c], lines[b], lines[d], width, height) ?: continue
                    val area = DocScan.area(quad)
                    // Support is at most 1, so a smaller shape can't beat this one on area alone.
                    if (area <= bestScore) continue
                    val score = (if (cutOff) cutOffSupport(quad, gradients) else support(quad, gradients)) * area
                    if (score > bestScore) {
                        bestScore = score
                        best = quad
                    }
                }
            }
        }
        return best
    }

    /** Gradient strength and direction of the slightly blurred photo, the strongest of the three colours. */
    private fun gradients(argb: IntArray, width: Int, height: Int): Gradients {
        val magnitude = FloatArray(width * height)
        val direction = FloatArray(width * height)
        val channels = listOf(16, 8, 0).map { shift -> blurred(argb, width, height, shift) }
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val i = y * width + x
                var strongest = 0f
                var gx = 0f
                var gy = 0f
                for (v in channels) {
                    val dx = (v[i - width + 1] + 2 * v[i + 1] + v[i + width + 1] -
                        v[i - width - 1] - 2 * v[i - 1] - v[i + width - 1]) / 4f
                    val dy = (v[i + width - 1] + 2 * v[i + width] + v[i + width + 1] -
                        v[i - width - 1] - 2 * v[i - width] - v[i - width + 1]) / 4f
                    val strength = dx * dx + dy * dy
                    if (strength > strongest) {
                        strongest = strength
                        gx = dx
                        gy = dy
                    }
                }
                magnitude[i] = sqrt(strongest)
                if (magnitude[i] >= MIN_GRADIENT) direction[i] = atan2(gy, gx)
            }
        }
        val brightness = FloatArray(width * height) { i -> (channels[0][i] + channels[1][i] + channels[2][i]) / 3 }
        return Gradients(width, height, magnitude, direction, brightness)
    }

    /** One colour of the photo through a 5-tap Gaussian, which smooths paper grain and small print. */
    private fun blurred(argb: IntArray, width: Int, height: Int, shift: Int): FloatArray {
        val kernel = floatArrayOf(1f / 16, 4f / 16, 6f / 16, 4f / 16, 1f / 16)
        val across = FloatArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            var sum = 0f
            for (k in -2..2) sum += kernel[k + 2] * (argb[y * width + (x + k).coerceIn(0, width - 1)] shr shift and 0xFF)
            across[y * width + x] = sum
        }
        val out = FloatArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            var sum = 0f
            for (k in -2..2) sum += kernel[k + 2] * across[(y + k).coerceIn(0, height - 1) * width + x]
            out[y * width + x] = sum
        }
        return out
    }

    /** The straight edges with the most gradient behind them, as lines x cos(theta) + y sin(theta) = rho. */
    private fun strongestLines(g: Gradients): List<Line> {
        val diagonal = ceil(hypot(g.width.toDouble(), g.height.toDouble())).toInt()
        val rhos = 2 * diagonal + 1
        val votes = FloatArray(180 * rhos)
        val cosines = DoubleArray(180) { cos(it * PI / 180) }
        val sines = DoubleArray(180) { sin(it * PI / 180) }
        // Stay off the rim, where the blur has nothing to work with.
        for (y in 3 until g.height - 3) for (x in 3 until g.width - 3) {
            val i = y * g.width + x
            if (g.magnitude[i] < MIN_GRADIENT) continue
            val weight = minOf(g.magnitude[i], MAX_VOTE_WEIGHT)
            val degrees = Math.toDegrees(g.direction[i].toDouble()).roundToInt()
            for (spread in -VOTE_SPREAD_DEGREES..VOTE_SPREAD_DEGREES) {
                val t = Math.floorMod(degrees + spread, 180)
                val rho = (x * cosines[t] + y * sines[t]).roundToInt() + diagonal
                votes[t * rhos + rho] += weight
            }
        }

        val minVotes = MIN_GRADIENT * minOf(g.width, g.height) / 6
        val peaks = votes.indices.filter { votes[it] >= minVotes }.sortedByDescending { votes[it] }
        val lines = ArrayList<Line>()
        for (peak in peaks) {
            val theta = (peak / rhos) * PI / 180
            val rho = (peak % rhos - diagonal).toDouble()
            val line = Line(theta, rho)
            // One thick edge makes a hill of votes; keep only its top.
            if (lines.any { sameLine(it, line) }) continue
            lines += line
            if (lines.size == MAX_LINES) break
        }
        return lines
    }

    private fun sameLine(a: Line, b: Line): Boolean {
        val straight = abs(a.theta - b.theta)
        // Just under 180 degrees and just over 0 are almost the same direction, with rho flipped.
        return if (straight > PI / 2) {
            PI - straight < Math.toRadians(8.0) && abs(a.rho + b.rho) < SAME_LINE_PIXELS
        } else {
            straight < Math.toRadians(8.0) && abs(a.rho - b.rho) < SAME_LINE_PIXELS
        }
    }

    private fun angleBetween(a: Line, b: Line): Double {
        val straight = abs(a.theta - b.theta)
        return Math.toDegrees(if (straight > PI / 2) PI - straight else straight)
    }

    private fun roughlyParallel(a: Line, b: Line) = angleBetween(a, b) <= MAX_SIDE_TILT_DEGREES

    private fun intersection(a: Line, b: Line): Pair<Double, Double>? {
        val determinant = cos(a.theta) * sin(b.theta) - sin(a.theta) * cos(b.theta)
        if (abs(determinant) < 1e-3) return null
        return Pair(
            (a.rho * sin(b.theta) - b.rho * sin(a.theta)) / determinant,
            (b.rho * cos(a.theta) - a.rho * cos(b.theta)) / determinant
        )
    }

    /** The shape where the sides meet in the order given, or null if it couldn't be a photographed sheet. */
    private fun quadFrom(s0: Line, s1: Line, s2: Line, s3: Line, width: Int, height: Int): List<ScanPoint>? {
        val meets = listOf(intersection(s0, s1), intersection(s1, s2), intersection(s2, s3), intersection(s3, s0))
        val points = meets.map { meet ->
            val (x, y) = meet ?: return null
            val fx = (x / width).toFloat()
            val fy = (y / height).toFloat()
            if (fx < -FRAME_SLACK || fx > 1 + FRAME_SLACK || fy < -FRAME_SLACK || fy > 1 + FRAME_SLACK) return null
            ScanPoint(fx.coerceIn(0f, 1f), fy.coerceIn(0f, 1f))
        }
        val quad = clockwiseFromTopLeft(points)
        if (!DocScan.isValidQuad(quad) || DocScan.area(quad) < MIN_AREA) return null

        // Measured in pixels, since a photo's two axes aren't the same length.
        val px = quad.map { Pair(it.x * width.toDouble(), it.y * height.toDouble()) }
        val sides = px.indices.map { i -> hypot(px[i].first - px[(i + 1) % 4].first, px[i].second - px[(i + 1) % 4].second) }
        if (minOf(sides[0], sides[2]) < MIN_SIDE_RATIO * maxOf(sides[0], sides[2])) return null
        if (minOf(sides[1], sides[3]) < MIN_SIDE_RATIO * maxOf(sides[1], sides[3])) return null
        for (i in px.indices) {
            val before = px[(i + 3) % 4]
            val here = px[i]
            val after = px[(i + 1) % 4]
            val turn = abs(
                atan2(before.second - here.second, before.first - here.first) -
                    atan2(after.second - here.second, after.first - here.first)
            )
            val corner = Math.toDegrees(if (turn > PI) 2 * PI - turn else turn)
            if (corner < MIN_CORNER_DEGREES || corner > 180 - MIN_CORNER_DEGREES) return null
        }
        return quad
    }

    /** Orders any four corners the way [DocScan] wants them. */
    internal fun clockwiseFromTopLeft(points: List<ScanPoint>): List<ScanPoint> {
        val cx = points.map { it.x }.average()
        val cy = points.map { it.y }.average()
        val clockwise = points.sortedBy { atan2(it.y - cy, it.x - cx) }
        val start = clockwise.indices.minByOrNull { clockwise[it].x + clockwise[it].y } ?: 0
        return List(4) { clockwise[(start + it) % 4] }
    }

    /**
     * How much of [quad]'s outline (0..1) follows a real edge of one kind, all lighter inside or all
     * darker inside; 0 if any side is missing too much of it.
     */
    private fun support(quad: List<ScanPoint>, g: Gradients): Float {
        val (lighterInside, darkerInside) = sideCoverage(quad, g)
        fun of(sides: FloatArray): Float {
            val mean = sides.average().toFloat()
            if (mean < MIN_MEAN_SUPPORT || sides.min() < MIN_SIDE_SUPPORT) return 0f
            // Steep, so that a big shape borrowing part of the real outline can't outscore the sheet.
            val squared = mean * mean
            return squared * squared
        }
        return maxOf(of(lighterInside), of(darkerInside))
    }

    /**
     * Like [support] for a shape with sides on the photo's rim, which aren't measured. Only a sheet
     * lighter than its surroundings counts: from two edges alone, a dark door looks just like a dark page.
     */
    private fun cutOffSupport(quad: List<ScanPoint>, g: Gradients): Float {
        val (lighterInside, _) = sideCoverage(quad, g)
        val sides = (0 until 4).filterNot { onRim(quad[it], quad[(it + 1) % 4]) }.map { lighterInside[it] }
        if (sides.size < 2 || sides.min() < MIN_CUT_OFF_SIDE_SUPPORT) return 0f
        val mean = sides.average().toFloat()
        val squared = mean * mean
        return squared * squared
    }

    private fun onRim(a: ScanPoint, b: ScanPoint) =
        (a.x <= 0f && b.x <= 0f) || (a.x >= 1f && b.x >= 1f) || (a.y <= 0f && b.y <= 0f) || (a.y >= 1f && b.y >= 1f)

    /** For each side of [quad], the share of it with a real edge that's lighter inside, and darker inside. */
    private fun sideCoverage(quad: List<ScanPoint>, g: Gradients): Pair<FloatArray, FloatArray> {
        val px = quad.map { Pair(it.x * g.width.toDouble(), it.y * g.height.toDouble()) }
        val cx = px.map { it.first }.average()
        val cy = px.map { it.second }.average()
        val lighterInside = FloatArray(4)
        val darkerInside = FloatArray(4)
        val minAlignment = cos(Math.toRadians(20.0))
        for (side in 0 until 4) {
            val (x0, y0) = px[side]
            val (x1, y1) = px[(side + 1) % 4]
            val length = hypot(x1 - x0, y1 - y0)
            val steps = length.toInt().coerceAtLeast(1)
            var nx = -(y1 - y0) / length
            var ny = (x1 - x0) / length
            if ((cx - x0) * nx + (cy - y0) * ny < 0) {
                nx = -nx
                ny = -ny
            }
            var inward = 0
            var outward = 0
            for (step in 0..steps) {
                val t = step.toDouble() / steps
                val x = x0 + (x1 - x0) * t
                val y = y0 + (y1 - y0) * t
                var hitIn = false
                var hitOut = false
                for (offset in -2..2) {
                    val sx = (x + nx * offset).roundToInt()
                    val sy = (y + ny * offset).roundToInt()
                    if (sx !in 0 until g.width || sy !in 0 until g.height) continue
                    val i = sy * g.width + sx
                    if (g.magnitude[i] < MIN_GRADIENT) continue
                    val along = cos(g.direction[i].toDouble()) * nx + sin(g.direction[i].toDouble()) * ny
                    if (along >= minAlignment) hitIn = true
                    if (along <= -minAlignment) hitOut = true
                }
                if (hitIn && stepsAcross(g, x, y, nx, ny, lighterInside = true)) inward++
                if (hitOut && stepsAcross(g, x, y, nx, ny, lighterInside = false)) outward++
            }
            lighterInside[side] = inward.toFloat() / (steps + 1)
            darkerInside[side] = outward.toFloat() / (steps + 1)
        }
        return Pair(lighterInside, darkerInside)
    }

    /**
     * Whether the two sides of the point (x, y) are really different surfaces, with (nx, ny) pointing
     * inward. Takes the extreme on each side, so that print or a stripe nearby doesn't count as the surface.
     */
    private fun stepsAcross(g: Gradients, x: Double, y: Double, nx: Double, ny: Double, lighterInside: Boolean): Boolean {
        fun surface(sign: Int): Float? {
            val seen = STEP_DISTANCES.mapNotNull { distance ->
                val sx = (x + sign * nx * distance).roundToInt()
                val sy = (y + sign * ny * distance).roundToInt()
                if (sx in 0 until g.width && sy in 0 until g.height) g.brightness[sy * g.width + sx] else null
            }
            return if (lighterInside) seen.maxOrNull() else seen.minOrNull()
        }
        // Right at the rim there's nothing beyond to compare with.
        val inside = surface(1) ?: return true
        val outside = surface(-1) ?: return true
        return if (lighterInside) inside - outside >= MIN_STEP_ACROSS_SIDE else outside - inside >= MIN_STEP_ACROSS_SIDE
    }
}
