package com.samadhaansetu.ui.report

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.samadhaansetu.R
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF111827)
private val Muted = Color(0xFF6B7280)
private val Danger = Color(0xFFB91C1C)
private val ChipBg = Color(0xFFF3F4F6)

/** Downscale to 1280w + JPEG q75 (the mobile row of the image-pipeline table). */
fun compressProof(src: File, dst: File, maxDim: Int = 1280, quality: Int = 75) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(src.absolutePath, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val bmp = BitmapFactory.decodeFile(src.absolutePath, opts) ?: return
    val scale = maxDim.toFloat() / maxOf(bmp.width, bmp.height).toFloat()
    val small = if (scale < 1f) {
        Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
    } else {
        bmp
    }
    FileOutputStream(dst).use { small.compress(Bitmap.CompressFormat.JPEG, quality, it) }
    if (small !== bmp) bmp.recycle()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(vm: ReportViewModel) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val state by vm.state.collectAsState()
    val snacks = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.events.collect { snacks.showSnackbar(it) } }

    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var cameraAsked by remember { mutableStateOf(false) }
    val camLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraGranted = granted
        cameraAsked = true
    }
    LaunchedEffect(Unit) {
        if (!cameraGranted) camLauncher.launch(Manifest.permission.CAMERA)
    }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()?.let { vm.onTitle(it) }
    }

    val previewView = remember { PreviewView(context) }
    var capture: ImageCapture? by remember { mutableStateOf(null) }
    var cameraError by remember { mutableStateOf(false) }
    LaunchedEffect(cameraGranted) {
        if (!cameraGranted) return@LaunchedEffect
        try {
            val provider = withContext(Dispatchers.IO) {
                ProcessCameraProvider.getInstance(context).get()
            }
            val preview = Preview.Builder().build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val ic = ImageCapture.Builder().build()
            provider.unbindAll()
            provider.bindToLifecycle(
                lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, ic,
            )
            capture = ic
        } catch (e: Exception) {
            cameraError = true
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            }
        }
    }

    var menuOpen by remember { mutableStateOf(false) }

    Scaffold(snackbarHost = { SnackbarHost(snacks) }) { inner ->
        Column(
            modifier = Modifier.fillMaxSize().padding(inner).padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(stringResource(R.string.report), fontSize = 20.sp, color = Ink)

            OutlinedTextField(
                value = state.title,
                onValueChange = vm::onTitle,
                label = { Text("Title (10-200)") },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                                )
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, state.speechLang)
                            }
                            runCatching { speechLauncher.launch(intent) }
                        },
                    ) { Icon(Icons.Filled.Mic, contentDescription = "Dictate title") }
                },
                isError = state.title.isNotEmpty() && !state.titleValid,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                    .testTag("titleField"),
            )
            if (state.title.isNotEmpty() && !state.titleValid) {
                Text("Title needs 10+ characters", fontSize = 12.sp, color = Danger)
            }

            OutlinedTextField(
                value = state.description,
                onValueChange = vm::onDescription,
                label = { Text("Description (optional)") },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )

            ExposedDropdownMenuBox(
                expanded = menuOpen,
                onExpandedChange = { menuOpen = it },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                OutlinedTextField(
                    value = state.category,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Category") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(menuOpen) },
                    modifier = Modifier.fillMaxWidth().menuAnchor(),
                )
                ExposedDropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    listOf("governance", "livelihood").forEach { c ->
                        DropdownMenuItem(
                            text = { Text(c) },
                            onClick = { vm.onCategory(c); menuOpen = false },
                        )
                    }
                }
            }

            if (!cameraGranted) {
                Text(
                    "Camera is needed for the proof photo - grant it when asked.",
                    fontSize = 12.sp,
                    color = Muted,
                    modifier = Modifier.padding(top = 12.dp),
                )
            } else if (cameraError) {
                Text(
                    "Camera unavailable on this device - you can still submit.",
                    fontSize = 12.sp,
                    color = Muted,
                    modifier = Modifier.padding(top = 12.dp),
                )
            } else {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxWidth().height(200.dp)
                        .padding(top = 12.dp),
                )
                Button(
                    onClick = {
                        val ic = capture ?: return@Button
                        val raw = File.createTempFile("raw", ".jpg", context.cacheDir)
                        ic.takePicture(
                            ImageCapture.OutputFileOptions.Builder(raw).build(),
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(out: ImageCapture.OutputFileResults) {
                                    val dst = vm.outboxFile()
                                    runCatching { compressProof(raw, dst) }
                                    raw.delete()
                                    if (dst.exists()) vm.onPhoto(dst.absolutePath)
                                }

                                override fun onError(e: ImageCaptureException) {
                                    cameraError = true
                                }
                            },
                        )
                    },
                    enabled = capture != null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Ink, contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        .testTag("shutterButton"),
                ) {
                    Text(if (state.photoPath == null) "Shutter" else "Retake")
                }
            }

            Surface(
                color = ChipBg,
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.padding(top = 12.dp).testTag("districtChip"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text("📍 ${state.district ?: "Locating…"} · Auto", fontSize = 14.sp, color = Ink)
                }
            }
            if (state.lat != null) {
                Text("${state.lat}, ${state.lon}", fontSize = 12.sp, color = Muted)
            }

            Button(
                onClick = vm::submit,
                enabled = state.titleValid && !state.submitting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Ink, contentColor = Color.White,
                ),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(top = 0.dp)
                    .testTag("submitButton"),
            ) {
                Text(stringResource(R.string.submit), fontSize = 16.sp)
            }

            val failed by vm.failedCount.collectAsState(initial = 0)
            if (failed > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) {
                    Text(
                        "$failed failed to send",
                        fontSize = 14.sp,
                        color = Danger,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = vm::retrySync,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Ink, contentColor = Color.White,
                        ),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text("Retry", fontSize = 14.sp)
                    }
                }
            }
        }
    }
}
