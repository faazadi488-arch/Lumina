package com.example.ui.reader

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.ui.theme.HighlightSwatches
import com.example.ui.theme.ReaderThemePreset
import java.io.File
import java.io.FileOutputStream

const val IMAGE_MARKER_PREFIX = "[[LUMINA_IMG:"
const val IMAGE_MARKER_SUFFIX = "]]"

fun extractImagePath(paragraph: String): String? {
    val trimmed = paragraph.trim()
    return if (trimmed.startsWith(IMAGE_MARKER_PREFIX) && trimmed.endsWith(IMAGE_MARKER_SUFFIX)) {
        trimmed.removePrefix(IMAGE_MARKER_PREFIX).removeSuffix(IMAGE_MARKER_SUFFIX).trim()
    } else null
}

private val SYSTEM_BOX_KEYWORDS = Regex(
    """(?i)\b(system|status|level|lv\.?|hp|mp|exp|xp|skill|quest|reward|alert|notice|notification|warning|title gained|achievement|class:|str:|agi:|int:|vit:|dex:|stats?)\b"""
)
private val DIALOGUE_QUOTE_REGEX = Regex("""["“][^"”]+["”]""")
private val BIONIC_WORD_REGEX = Regex("""[A-Za-zÀ-ÖØ-öø-ÿ]{2,}""")
private val FOOTNOTE_BADGE_REGEX = Regex("""\[\d+\]""")

/**
 * Detects LitRPG / Progression Fantasy `[System]` stat or notification blocks so they render
 * inside a distinct crisp HUD-styled card instead of blending into narrative prose.
 */
fun isSystemBoxParagraph(paragraph: String): Boolean {
    val t = paragraph.trim()
    if (t.length < 8 || t.length > 900) return false
    val wrappedInBrackets = (t.startsWith("[") && t.endsWith("]")) ||
        (t.startsWith("【") && t.endsWith("】")) ||
        (t.startsWith("<") && t.endsWith(">") && SYSTEM_BOX_KEYWORDS.containsMatchIn(t))
    if (wrappedInBrackets) return true
    val hasSystemPrefix = t.startsWith("System:", ignoreCase = true) ||
        t.startsWith("[System", ignoreCase = true) ||
        t.startsWith("Ding!", ignoreCase = true) && t.contains("[")
    return hasSystemPrefix && SYSTEM_BOX_KEYWORDS.containsMatchIn(t)
}

/**
 * Builds styled paragraph AnnotatedString combining:
 * - Bionic Reading Mode (bold word anchors)
 * - Color-Coded Dialogue (tints quoted speech)
 * - Highlight background tint
 * - Glowing TTS active word highlight (luminous amber pill + shadow)
 * - Subtle footnote badge styling ([1], [2])
 */
fun buildStyledParagraph(
    text: String,
    theme: ReaderThemePreset,
    bionic: Boolean,
    colorCodeDialogue: Boolean,
    highlightColorIndex: Int?,
    activeWordStart: Int,
    activeWordEnd: Int,
    glowEnabled: Boolean,
    indentFirstLine: Boolean,
): AnnotatedString = buildAnnotatedString {
    val prefix = if (indentFirstLine) "    " else ""
    val offset = prefix.length
    append(prefix)
    append(text)

    // Base highlight if user highlighted this paragraph
    if (highlightColorIndex != null) {
        val swatch = HighlightSwatches.getOrElse(highlightColorIndex) { HighlightSwatches.first() }
        addStyle(
            SpanStyle(background = swatch.copy(alpha = 0.22f)),
            offset,
            offset + text.length
        )
    }

    // Color-code quoted dialogue
    if (colorCodeDialogue && (text.indexOf('"') >= 0 || text.indexOf('“') >= 0)) {
        DIALOGUE_QUOTE_REGEX.findAll(text).forEach { m ->
            addStyle(
                SpanStyle(color = theme.dialogueTint),
                offset + m.range.first,
                offset + m.range.last + 1
            )
        }
    }

    // Bionic reading anchors
    if (bionic) {
        BIONIC_WORD_REGEX.findAll(text).forEach { m ->
            val len = m.value.length
            val boldLen = when {
                len <= 3 -> 1
                len <= 5 -> 2
                len <= 8 -> 3
                else -> (len * 0.4f).toInt().coerceAtLeast(3)
            }
            addStyle(
                SpanStyle(fontWeight = FontWeight.Bold),
                offset + m.range.first,
                offset + m.range.first + boldLen
            )
        }
    }

    // Subtle footnote marker styling
    if (text.indexOf('[') >= 0) {
        FOOTNOTE_BADGE_REGEX.findAll(text).forEach { m ->
            addStyle(
                SpanStyle(
                    color = theme.accent,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = TextDecoration.Underline
                ),
                offset + m.range.first,
                offset + m.range.last + 1
            )
        }
    }

    // Glowing spoken TTS word!
    if (glowEnabled && activeWordStart in 0 until text.length && activeWordEnd > activeWordStart) {
        val safeEnd = activeWordEnd.coerceAtMost(text.length)
        addStyle(
            SpanStyle(
                background = theme.glowFill,
                color = theme.glowText,
                fontWeight = FontWeight.SemiBold,
                shadow = androidx.compose.ui.graphics.Shadow(
                    color = theme.accent.copy(alpha = 0.85f),
                    offset = Offset.Zero,
                    blurRadius = 18f
                )
            ),
            offset + activeWordStart,
            offset + safeEnd
        )
    }

    // Subtle italic styling for author's notes / separators
    if (text.startsWith("Author's Note", ignoreCase = true) || text.startsWith("Footnote:", ignoreCase = true)) {
        addStyle(
            SpanStyle(color = theme.mutedInk, fontStyle = FontStyle.Italic),
            offset,
            offset + text.length
        )
    }
}

@Composable
fun InlineEpubImage(
    path: String,
    theme: ReaderThemePreset,
    onTapZoom: (String) -> Unit,
) {
    val file = remember(path) { File(path) }
    if (!file.exists()) return
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onTapZoom(path) },
        color = theme.surface,
        tonalElevation = 1.dp,
    ) {
        Box {
            AsyncImage(
                model = file,
                contentDescription = "EPUB illustration",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth()
            )
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ZoomIn,
                    contentDescription = "Inspect image fullscreen",
                    tint = Color.White,
                    modifier = Modifier
                        .padding(6.dp)
                        .size(18.dp)
                )
            }
        }
    }
}

@Composable
fun FullscreenImageDialog(
    imagePath: String,
    onDismiss: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale > 1f) offset + pan else Offset.Zero
                    }
                }
        ) {
            AsyncImage(
                model = File(imagePath),
                contentDescription = "Zoomable illustration",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 40.dp, end = 16.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close viewer", tint = Color.White)
            }
            Text(
                text = "Pinch to zoom · ${String.format("%.1fx", scale)}",
                color = Color.White.copy(alpha = 0.72f),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 32.dp)
            )
        }
    }
}

/**
 * Generates a clean shareable Quote-to-Image PNG card matching the active reader theme.
 */
fun generateAndShareQuoteCard(
    context: Context,
    quote: String,
    bookTitle: String,
    author: String,
    isDark: Boolean = true,
) {
    val width = 1080
    val height = 1080
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    val bg1 = if (isDark) android.graphics.Color.parseColor("#0F121A") else android.graphics.Color.parseColor("#F5EDE0")
    val bg2 = if (isDark) android.graphics.Color.parseColor("#1E2433") else android.graphics.Color.parseColor("#E6D8C0")
    val ink = if (isDark) android.graphics.Color.parseColor("#EDE6D8") else android.graphics.Color.parseColor("#2A2117")
    val accent = android.graphics.Color.parseColor("#F5B041")

    val bgPaint = Paint().apply {
        shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), bg1, bg2, Shader.TileMode.CLAMP)
    }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    canvas.drawRect(110f, 180f, 200f, 190f, barPaint)

    val quotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        textSize = 46f
        typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
    }
    val words = quote.take(280).split(" ")
    val lines = mutableListOf<String>()
    var cur = ""
    for (w in words) {
        val next = if (cur.isEmpty()) w else "$cur $w"
        if (quotePaint.measureText(next) > width - 220f && cur.isNotEmpty()) {
            lines.add(cur); cur = w
        } else cur = next
    }
    if (cur.isNotEmpty()) lines.add(cur)

    var y = 310f
    lines.take(8).forEach { line ->
        canvas.drawText(line, 110f, y, quotePaint)
        y += 68f
    }

    val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accent
        textSize = 32f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    canvas.drawText(bookTitle.take(40), 110f, height - 180f, metaPaint)

    val authorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        alpha = 180
        textSize = 26f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    canvas.drawText(author.take(40), 110f, height - 135f, authorPaint)

    val outFile = File(context.cacheDir, "lumina_quote_${System.currentTimeMillis()}.png")
    FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
    bmp.recycle()

    val shareText = "\"$quote\"\n— $bookTitle, $author"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, shareText)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(Intent.createChooser(intent, "Share Quote"))
}
