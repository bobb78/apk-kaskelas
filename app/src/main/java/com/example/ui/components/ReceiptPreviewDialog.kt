package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.IndonesianTerbilang
import com.example.data.KasReceiptExporter
import com.example.data.PdfSignatureData
import com.example.data.TransactionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ReceiptPreviewDialog(
    transaction: TransactionEntity,
    classNameLabel: String,
    signatures: PdfSignatureData,
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit,
    schoolName: String = "",
    tahunAjaran: String = ""
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var previewBitmap by remember(transaction.id, transaction.receiptNumber, classNameLabel, schoolName, tahunAjaran, signatures) {
        mutableStateOf<Bitmap?>(null)
    }
    var isBusy by remember { mutableStateOf(false) }

    LaunchedEffect(transaction.id, transaction.receiptNumber, classNameLabel, schoolName, tahunAjaran, signatures) {
        previewBitmap = withContext(Dispatchers.IO) {
            runCatching {
                val bmp = Bitmap.createBitmap(
                    KasReceiptExporter.PNG_WIDTH_PX,
                    KasReceiptExporter.PNG_HEIGHT_PX,
                    Bitmap.Config.ARGB_8888
                )
                val canvas = Canvas(bmp)
                canvas.save()
                canvas.scale(
                    KasReceiptExporter.PNG_WIDTH_PX / KasReceiptExporter.A5_WIDTH_PT.toFloat(),
                    KasReceiptExporter.PNG_HEIGHT_PX / KasReceiptExporter.A5_HEIGHT_PT.toFloat()
                )
                KasReceiptExporter.drawReceiptScene(canvas, transaction, classNameLabel, signatures, schoolName, tahunAjaran)
                canvas.restore()
                bmp
            }.getOrNull()
        }
    }

    val safeFileSlug = remember(transaction.receiptNumber, transaction.id) {
        transaction.receiptNumber.ifBlank { "KK_${transaction.id}" }.replace('/', '_')
    }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            isBusy = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            KasReceiptExporter.writeReceiptPdfToStream(out, transaction, classNameLabel, signatures, schoolName, tahunAjaran)
                        } ?: error("Gagal membuka berkas")
                    }.isSuccess
                }
                isBusy = false
                onShowMessage(if (ok) "Kwitansi PDF A5 berhasil disimpan." else "Gagal menyimpan kwitansi PDF.")
            }
        }
    }

    val savePngLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        if (uri != null) {
            isBusy = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val file = KasReceiptExporter.exportReceiptPngToCache(
                            context,
                            transaction,
                            classNameLabel,
                            signatures,
                            schoolName,
                            tahunAjaran
                        )
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            file.inputStream().use { inp -> inp.copyTo(out) }
                        } ?: error("Gagal membuka berkas")
                    }.isSuccess
                }
                isBusy = false
                onShowMessage(if (ok) "Kwitansi gambar PNG berhasil disimpan." else "Gagal menyimpan kwitansi PNG.")
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .widthIn(max = 560.dp)
                .testTag("receipt_preview_dialog"),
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
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Kwitansi Resmi • ${transaction.receiptNumber.ifBlank { "Draft" }}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = IndonesianTerbilang.toRupiahTerbilang(transaction.amount),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Tutup")
                    }
                }

                // Visual PNG A5 Preview (explicit light background)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(KasReceiptExporter.A5_WIDTH_PT / KasReceiptExporter.A5_HEIGHT_PT.toFloat())
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewBitmap
                    if (bmp != null && !bmp.isRecycled) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Pratinjau Kwitansi ${transaction.receiptNumber}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            text = "Menyiapkan pratinjau kwitansi...",
                            fontSize = 12.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Nomor kwitansi ${transaction.receiptNumber} unik per tahun dan tetap sama meski transaksi diedit. Tersedia palet terang PNG & PDF A5.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                // Share Buttons (PNG & PDF A5)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            isBusy = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        KasReceiptExporter.exportReceiptPngToCache(
                                            context,
                                            transaction,
                                            classNameLabel,
                                            signatures,
                                            schoolName,
                                            tahunAjaran
                                        )
                                    }
                                }
                                isBusy = false
                                res.onSuccess { file ->
                                    runCatching {
                                        KasReceiptExporter.shareReceiptFile(
                                            context = context,
                                            file = file,
                                            mimeType = "image/png",
                                            chooserTitle = "Bagikan Kwitansi ${transaction.receiptNumber} (PNG)"
                                        )
                                    }.onFailure {
                                        onShowMessage("Tidak ada aplikasi untuk membagikan gambar.")
                                    }
                                }.onFailure {
                                    onShowMessage("Gagal menyiapkan file PNG kwitansi.")
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("share_receipt_png_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Bagikan PNG", fontWeight = FontWeight.Bold, maxLines = 1)
                    }

                    Button(
                        enabled = !isBusy,
                        onClick = {
                            isBusy = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        KasReceiptExporter.exportReceiptPdfToCache(
                                            context,
                                            transaction,
                                            classNameLabel,
                                            signatures,
                                            schoolName,
                                            tahunAjaran
                                        )
                                    }
                                }
                                isBusy = false
                                res.onSuccess { file ->
                                    runCatching {
                                        KasReceiptExporter.shareReceiptFile(
                                            context = context,
                                            file = file,
                                            mimeType = "application/pdf",
                                            chooserTitle = "Bagikan Kwitansi ${transaction.receiptNumber} (PDF A5)"
                                        )
                                    }.onFailure {
                                        onShowMessage("Tidak ada aplikasi pembuka PDF.")
                                    }
                                }.onFailure {
                                    onShowMessage("Gagal menyiapkan file PDF A5 kwitansi.")
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("share_receipt_pdf_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Bagikan PDF A5", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }

                // Optional local save buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = {
                            runCatching { savePngLauncher.launch("Kwitansi_${safeFileSlug}.png") }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("save_receipt_png_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Simpan PNG", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = {
                            runCatching { savePdfLauncher.launch("Kwitansi_${safeFileSlug}_A5.pdf") }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("save_receipt_pdf_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Simpan PDF A5", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
    }
}
