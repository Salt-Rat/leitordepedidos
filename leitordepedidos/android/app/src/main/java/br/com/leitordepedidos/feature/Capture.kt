package br.com.leitordepedidos.feature

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.view.MotionEvent
import android.util.Size
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import br.com.leitordepedidos.domain.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File

@Composable
fun Capture(onRead: (Reading) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val executor = remember { ContextCompat.getMainExecutor(context) }
    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var alive by remember { mutableStateOf(true) }
    var torch by remember { mutableStateOf(false) }

    DisposableEffect(owner) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            if (alive) {
                try {
                    provider = future.get()
                    val preview = Preview.Builder().build()
                    preview.setSurfaceProvider(previewView.surfaceProvider)
                    val resolution = ResolutionSelector.Builder().setResolutionStrategy(
                        ResolutionStrategy(Size(1600, 1200), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                    ).build()
                    val still = ImageCapture.Builder().setResolutionSelector(resolution)
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                    camera = provider!!.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, still)
                    capture = still
                    previewView.setOnTouchListener { view, event ->
                        if (event.action == MotionEvent.ACTION_UP) {
                            view.performClick()
                            camera?.cameraControl?.startFocusAndMetering(
                                FocusMeteringAction.Builder(previewView.meteringPointFactory.createPoint(event.x, event.y)).build())
                        }
                        true
                    }
                } catch (_: Exception) { error = "Câmera indisponível. Use o cadastro manual." }
            }
        }, executor)
        onDispose {
            alive = false
            provider?.unbindAll()
            recognizer.close()
        }
    }

    fun read(image: Bitmap) {
        busy = true
        error = ""
        recognizer.process(InputImage.fromBitmap(image, 0)).addOnCompleteListener { task ->
            if (alive) {
                busy = false
                if (!task.isSuccessful) error = "Não foi possível ler. Tente outra foto."
                else {
                    val lines = task.result.textBlocks.flatMap { it.lines }
                    val located = lines.mapNotNull { line ->
                        line.boundingBox?.let { LocatedLine(line.text, it.left, it.top, it.right, it.bottom) }
                    }
                    val reading = LocalReceiptReader.parse(if (located.isEmpty()) task.result.text else receiptText(located))
                    if (hasSideBySideDestinations(located) || reading.choices.size > 1)
                        error = "Mais de um endereço. Recorte a nota desejada ou tire outra foto."
                    else if ("SEM_ENDERECO" in reading.alerts) error = "Endereço não localizado. Aproxime, gire ou digite."
                    else onRead(reading)
                }
            }
        }
    }

    Box(Modifier.fillMaxWidth().height(330.dp)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        bitmap?.let { Image(it.asImageBitmap(), "Foto do pedido", Modifier.fillMaxSize()) }
    }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (bitmap == null) {
        Button(enabled = capture != null && !busy, onClick = {
            val still = capture ?: return@Button
            busy = true
            error = ""
            still.targetRotation = previewView.display.rotation
            val file = try { File.createTempFile("cupom-", ".jpg", context.cacheDir) }
            catch (_: Exception) { busy = false; error = "Sem espaço para fotografar."; return@Button }
            still.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), executor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                        val image = try { if (alive) loadPhoto(file) else null } catch (_: Exception) { null }
                        finally { file.delete() }
                        if (alive) {
                            bitmap = image
                            busy = false
                            if (image == null) error = "Foto indisponível. Tente novamente."
                            else read(image)
                        }
                    }
                    override fun onError(exception: ImageCaptureException) {
                        file.delete()
                        if (alive) { busy = false; error = "Falha ao tirar foto. Tente novamente." }
                    }
                })
        }) { Text("Tirar foto") }
        if (camera?.cameraInfo?.hasFlashUnit() == true) TextButton(onClick = {
            torch = !torch
            camera?.cameraControl?.enableTorch(torch)
        }) { Text(if (torch) "Apagar lanterna" else "Acender lanterna") }
    } else {
        TextButton(enabled = !busy, onClick = {
            val image = bitmap ?: return@TextButton
            val rotated = Bitmap.createBitmap(image, 0, 0, image.width, image.height, Matrix().apply { postRotate(90f) }, true)
            bitmap = rotated
            read(rotated)
        }) { Text("Girar e reler") }
        Row {
            listOf(false, true).forEach { right ->
                TextButton(enabled = !busy, onClick = {
                    val image = bitmap ?: return@TextButton
                    val half = image.width / 2
                    if (half == 0) return@TextButton
                    read(Bitmap.createBitmap(image, if (right) half else 0, 0,
                        if (right) image.width - half else half, image.height))
                }) { Text(if (right) "Ler lado direito" else "Ler lado esquerdo") }
            }
        }
        TextButton(enabled = !busy, onClick = { bitmap = null; error = "" }) { Text("Repetir foto") }
    }
    TextButton(onClick = close) { Text("Voltar aos pedidos") }
}

private fun loadPhoto(file: File): Bitmap? {
    val exif = androidx.exifinterface.media.ExifInterface(file)
    val source = BitmapFactory.decodeFile(file.absolutePath) ?: return null
    val matrix = Matrix()
    if (exif.isFlipped) matrix.postScale(-1f, 1f)
    matrix.postRotate(exif.rotationDegrees.toFloat())
    return if (matrix.isIdentity) source else Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
}
