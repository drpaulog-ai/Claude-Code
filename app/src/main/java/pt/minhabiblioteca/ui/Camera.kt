package pt.minhabiblioteca.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import pt.minhabiblioteca.data.Isbn
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Pede a permissão da câmara e só mostra o conteúdo quando concedida. */
@Composable
private fun CameraPermission(modifier: Modifier, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }
    if (granted) {
        content()
    } else {
        Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("É preciso autorizar a câmara.")
            Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("Autorizar câmara") }
        }
    }
}

/** Pré-visualização da câmara traseira ligada aos casos de uso indicados. */
@Composable
private fun CameraPreview(modifier: Modifier, useCases: List<UseCase>) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(Unit) {
        onDispose { runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() } }
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                runCatching {
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        *(listOf<UseCase>(preview) + useCases).toTypedArray()
                    )
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}

/**
 * Lê códigos de barras EAN-13 / ISBN.
 * Chama onIsbn uma única vez; para voltar a ler, recrie o composable (ex.: com key()).
 */
@OptIn(ExperimentalGetImage::class)
@Composable
fun BarcodeScanner(onIsbn: (String) -> Unit, modifier: Modifier = Modifier) {
    CameraPermission(modifier) {
        val currentOnIsbn by rememberUpdatedState(onIsbn)
        val handled = remember { AtomicBoolean(false) }
        val executor = remember { Executors.newSingleThreadExecutor() }
        val scanner = remember {
            BarcodeScanning.getClient(
                BarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_UPC_A, Barcode.FORMAT_CODE_128)
                    .build()
            )
        }
        val analysis = remember {
            ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { a ->
                    a.setAnalyzer(executor) { proxy ->
                        val media = proxy.image
                        if (media == null || handled.get()) {
                            proxy.close()
                            return@setAnalyzer
                        }
                        val input = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                        scanner.process(input)
                            .addOnSuccessListener { codes ->
                                val isbn = codes.firstNotNullOfOrNull { c -> c.rawValue?.let { Isbn.to13(it) } }
                                if (isbn != null && handled.compareAndSet(false, true)) currentOnIsbn(isbn)
                            }
                            .addOnCompleteListener { proxy.close() }
                    }
                }
        }
        DisposableEffect(Unit) {
            onDispose {
                analysis.clearAnalyzer()
                executor.shutdown()
                scanner.close()
            }
        }
        CameraPreview(modifier, listOf(analysis))
    }
}

/**
 * Fotografa a capa e reconhece o texto (no próprio telemóvel, sem internet).
 * Devolve as linhas de texto ordenadas da maior para a menor letra
 * (o título e o autor costumam ser as maiores).
 */
@OptIn(ExperimentalGetImage::class)
@Composable
fun CoverReader(onLines: (List<String>) -> Unit, onError: (String) -> Unit, modifier: Modifier = Modifier) {
    CameraPermission(modifier) {
        val context = LocalContext.current
        val currentOnLines by rememberUpdatedState(onLines)
        val currentOnError by rememberUpdatedState(onError)
        var busy by remember { mutableStateOf(false) }
        val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
        val capture = remember {
            ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
        }
        DisposableEffect(Unit) { onDispose { recognizer.close() } }

        Box(modifier) {
            CameraPreview(Modifier.fillMaxSize(), listOf(capture))
            if (busy) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                ExtendedFloatingActionButton(
                    onClick = {
                        busy = true
                        capture.takePicture(
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(image: ImageProxy) {
                                    val media = image.image
                                    if (media == null) {
                                        image.close(); busy = false
                                        currentOnError("Não foi possível obter a imagem.")
                                        return
                                    }
                                    val input = InputImage.fromMediaImage(media, image.imageInfo.rotationDegrees)
                                    recognizer.process(input)
                                        .addOnSuccessListener { text ->
                                            val lines = text.textBlocks
                                                .flatMap { it.lines }
                                                .map { it.text.trim() to (it.boundingBox?.height() ?: 0) }
                                                .filter { (t, _) -> t.count(Char::isLetter) >= 2 }
                                                .sortedByDescending { it.second }
                                                .map { it.first }
                                                .distinct()
                                            if (lines.isEmpty()) currentOnError("Não encontrei texto na capa. Tente com mais luz e a capa a encher o ecrã.")
                                            else currentOnLines(lines)
                                        }
                                        .addOnFailureListener { currentOnError("Erro a ler o texto da capa.") }
                                        .addOnCompleteListener {
                                            image.close()
                                            busy = false
                                        }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    busy = false
                                    currentOnError("Erro ao fotografar: ${exception.message}")
                                }
                            }
                        )
                    },
                    icon = { Icon(Icons.Filled.PhotoCamera, null) },
                    text = { Text("Fotografar capa") },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(12.dp)
                )
            }
        }
    }
}
