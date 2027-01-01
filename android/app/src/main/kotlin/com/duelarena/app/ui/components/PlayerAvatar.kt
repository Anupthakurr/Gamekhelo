package com.duelarena.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.duelarena.app.ui.theme.PrintColors
import java.io.ByteArrayOutputStream
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Decodes a user-picked gallery photo safely, center-crops it to a square,
 * shrinks it to 96x96 px, and compresses it to a compact JPEG data URL (< 18 KB)
 * so it syncs reliably without external paid storage.
 */
fun encodePickedPhotoToDataUrl(context: Context, uri: Uri): String? = runCatching {
    val resolver = context.contentResolver
    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
    val w = boundsOpts.outWidth
    val h = boundsOpts.outHeight
    if (w <= 0 || h <= 0) return null

    var sample = 1
    while ((w / sample) > 384 && (h / sample) > 384) sample *= 2
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
    val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        ?: return null

    val side = min(raw.width, raw.height)
    val left = (raw.width - side) / 2
    val top = (raw.height - side) / 2
    val cropped = Bitmap.createBitmap(raw, left, top, side, side)
    if (cropped !== raw) raw.recycle()
    val scaled = Bitmap.createScaledBitmap(cropped, 96, 96, true)
    if (scaled !== cropped) cropped.recycle()

    val out = ByteArrayOutputStream()
    var quality = 72
    var dataUrl = ""
    while (quality >= 32) {
        out.reset()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        dataUrl = "data:image/jpeg;base64,$b64"
        if (dataUrl.length <= 17_500) break
        quality -= 12
    }
    scaled.recycle()
    if (dataUrl.length <= 18_000) dataUrl else null
}.getOrNull()

private fun decodeAvatarDataUrl(dataUrl: String?): Bitmap? {
    if (dataUrl.isNullOrBlank()) return null
    val idx = dataUrl.indexOf("base64,")
    if (idx < 0) return null
    return runCatching {
        val bytes = Base64.decode(dataUrl.substring(idx + 7), Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}

@Composable
fun PlayerAvatarCircle(
    avatarId: String,
    avatarData: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    borderColor: Color = PrintColors.Ink,
    borderWidth: Dp = 1.5.dp,
) {
    val bmp = remember(avatarData) { decodeAvatarDataUrl(avatarData) }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(PrintColors.PaperRecessed)
            .border(borderWidth, borderColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Profile photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        } else {
            val fg = if (avatarId == "ring" || avatarId == "spark") PrintColors.Vermilion else PrintColors.Ink
            Canvas(modifier = Modifier.size(size * 0.56f)) {
                val r = this.size.minDimension / 2f
                val cx = this.size.width / 2f
                val cy = this.size.height / 2f
                val stroke = (r * 0.24f).coerceAtLeast(2.2f)
                when (avatarId) {
                    "cross" -> {
                        drawLine(fg, Offset(cx - r * 0.72f, cy - r * 0.72f), Offset(cx + r * 0.72f, cy + r * 0.72f), stroke, StrokeCap.Round)
                        drawLine(fg, Offset(cx + r * 0.72f, cy - r * 0.72f), Offset(cx - r * 0.72f, cy + r * 0.72f), stroke, StrokeCap.Round)
                    }
                    "shield" -> {
                        val p = Path().apply {
                            moveTo(cx, cy - r * 0.85f)
                            lineTo(cx + r * 0.75f, cy - r * 0.45f)
                            lineTo(cx + r * 0.62f, cy + r * 0.28f)
                            lineTo(cx, cy + r * 0.88f)
                            lineTo(cx - r * 0.62f, cy + r * 0.28f)
                            lineTo(cx - r * 0.75f, cy - r * 0.45f)
                            close()
                        }
                        drawPath(p, fg, style = Stroke(stroke))
                    }
                    "spark" -> {
                        val p = Path().apply {
                            moveTo(cx, cy - r * 0.9f)
                            lineTo(cx + r * 0.28f, cy - r * 0.28f)
                            lineTo(cx + r * 0.9f, cy)
                            lineTo(cx + r * 0.28f, cy + r * 0.28f)
                            lineTo(cx, cy + r * 0.9f)
                            lineTo(cx - r * 0.28f, cy + r * 0.28f)
                            lineTo(cx - r * 0.9f, cy)
                            lineTo(cx - r * 0.28f, cy - r * 0.28f)
                            close()
                        }
                        drawPath(p, fg)
                    }
                    "compass" -> {
                        drawCircle(fg, r * 0.78f, Offset(cx, cy), style = Stroke(stroke * 0.8f))
                        val p = Path().apply {
                            moveTo(cx, cy - r * 0.55f)
                            lineTo(cx + r * 0.22f, cy)
                            lineTo(cx, cy + r * 0.55f)
                            lineTo(cx - r * 0.22f, cy)
                            close()
                        }
                        drawPath(p, PrintColors.Vermilion)
                    }
                    "hex" -> {
                        val p = Path()
                        for (i in 0..5) {
                            val ang = Math.toRadians((i * 60 - 30).toDouble())
                            val px = cx + (r * 0.82f * cos(ang)).toFloat()
                            val py = cy + (r * 0.82f * sin(ang)).toFloat()
                            if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                        }
                        p.close()
                        drawPath(p, fg, style = Stroke(stroke))
                    }
                    else -> {
                        drawCircle(fg, r * 0.72f, Offset(cx, cy), style = Stroke(stroke))
                    }
                }
            }
        }
    }
}
