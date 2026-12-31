package com.docucraft.pdf.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.docucraft.pdf.core.FileUtils
import com.docucraft.pdf.data.RecentDocument
import com.docucraft.pdf.ui.theme.BrandCrimson
import com.docucraft.pdf.ui.theme.BrandIndigo
import com.docucraft.pdf.ui.theme.VerifiedEmerald
import com.docucraft.pdf.ui.theme.VerifiedEmeraldSoft
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {}
) {
    TopAppBar(
        title = {
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
        },
        actions = { actions() },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    )
}

@Composable
fun FileSelectorCard(
    selectedFile: File?,
    placeholderTitle: String = "Select a PDF document",
    placeholderSubtitle: String = "Tap to browse files on your device",
    icon: ImageVector = Icons.Rounded.PictureAsPdf,
    accentColor: Color = BrandCrimson,
    extraBadge: String? = null,
    onPick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (selectedFile == null) 1.5.dp else 1.dp,
            color = if (selectedFile == null) accentColor.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (selectedFile == null) Icons.Rounded.UploadFile else icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = selectedFile?.name ?: placeholderTitle,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (selectedFile != null) {
                        buildString {
                            append(FileUtils.formatSize(selectedFile.length()))
                            if (!extraBadge.isNullOrBlank()) append("  •  $extraBadge")
                        }
                    } else {
                        placeholderSubtitle
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selectedFile != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "Change",
                    style = MaterialTheme.typography.labelLarge,
                    color = accentColor
                )
            }
        }
    }
}

@Composable
fun ResultSuccessCard(
    title: String,
    details: String,
    outputFile: File,
    onOpen: (() -> Unit)? = null,
    onShare: () -> Unit,
    onSaveAs: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = VerifiedEmeraldSoft),
        border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = VerifiedEmerald,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFF0E4F26),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        details,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF166534)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                outputFile.name,
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF14532D),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onOpen != null) {
                    Button(
                        onClick = onOpen,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = VerifiedEmerald),
                        contentPadding = PaddingValues(vertical = 10.dp)
                    ) {
                        Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open")
                    }
                }
                OutlinedButton(
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, VerifiedEmerald),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = VerifiedEmerald),
                    contentPadding = PaddingValues(vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
                if (onSaveAs != null) {
                    OutlinedButton(
                        onClick = onSaveAs,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, VerifiedEmerald),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = VerifiedEmerald),
                        contentPadding = PaddingValues(vertical = 10.dp)
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save")
                    }
                }
            }
        }
    }
}

@Composable
fun ErrorBanner(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
fun ProcessingCard(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
            Spacer(Modifier.width(14.dp))
            Text(message, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun DocumentRowCard(
    doc: RecentDocument,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onSign: (() -> Unit)? = null,
    onVerify: (() -> Unit)? = null
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isPdf = doc.name.endsWith(".pdf", ignoreCase = true)
    val iconColor = when {
        doc.isSigned -> VerifiedEmerald
        isPdf -> BrandCrimson
        doc.name.endsWith(".docx", ignoreCase = true) -> BrandIndigo
        else -> MaterialTheme.colorScheme.tertiary
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(iconColor.copy(alpha = 0.11f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPdf) Icons.Rounded.PictureAsPdf else Icons.Rounded.Description,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    doc.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        buildString {
                            append(FileUtils.formatSize(doc.sizeBytes))
                            if (doc.pageCount > 0) append(" • ${doc.pageCount}p")
                            append(" • ${FileUtils.formatRelativeTime(doc.lastOpenedMs)}")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (doc.isPasswordProtected) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = "Locked",
                            tint = BrandCrimson,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    if (doc.isSigned) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Rounded.VerifiedUser,
                            contentDescription = "Signed",
                            tint = VerifiedEmerald,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "More",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Open") },
                        onClick = { menuExpanded = false; onOpen() }
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        onClick = { menuExpanded = false; onShare() }
                    )
                    if (isPdf && onSign != null) {
                        DropdownMenuItem(
                            text = { Text("Sign PDF") },
                            onClick = { menuExpanded = false; onSign() }
                        )
                    }
                    if (isPdf && onVerify != null) {
                        DropdownMenuItem(
                            text = { Text("Verify Signature") },
                            onClick = { menuExpanded = false; onVerify() }
                        )
                    }
                    if (onRename != null) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            onClick = { menuExpanded = false; onRename() }
                        )
                    }
                    if (onDelete != null) {
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
            }
        }
    }
}

class SignaturePadController {
    internal val strokes = mutableStateListOf<Pair<List<Offset>, Color>>()
    internal var canvasSize: IntSize = IntSize(1, 1)

    val isEmpty: Boolean get() = strokes.isEmpty()

    fun clear() {
        strokes.clear()
    }

    fun undo() {
        if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex)
    }

    fun exportBitmap(width: Int = 800, height: Int = 300): Bitmap? {
        if (strokes.isEmpty() || canvasSize.width <= 1 || canvasSize.height <= 1) return null
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bitmap)
        val scaleX = width.toFloat() / canvasSize.width.toFloat()
        val scaleY = height.toFloat() / canvasSize.height.toFloat()
        val strokeScale = minOf(scaleX, scaleY)

        strokes.forEach { (pts, color) ->
            if (pts.size < 2) return@forEach
            val path = AndroidPath().apply {
                moveTo(pts.first().x * scaleX, pts.first().y * scaleY)
                for (i in 1 until pts.size) {
                    val prev = pts[i - 1]
                    val curr = pts[i]
                    quadTo(
                        prev.x * scaleX,
                        prev.y * scaleY,
                        ((prev.x + curr.x) / 2f) * scaleX,
                        ((prev.y + curr.y) / 2f) * scaleY
                    )
                }
            }
            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                this.color = color.toArgb()
                style = AndroidPaint.Style.STROKE
                strokeWidth = 5.5f * strokeScale.coerceAtLeast(1f)
                strokeCap = AndroidPaint.Cap.ROUND
                strokeJoin = AndroidPaint.Join.ROUND
            }
            canvas.drawPath(path, paint)
        }
        return bitmap
    }
}

@Composable
fun SignaturePadBox(
    controller: SignaturePadController,
    inkColor: Color,
    modifier: Modifier = Modifier
) {
    var activePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(170.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .onSizeChanged { controller.canvasSize = it }
            .pointerInput(inkColor) {
                detectDragGestures(
                    onDragStart = { offset ->
                        activePoints = listOf(offset)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        activePoints = activePoints + change.position
                    },
                    onDragEnd = {
                        if (activePoints.size >= 2) {
                            controller.strokes.add(activePoints to inkColor)
                        }
                        activePoints = emptyList()
                    },
                    onDragCancel = {
                        activePoints = emptyList()
                    }
                )
            }
    ) {
        if (controller.strokes.isEmpty() && activePoints.isEmpty()) {
            Text(
                "Sign here with your finger",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF94A3B8),
                modifier = Modifier.align(Alignment.Center)
            )
        }
        Canvas(modifier = Modifier.matchParentSize()) {
            // Subtle baseline guide
            drawLine(
                color = Color(0xFFE2E8F0),
                start = Offset(24f, size.height * 0.78f),
                end = Offset(size.width - 24f, size.height * 0.78f),
                strokeWidth = 2f
            )

            fun drawStroke(pts: List<Offset>, color: Color) {
                if (pts.size < 2) return
                val path = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    for (i in 1 until pts.size) {
                        val p = pts[i - 1]
                        val c = pts[i]
                        quadraticTo(p.x, p.y, (p.x + c.x) / 2f, (p.y + c.y) / 2f)
                    }
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            controller.strokes.forEach { (pts, col) -> drawStroke(pts, col) }
            if (activePoints.size >= 2) drawStroke(activePoints, inkColor)
        }
    }
}

@Composable
fun ColorDotPicker(
    colors: List<Color>,
    selected: Color,
    onSelect: (Color) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        colors.forEach { c ->
            val isSelected = c == selected
            Box(
                modifier = Modifier
                    .size(if (isSelected) 30.dp else 26.dp)
                    .clip(CircleShape)
                    .background(c)
                    .border(
                        width = if (isSelected) 3.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.4f),
                        shape = CircleShape
                    )
                    .clickable { onSelect(c) }
            )
        }
    }
}
