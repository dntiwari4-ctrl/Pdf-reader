package com.docucraft.pdf.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docucraft.pdf.data.ToolRoute
import com.docucraft.pdf.ui.theme.BrandCrimson
import com.docucraft.pdf.ui.theme.BrandIndigo
import com.docucraft.pdf.ui.theme.CautionAmber
import com.docucraft.pdf.ui.theme.ToolPurple
import com.docucraft.pdf.ui.theme.ToolSlate
import com.docucraft.pdf.ui.theme.ToolTeal
import com.docucraft.pdf.ui.theme.VerifiedEmerald

private data class ToolCardItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val color: Color,
    val route: ToolRoute? = null,
    val onCustomClick: (() -> Unit)? = null
)

@Composable
fun ToolsScreen(
    onNavigate: (ToolRoute) -> Unit,
    onCreateSamplePdf: () -> Unit
) {
    val sections = listOf(
        "Read, Edit & Scan" to listOf(
            ToolCardItem("Read PDF", "Zoom, night mode, TTS", Icons.Rounded.PictureAsPdf, BrandCrimson, ToolRoute.READER),
            ToolCardItem("Edit & Annotate", "Text, draw, highlight, redact", Icons.Rounded.Edit, BrandIndigo, ToolRoute.EDITOR),
            ToolCardItem("Scan to PDF", "Camera & enhance filters", Icons.Rounded.DocumentScanner, ToolTeal, ToolRoute.SCAN),
            ToolCardItem("Sample PDF", "Generate demo file", Icons.Rounded.AutoAwesome, ToolPurple, onCustomClick = onCreateSamplePdf)
        ),
        "Digital Signatures & Security" to listOf(
            ToolCardItem("Add Signature", "PKCS#7 cert & drawn ink", Icons.Rounded.Draw, VerifiedEmerald, ToolRoute.SIGN),
            ToolCardItem("Verify Signature", "Check hash & tampering", Icons.Rounded.VerifiedUser, ToolTeal, ToolRoute.VERIFY),
            ToolCardItem("Unlock Password", "Remove PDF password", Icons.Rounded.LockOpen, CautionAmber, ToolRoute.UNLOCK),
            ToolCardItem("Protect / Lock", "AES-128 & permissions", Icons.Rounded.Lock, BrandCrimson, ToolRoute.PROTECT)
        ),
        "Convert Formats" to listOf(
            ToolCardItem("Image to PDF", "JPG/PNG → multi-page PDF", Icons.Rounded.Image, BrandIndigo, ToolRoute.IMAGE_TO_PDF),
            ToolCardItem("PDF to Image", "PNG/JPEG + ZIP export", Icons.Rounded.Collections, ToolTeal, ToolRoute.PDF_TO_IMAGE),
            ToolCardItem("PDF to Word", "Export editable .docx", Icons.Rounded.Description, ToolPurple, ToolRoute.PDF_TO_WORD),
            ToolCardItem("Word to PDF", ".docx / .txt → PDF", Icons.Rounded.PictureAsPdf, BrandCrimson, ToolRoute.WORD_TO_PDF)
        ),
        "Optimize & Organize" to listOf(
            ToolCardItem("Compress PDF", "Shrink size cleanly", Icons.Rounded.Compress, BrandCrimson, ToolRoute.COMPRESS),
            ToolCardItem("Merge PDFs", "Combine multiple files", Icons.Rounded.Merge, BrandIndigo, ToolRoute.MERGE),
            ToolCardItem("Split PDF", "Extract ranges or chunks", Icons.Rounded.CallSplit, CautionAmber, ToolRoute.SPLIT),
            ToolCardItem("Organize Pages", "Rotate, reorder, delete", Icons.Rounded.RotateRight, ToolTeal, ToolRoute.ORGANIZE),
            ToolCardItem("Watermark", "Stamp diagonal text", Icons.Rounded.BrandingWatermark, ToolPurple, ToolRoute.WATERMARK),
            ToolCardItem("Page Numbers", "Headers & footers", Icons.Rounded.FormatListNumbered, BrandIndigo, ToolRoute.PAGE_NUMBERS),
            ToolCardItem("Metadata Editor", "Title, author, keywords", Icons.Rounded.Info, ToolSlate, ToolRoute.METADATA),
            ToolCardItem("Extract Text", "View, copy & export .txt", Icons.Rounded.TextSnippet, VerifiedEmerald, ToolRoute.EXTRACT_TEXT)
        )
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 18.dp, vertical = 18.dp)
            ) {
                Text("PDF Tools", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    "All tools run locally on your device",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        sections.forEach { (sectionTitle, tools) ->
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        sectionTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp, bottom = 10.dp)
                    )
                    tools.chunked(2).forEachIndexed { rowIdx, pair ->
                        if (rowIdx > 0) Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { tool ->
                                ToolTileCard(
                                    item = tool,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (tool.onCustomClick != null) {
                                            tool.onCustomClick.invoke()
                                        } else {
                                            tool.route?.let(onNavigate)
                                        }
                                    }
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolTileCard(
    item: ToolCardItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(item.color.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(item.icon, contentDescription = null, tint = item.color, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                item.subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
