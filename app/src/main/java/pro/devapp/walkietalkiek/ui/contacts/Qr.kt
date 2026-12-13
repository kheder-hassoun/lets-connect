package pro.devapp.walkietalkiek.ui.contacts

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import timber.log.Timber
import java.util.concurrent.Executors

/** Black-on-white QR bitmap (scanners need that contrast, whatever the app theme is). */
fun qrBitmap(text: String, size: Int = 768): Bitmap {
    val hints = mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
    val pixels = IntArray(size * size) { i -> if (matrix.get(i % size, i / size)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

/** Reads the text of the first QR code in the picture at [uri]; [onResult] gets null if there is none. */
fun scanQrFromImage(context: Context, uri: Uri, onResult: (String?) -> Unit) {
    val scanner = BarcodeScanning.getClient()
    runCatching { InputImage.fromFilePath(context, uri) }
        .onFailure {
            Timber.w(it, "could not open image")
            onResult(null)
        }
        .onSuccess { image ->
            scanner.process(image)
                .addOnSuccessListener { codes -> onResult(codes.firstNotNullOfOrNull { it.rawValue }) }
                .addOnFailureListener {
                    Timber.w(it, "image scan failed")
                    onResult(null)
                }
                .addOnCompleteListener { scanner.close() }
        }
}

/** Live camera preview that reports every QR code it sees. Camera permission must already be granted. */
@OptIn(ExperimentalGetImage::class)
@Composable
fun QrScannerView(onCode: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            val cameraProvider = future.get()
            provider = cameraProvider
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor) { proxy ->
                val media = proxy.image
                if (media == null) {
                    proxy.close()
                    return@setAnalyzer
                }
                scanner.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
                    .addOnSuccessListener { codes ->
                        codes.firstOrNull { it.format == Barcode.FORMAT_QR_CODE && it.rawValue != null }
                            ?.rawValue?.let(onCode)
                    }
                    .addOnCompleteListener { proxy.close() }
            }
            runCatching {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            }.onFailure { Timber.w(it, "camera bind failed") }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            provider?.unbindAll()
            executor.shutdown()
            scanner.close()
        }
    }
    AndroidView(factory = { previewView }, modifier = modifier)
}


/**
 * A shareable picture of a contact code: the QR on white with the device name underneath,
 * so the receiver knows whose it is when they find it in their gallery.
 */
fun qrShareBitmap(text: String, caption: String): Bitmap {
    val qr = qrBitmap(text, 720)
    val margin = 72
    val captionHeight = 120
    val out = Bitmap.createBitmap(qr.width + margin * 2, qr.height + margin * 2 + captionHeight, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    canvas.drawColor(android.graphics.Color.WHITE)
    canvas.drawBitmap(qr, margin.toFloat(), margin.toFloat(), null)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        textSize = 52f
        textAlign = android.graphics.Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    canvas.drawText(caption.take(30), out.width / 2f, (margin + qr.height + 40 + captionHeight / 2).toFloat(), paint)
    return out
}

/**
 * Opens the Android share sheet with the code as a PNG. The picture is written to the app's cache
 * and handed over through the FileProvider, so no storage permission is needed.
 */
fun shareQrImage(context: Context, text: String, caption: String, chooserTitle: String, message: String) {
    val dir = java.io.File(context.cacheDir, "qr").apply { mkdirs() }
    val file = java.io.File(dir, "lets-connect-code.png")
    runCatching {
        file.outputStream().use { qrShareBitmap(text, caption).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }.onFailure {
        Timber.w(it, "could not write QR image")
        return
    }
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        putExtra(android.content.Intent.EXTRA_TEXT, message)
        clipData = android.content.ClipData.newRawUri("", uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = android.content.Intent.createChooser(send, chooserTitle).apply {
        // Started from an application context in tests; from an activity this is harmless.
        if (context !is android.app.Activity) addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}
