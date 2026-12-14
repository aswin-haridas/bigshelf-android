package com.bigshelf.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.GestureDetector
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ZoomState
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.bigshelf.app.ui.theme.Neutral
import com.bigshelf.app.ui.theme.BsWeight
import com.bigshelf.app.state.UploadStore
import com.bigshelf.app.ui.components.BsButton
import com.bigshelf.app.ui.components.BsIconButton
import com.bigshelf.app.ui.components.bsClickable
import com.bigshelf.app.ui.components.toast
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsShapes
import com.bigshelf.app.ui.theme.BsText
import java.io.File

@Composable
internal fun CameraScreen(onBack: () -> Unit) {
    var front by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(granted()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LaunchedEffect(Unit) { if (!allowed) permission.launch(Manifest.permission.CAMERA) }
    LifecycleResumeEffect(Unit) {
        allowed = granted()
        onPauseOrDispose {}
    }

    Column(
        Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (allowed) {
            Viewfinder(front, { front = !front }, onBack)
        } else {
            CameraHeader(onBack)
            Spacer(Modifier.weight(1f))
            Text("Allow camera access to take photos.", style = BsText.Sm)
            Spacer(Modifier.height(16.dp))
            BsButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
            }) { Text("Open settings") }
        }
    }
}

private fun Modifier.cameraButton(active: Boolean = false) =
    background(if (active) Color.DarkGray else Neutral.N700, BsShapes.Full)

@Composable
private fun CameraHeader(onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().height(56.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BsIconButton(BsIcons.ArrowLeft, "Back", onBack, Modifier.size(52.dp).cameraButton(), iconSize = 24.dp)
        actions()
    }
}

@Composable
private fun ColumnScope.Viewfinder(
    front: Boolean,
    switchLens: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val main = ContextCompat.getMainExecutor(context)
    val camera = remember {
        LifecycleCameraController(context).apply { setEnabledUseCases(CameraController.IMAGE_CAPTURE) }
    }
    val folder = remember { File(context.cacheDir, "captures") }
    var preview by remember { mutableStateOf<PreviewView?>(null) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var lockRequested by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var switchable by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf<ZoomState?>(null) }
    val changeLens by rememberUpdatedState {
        if (switchable && !capturing) {
            lockRequested = false
            focusPoint = null
            flash = false
            zoom = null
            switchLens()
        }
    }
    DisposableEffect(owner, camera, front) {
        var active = true
        val observer = Observer<ZoomState> { zoom = it }
        camera.zoomState.observe(owner, observer)
        val init = camera.initializationFuture
        init.addListener({
            if (active) {
                try {
                    init.get()
                    val rear = camera.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                    val selfie = camera.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                    switchable = rear && selfie
                    camera.cameraSelector = if (front || !rear) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                    camera.bindToLifecycle(owner)
                    hasFlash = camera.cameraInfo?.hasFlashUnit() == true
                } catch (_: Exception) {
                    failed = true
                }
            }
        }, main)
        onDispose {
            active = false
            camera.zoomState.removeObserver(observer)
            camera.unbind()
        }
    }

    LifecycleResumeEffect(camera) {
        onPauseOrDispose {
            lockRequested = false
            focusPoint = null
        }
    }
    DisposableEffect(lockRequested, camera) {
        val control = camera.cameraControl
        val view = preview
        var active = true
        if (lockRequested && control != null && view != null) {
            val target = focusPoint ?: Offset(view.width / 2f, view.height / 2f)
            val point = view.meteringPointFactory.createPoint(target.x, target.y)
            val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF)
                .disableAutoCancel().build()
            if (camera.cameraInfo?.isFocusMeteringSupported(action) == true) {
                camera.isTapToFocusEnabled = false
                val result = control.startFocusAndMetering(action)
                result.addListener({
                    if (active) {
                        locked = runCatching { result.get().isFocusSuccessful }.getOrDefault(false)
                        if (!locked) {
                            lockRequested = false
                            toast.info("Couldn't lock focus. Try another spot.")
                        }
                    }
                }, main)
            } else {
                lockRequested = false
                toast.info("Focus lock unavailable on this lens")
            }
        }
        val requested = lockRequested
        onDispose {
            active = false
            if (requested) {
                control?.cancelFocusAndMetering()
                camera.isTapToFocusEnabled = true
                locked = false
            }
        }
    }

    fun capture() {
        capturing = true
        folder.mkdirs()
        val file = File(folder, "IMG_${System.currentTimeMillis()}.jpg")
        fun fail() {
            file.delete()
            capturing = false
            toast.error("Couldn't take photo")
        }
        try {
            camera.imageCaptureFlashMode = if (flash && hasFlash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
            camera.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), main,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        capturing = false
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.captures", file)
                        UploadStore.start(listOf(uri))
                    }
                    override fun onError(exception: ImageCaptureException) = fail()
                })
        } catch (_: IllegalStateException) {
            fail()
        }
    }
    CameraHeader(onBack) {
        BsIconButton(
            if (flash) BsIcons.Lightning else BsIcons.LightningSlash,
            if (flash) "Disable flash" else "Enable flash",
            onClick = { flash = !flash },
            modifier = Modifier.size(52.dp).cameraButton(flash),
            enabled = hasFlash && !capturing,
            iconSize = 24.dp,
        )
    }
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(3f / 4f).clip(BsShapes.Xl).background(Color.Black), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { PreviewView(it).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    controller = camera
                    preview = this
                    val taps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
                        override fun onSingleTapUp(e: MotionEvent): Boolean {
                            if (!lockRequested) focusPoint = Offset(e.x, e.y)
                            return false
                        }
                        override fun onDoubleTap(e: MotionEvent): Boolean {
                            changeLens()
                            return true
                        }
                    })
                    setOnTouchListener { _, event ->
                        taps.onTouchEvent(event)
                        // Let PreviewView handle tap-to-focus and pinch zoom.
                        false
                    }
                } },
                modifier = Modifier.fillMaxSize(),
            )
            if (failed) Text("Camera unavailable")
            if (lockRequested) {
                Text(
                    if (locked) "Focus locked" else "Focusing…",
                    Modifier.align(Alignment.TopCenter).padding(top = 16.dp)
                        .background(Color.Black.copy(alpha = 0.7f), BsShapes.Full)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    style = BsText.Sm,
                )
            }
        }
    }
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 600
    Row(
        Modifier.widthIn(max = 400.dp).fillMaxWidth()
            .padding(top = 12.dp, bottom = if (compact) 12.dp else 56.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ratio = zoom?.zoomRatio ?: 1f
        Box(
            Modifier.size(64.dp).clip(BsShapes.Full).cameraButton()
                .bsClickable(enabled = !capturing && (zoom?.maxZoomRatio ?: 1f) > 1f, role = Role.Button) {
                    val max = zoom?.maxZoomRatio ?: return@bsClickable
                    camera.setZoomRatio(if (ratio > 1.01f) 1f else minOf(2f, max))
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("%.1f×".format(ratio), style = BsText.Base.copy(fontWeight = BsWeight.Semibold))
        }
        Canvas(
            Modifier.size(144.dp, 72.dp).clip(BsShapes.Full)
                .background(if (capturing) Color.Gray else Neutral.N300)
                .semantics { contentDescription = "Take photo" }
                .bsClickable(enabled = !capturing && !failed && zoom != null, role = Role.Button) {
                    capture()
                },
        ) {
            for (x in -1..1) for (y in listOf(-1, 1)) {
                drawCircle(Color.DarkGray, 3.dp.toPx(), center + Offset(x * 13.dp.toPx(), y * 6.dp.toPx()))
            }
        }
        BsIconButton(
            if (locked) BsIcons.Lock else BsIcons.LockOpen,
            if (lockRequested) "Unlock focus" else "Lock focus",
            onClick = { lockRequested = !lockRequested },
            modifier = Modifier.size(64.dp).cameraButton(lockRequested),
            enabled = zoom != null && !capturing && !failed,
            iconSize = 24.dp,
        )
    }
}
