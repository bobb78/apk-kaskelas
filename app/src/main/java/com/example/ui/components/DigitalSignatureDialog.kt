package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.PdfSignatureData

private data class SignatureStroke(val points: List<Offset>)

@Composable
fun DigitalSignatureDialog(
    initialSignatures: PdfSignatureData,
    onDismiss: () -> Unit,
    onSaveSignatures: (PdfSignatureData) -> Unit,
    initialClassName: String = "Kas Kelas",
    onSaveClassName: ((String) -> Unit)? = null,
    initialSchoolName: String = "",
    onSaveAllDetails: ((signatures: PdfSignatureData, className: String, schoolName: String) -> Unit)? = null
) {
    var activeRoleTab by remember { mutableIntStateOf(0) } // 0 = Bendahara, 1 = Ketua Kelas
    var classNameInput by remember(initialClassName) {
        mutableStateOf(initialClassName)
    }
    var schoolNameInput by remember(initialSchoolName) {
        mutableStateOf(initialSchoolName)
    }
    var treasurerName by remember(initialSignatures) {
        mutableStateOf(initialSignatures.treasurerName)
    }
    var presidentName by remember(initialSignatures) {
        mutableStateOf(initialSignatures.presidentName)
    }

    val treasurerStrokes = remember { mutableStateListOf<SignatureStroke>() }
    val presidentStrokes = remember { mutableStateListOf<SignatureStroke>() }
    var treasurerBitmapCleared by remember(initialSignatures) { mutableStateOf(false) }
    var presidentBitmapCleared by remember(initialSignatures) { mutableStateOf(false) }
    var treasurerPadSize by remember { mutableStateOf(IntSize(400, 200)) }
    var presidentPadSize by remember { mutableStateOf(IntSize(400, 200)) }

    var currentDragPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 520.dp)
                .testTag("digital_signature_dialog"),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Draw,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Tanda Tangan Digital PDF",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Rounded.Close, contentDescription = "Tutup")
                    }
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf("Bendahara", "Ketua Kelas").forEachIndexed { idx, label ->
                        SegmentedButton(
                            selected = activeRoleTab == idx,
                            onClick = {
                                activeRoleTab = idx
                                currentDragPoints = emptyList()
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2),
                            modifier = Modifier.testTag("signature_tab_$idx")
                        ) {
                            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (onSaveAllDetails != null || onSaveClassName != null) {
                    OutlinedTextField(
                        value = classNameInput,
                        onValueChange = { classNameInput = it },
                        label = { Text("Nama Kelas (tampil di Laporan & Kwitansi)") },
                        placeholder = { Text("Misal: XII IPA 2") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("signature_class_name_input")
                    )
                }
                if (onSaveAllDetails != null) {
                    OutlinedTextField(
                        value = schoolNameInput,
                        onValueChange = { schoolNameInput = it },
                        label = { Text("Nama Sekolah (Opsional)") },
                        placeholder = { Text("Misal: SMA Negeri 1") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("signature_school_name_input")
                    )
                }

                val isTreasurer = activeRoleTab == 0
                OutlinedTextField(
                    value = if (isTreasurer) treasurerName else presidentName,
                    onValueChange = { if (isTreasurer) treasurerName = it else presidentName = it },
                    label = { Text(if (isTreasurer) "Nama Bendahara" else "Nama Ketua Kelas") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("signature_name_input")
                )

                Text(
                    text = "Goreskan tanda tangan ${if (isTreasurer) "Bendahara" else "Ketua Kelas"} pada kotak di bawah:",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val activeStrokes = if (isTreasurer) treasurerStrokes else presidentStrokes
                val savedBitmapForTab = if (isTreasurer) {
                    if (!treasurerBitmapCleared) initialSignatures.treasurerSignature else null
                } else {
                    if (!presidentBitmapCleared) initialSignatures.presidentSignature else null
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .border(
                            BorderStroke(1.2.dp, Color(0xFF94A3B8)),
                            RoundedCornerShape(14.dp)
                        )
                        .onSizeChanged { sz ->
                            if (sz.width > 0 && sz.height > 0) {
                                if (isTreasurer) treasurerPadSize = sz else presidentPadSize = sz
                            }
                        }
                        .pointerInput(activeRoleTab) {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    currentDragPoints = listOf(startOffset)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentDragPoints = currentDragPoints + change.position
                                },
                                onDragEnd = {
                                    if (currentDragPoints.size >= 2) {
                                        activeStrokes.add(SignatureStroke(currentDragPoints))
                                    }
                                    currentDragPoints = emptyList()
                                },
                                onDragCancel = {
                                    currentDragPoints = emptyList()
                                }
                            )
                        }
                        .testTag("signature_canvas_pad")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Explicit white paper background + light baseline guide even in Dark Mode
                        drawRect(color = Color.White)
                        drawLine(
                            color = Color(0xFFCBD5E1),
                            start = Offset(24f, size.height * 0.78f),
                            end = Offset(size.width - 24f, size.height * 0.78f),
                            strokeWidth = 2f
                        )

                        fun drawStrokeList(points: List<Offset>) {
                            if (points.size < 2) return
                            val composePath = androidx.compose.ui.graphics.Path().apply {
                                moveTo(points.first().x, points.first().y)
                                for (i in 1 until points.size) {
                                    lineTo(points[i].x, points[i].y)
                                }
                            }
                            drawPath(
                                path = composePath,
                                color = Color(0xFF001D36),
                                style = Stroke(
                                    width = 5f,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }

                        activeStrokes.forEach { stroke -> drawStrokeList(stroke.points) }
                        drawStrokeList(currentDragPoints)
                    }

                    if (savedBitmapForTab != null && !savedBitmapForTab.isRecycled && activeStrokes.isEmpty() && currentDragPoints.isEmpty()) {
                        Image(
                            bitmap = savedBitmapForTab.asImageBitmap(),
                            contentDescription = "Tanda tangan tersimpan",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                        )
                    } else if (activeStrokes.isEmpty() && currentDragPoints.isEmpty()) {
                        Text(
                            text = "Tulis tanda tangan di sini",
                            fontSize = 12.sp,
                            color = Color(0xFF64748B),
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            activeStrokes.clear()
                            currentDragPoints = emptyList()
                            if (isTreasurer) treasurerBitmapCleared = true else presidentBitmapCleared = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("clear_signature_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ulangi", fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            val tBmp = if (treasurerStrokes.isNotEmpty()) {
                                renderStrokesToBitmap(treasurerStrokes, treasurerPadSize)
                            } else if (treasurerBitmapCleared) {
                                null
                            } else {
                                initialSignatures.treasurerSignature
                            }
                            val pBmp = if (presidentStrokes.isNotEmpty()) {
                                renderStrokesToBitmap(presidentStrokes, presidentPadSize)
                            } else if (presidentBitmapCleared) {
                                null
                            } else {
                                initialSignatures.presidentSignature
                            }
                            val cleanClass = classNameInput.trim().ifBlank { "Kas Kelas" }
                            val cleanSchool = schoolNameInput.trim()
                            val updatedSigs = PdfSignatureData(
                                treasurerName = treasurerName.trim().ifBlank { "Bendahara Kelas" },
                                treasurerSignature = tBmp,
                                presidentName = presidentName.trim().ifBlank { "Ketua Kelas" },
                                presidentSignature = pBmp
                            )
                            if (onSaveAllDetails != null) {
                                onSaveAllDetails(updatedSigs, cleanClass, cleanSchool)
                            } else {
                                onSaveClassName?.invoke(cleanClass)
                                onSaveSignatures(updatedSigs)
                            }
                        },
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("save_signatures_button"),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sertakan di PDF", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private fun renderStrokesToBitmap(
    strokes: List<SignatureStroke>,
    padSize: IntSize
): Bitmap? {
    if (strokes.isEmpty()) return null
    val w = padSize.width.coerceAtLeast(300)
    val h = padSize.height.coerceAtLeast(150)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#001D36")
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    strokes.forEach { stroke ->
        if (stroke.points.size >= 2) {
            val path = Path()
            path.moveTo(stroke.points.first().x, stroke.points.first().y)
            for (i in 1 until stroke.points.size) {
                path.lineTo(stroke.points[i].x, stroke.points[i].y)
            }
            canvas.drawPath(path, paint)
        }
    }
    return bmp
}
