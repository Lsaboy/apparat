package com.omniforge.apparat.feature.pdf

import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import android.graphics.Bitmap
import android.graphics.Paint
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omniforge.apparat.core.theme.AccentPdf
import com.omniforge.apparat.core.theme.onPrimaryForAccent
import com.omniforge.apparat.engine.pdf.SignaturePixels
import com.omniforge.apparat.engine.pdf.crop
import com.omniforge.apparat.engine.pdf.inkBounds

/** Ink colours people sign Indian paperwork in. */
private enum class Ink(@StringRes val label: Int, val color: Color) {
    BLACK(R.string.sign_ink_black, Color(0xFF111111)),
    BLUE(R.string.sign_ink_blue, Color(0xFF1A3A9C))
}

/** The saved signature is drawn about this wide, so it stays sharp on a printed page. */
private const val EXPORT_WIDTH_PX = 1600f

/**
 * A dialog to sign with a finger. The pad is always white, like paper, so the ink shows the way it
 * will on the page in either theme. [onDone] gets the ink cropped onto a transparent background.
 */
@Composable
fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onDone: (SignaturePixels) -> Unit
) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>?>(null) }
    var ink by remember { mutableStateOf(Ink.BLUE) }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    val strokePx = with(LocalDensity.current) { 3.dp.toPx() }
    val padDescription = stringResource(R.string.sign_pad_desc)

    Dialog(
        onDismissRequest = onDismiss,
        // A tap outside shouldn't throw away a signature halfway through.
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.sign_draw_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .semantics { contentDescription = padDescription }
                ) {
                    // The line to sign on, a third of the way up, as on a form.
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val y = size.height * 0.68f
                        drawLine(
                            color = Color(0xFFBDBDBD),
                            start = Offset(size.width * 0.06f, y),
                            end = Offset(size.width * 0.94f, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                    if (strokes.isEmpty() && current == null) {
                        Text(
                            text = stringResource(R.string.sign_here),
                            color = Color(0xFF9E9E9E),
                            fontSize = 14.sp,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 16.dp, bottom = 40.dp)
                        )
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { padSize = it }
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    down.consume()
                                    val points = mutableListOf(down.position)
                                    current = points.toList()
                                    do {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (change.pressed) {
                                            points += change.position
                                            current = points.toList()
                                            change.consume()
                                        }
                                    } while (change.pressed)
                                    strokes += points.toList()
                                    current = null
                                }
                            }
                    ) {
                        (strokes + listOfNotNull(current)).forEach { points ->
                            drawStroke(points, ink.color, strokePx)
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.sign_ink),
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    Ink.entries.forEach { option ->
                        FilterChip(
                            selected = ink == option,
                            onClick = { ink = option },
                            label = { Text(stringResource(option.label), fontSize = 12.sp) },
                            // The chip turns the accent colour when picked, so a swatch shows the ink itself.
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(option.color)
                                        .border(1.dp, Color.White, CircleShape)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentPdf,
                                selectedLabelColor = onPrimaryForAccent(AccentPdf)
                            )
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = { strokes.clear() },
                        enabled = strokes.isNotEmpty()
                    ) { Text(stringResource(R.string.clear)) }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) { Text(stringResource(R.string.cancel)) }
                    Button(
                        onClick = {
                            renderSignature(strokes, padSize, ink.color, strokePx)?.let(onDone)
                        },
                        enabled = strokes.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentPdf, contentColor = onPrimaryForAccent(AccentPdf))
                    ) { Text(stringResource(R.string.sign_use), color = LocalContentColor.current) }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStroke(points: List<Offset>, color: Color, width: Float) {
    if (points.size == 1) {
        drawCircle(color, radius = width / 2, center = points[0])
        return
    }
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
    }
    drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Redraws [strokes] larger on a transparent bitmap and crops it to the ink. */
private fun renderSignature(strokes: List<List<Offset>>, padSize: IntSize, color: Color, strokePx: Float): SignaturePixels? {
    if (strokes.isEmpty() || padSize.width <= 0 || padSize.height <= 0) return null
    val scale = (EXPORT_WIDTH_PX / padSize.width).coerceIn(1f, 3f)
    val w = (padSize.width * scale).toInt()
    val h = (padSize.height * scale).toInt()
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    try {
        val canvas = android.graphics.Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            strokeWidth = strokePx * scale
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        strokes.forEach { points ->
            if (points.size == 1) {
                paint.style = Paint.Style.FILL
                canvas.drawCircle(points[0].x * scale, points[0].y * scale, paint.strokeWidth / 2, paint)
            } else {
                paint.style = Paint.Style.STROKE
                val path = android.graphics.Path().apply {
                    moveTo(points[0].x * scale, points[0].y * scale)
                    points.drop(1).forEach { lineTo(it.x * scale, it.y * scale) }
                }
                canvas.drawPath(path, paint)
            }
        }
        val argb = IntArray(w * h)
        bitmap.getPixels(argb, 0, w, 0, 0, w, h)
        val bounds = inkBounds(argb, w, h, pad = (strokePx * scale).toInt()) ?: return null
        return crop(argb, w, bounds)
    } finally {
        bitmap.recycle()
    }
}
