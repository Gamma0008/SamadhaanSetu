package com.samadhaansetu.ui.detail

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.samadhaansetu.data.Challenge
import com.samadhaansetu.data.EscrowResp
import com.samadhaansetu.util.FENCE_M
import com.samadhaansetu.util.haversineM
import com.samadhaansetu.util.insideFence
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon

private val ErpInk = Color(0xFF111827)
private val ErpMuted = Color(0xFF6B7280)
private val ErpLine = Color(0xFFE5E7EB)
private val ErpOk = Color(0xFF166534)
private val ErpOkBg = Color(0xFFDCFCE7)
private val ErpBad = Color(0xFFB91C1C)
private val ErpBadBg = Color(0xFFFEE2E2)

private const val OSM_UA = "SamadhaanSetu/1.0 (contact@samadhaansetu.in)"

/**
 * Milestone proof + citizen confirm on the detail screen.
 *
 * Map: challenge marker + 500m fence circle + GPS proof marker.
 * Proof chain: CameraX capture -> presign -> R2 PUT (mock skipped) ->
 * POST /escrow/{id}/proof. Far proofs surface the server 422 in red.
 * Confirm: 2 distinct citizens within the fence release the milestone.
 */
@Composable
fun ProofSection(
    challenge: Challenge,
    escrow: EscrowResp?,
    state: DetailState,
    onProof: (n: Int, photo: File?) -> Unit,
    onConfirm: (n: Int, confirmerId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var proofN by remember { mutableStateOf("2") }
    var photoFile by remember { mutableStateOf<File?>(null) }
    var confirmN by remember { mutableStateOf("2") }
    var confirmerId by remember { mutableStateOf("citizen-01") }

    val gps = state.gps
    val fenceOk = gps != null && insideFence(
        gps.first, gps.second, challenge.lat, challenge.lon,
    )
    val distM = gps?.let {
        haversineM(it.first, it.second, challenge.lat, challenge.lon)
    }

    Column(modifier = modifier) {
        // Status pill: funded green once escrow locks (web parity).
        StatusPill(status = challenge.status)

        // Fence map.
        FenceMap(
            siteLat = challenge.lat,
            siteLon = challenge.lon,
            proofLat = gps?.first,
            proofLon = gps?.second,
        )
        Text(
            text = if (gps == null) {
                stringResource(R.string.waitingForGps)
            } else {
                stringResource(
                    R.string.fenceDistance,
                    "%.0f".format(distM ?: 0.0),
                    FENCE_M.toInt(),
                )
            },
            fontSize = 12.sp,
            color = when {
                gps == null -> ErpMuted
                fenceOk -> ErpOk
                else -> ErpBad
            },
            modifier = Modifier.testTag("fenceStatus"),
        )

        if (escrow == null) {
            Text(
                stringResource(R.string.noFunds),
                fontSize = 13.sp,
                color = ErpMuted,
            )
        } else {
            // Milestone states.
        escrow.milestones.forEach { m ->
            val label = when {
                m.verified -> stringResource(R.string.milestoneVerified, m.n)
                m.proof_key != null -> stringResource(R.string.milestoneProofPending, m.n)
                else -> stringResource(R.string.milestoneAwaitingProof, m.n)
            }
            Text(label, fontSize = 13.sp, color = ErpInk)
        }

        // Proof picker + submit.
        Text(stringResource(R.string.uploadProof), fontSize = 14.sp, color = ErpInk)
        ProofCamera(
            onCaptured = { photoFile = it },
            hasPhoto = photoFile != null,
        )
        Row {
            OutlinedTextField(
                value = proofN,
                onValueChange = { proofN = it.filter(Char::isDigit).take(1) },
                label = { Text(stringResource(R.string.milestoneN)) },
                singleLine = true,
                modifier = Modifier.width(110.dp).testTag("proofNField"),
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    scope.launch {
                        onProof(proofN.toIntOrNull() ?: 2, photoFile)
                    }
                },
                enabled = !state.proofBusy,
                colors = ButtonDefaults.buttonColors(containerColor = ErpInk),
                modifier = Modifier.testTag("submitProofButton"),
            ) {
                Text(stringResource(R.string.submitProof))
            }
        }
        state.proofResult?.let { r ->
            Text(
                stringResource(
                    R.string.proofAccepted,
                    "%.0f".format(r.distanceM),
                ) + if (r.putSkippedMock) {
                    " " + stringResource(R.string.mockPutSkipped)
                } else {
                    " " + stringResource(R.string.thumbNote)
                },
                fontSize = 13.sp,
                color = ErpOk,
                modifier = Modifier
                    .background(ErpOkBg, RoundedCornerShape(6.dp))
                    .padding(8.dp)
                    .testTag("proofOk"),
            )
        }
        state.proofError?.let { err ->
            Text(
                stringResource(R.string.mustBeWithin500m) + " ($err)",
                fontSize = 13.sp,
                color = ErpBad,
                modifier = Modifier
                    .background(ErpBadBg, RoundedCornerShape(6.dp))
                    .padding(8.dp)
                    .testTag("proofError"),
            )
        }

        // Citizen confirm quorum.
        Text(stringResource(R.string.confirmTitle), fontSize = 14.sp, color = ErpInk)
        Row {
            OutlinedTextField(
                value = confirmN,
                onValueChange = { confirmN = it.filter(Char::isDigit).take(1) },
                label = { Text(stringResource(R.string.milestoneN)) },
                singleLine = true,
                modifier = Modifier.width(110.dp).testTag("confirmNField"),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = confirmerId,
                onValueChange = { confirmerId = it.take(64) },
                label = { Text(stringResource(R.string.confirmerId)) },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("confirmerField"),
            )
        }
        Button(
            onClick = {
                scope.launch {
                    onConfirm(confirmN.toIntOrNull() ?: 2, confirmerId)
                }
            },
            enabled = !state.confirmBusy,
            colors = ButtonDefaults.buttonColors(containerColor = ErpInk),
            modifier = Modifier.testTag("confirmButton"),
        ) {
            Text(stringResource(R.string.confirm))
        }
        state.confirmResult?.let { r ->
            val msg = stringResource(R.string.confirmsCount, r.confirms) +
                if (r.released) " · " + stringResource(R.string.released) else ""
            Text(
                msg,
                fontSize = 13.sp,
                color = if (r.released) ErpOk else ErpInk,
                modifier = Modifier.testTag("confirmOk"),
            )
        }
        state.confirmError?.let { err ->
            Text(
                err,
                fontSize = 13.sp,
                color = ErpBad,
                modifier = Modifier.testTag("confirmError"),
            )
        }
        }
    }
}

@Composable
private fun StatusPill(status: String) {
    val (bg, fg) = when (status) {
        "funded" -> ErpOkBg to ErpOk
        "completed" -> ErpOkBg to ErpOk
        else -> Color(0xFFF5F5F5) to ErpMuted
    }
    val label = when (status) {
        "funded" -> stringResource(R.string.fundedPill)
        "completed" -> stringResource(R.string.completedPill)
        else -> status
    }
    Text(
        label,
        fontSize = 12.sp,
        color = fg,
        modifier = Modifier
            .background(bg, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("statusPill"),
    )
}

@Composable
private fun FenceMap(
    siteLat: Double,
    siteLon: Double,
    proofLat: Double?,
    proofLon: Double?,
) {
    val context = LocalContext.current
    val mapView = remember(siteLat, siteLon, proofLat, proofLon) {
        runCatching {
            Configuration.getInstance().userAgentValue = OSM_UA
            MapView(context).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setZoom(15.0)
                val site = GeoPoint(siteLat, siteLon)
                controller.setCenter(site)
                // 500m fence circle (web detail draws the same radius).
                overlays.add(
                    Polygon().apply {
                        points = Polygon.pointsAsCircle(site, FENCE_M)
                        fillPaint.apply { alpha = 40 }
                    },
                )
                overlays.add(
                    Marker(this).apply {
                        position = site
                        title = "site"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    },
                )
                if (proofLat != null && proofLon != null) {
                    overlays.add(
                        Marker(this).apply {
                            position = GeoPoint(proofLat, proofLon)
                            title = "proof"
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        },
                    )
                }
            }
        }.getOrNull()
    }
    if (mapView != null) {
        AndroidView(
            factory = { mapView },
            onRelease = { it.onDetach() },
            modifier = Modifier.fillMaxWidth().height(200.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFFF5F5F5))
                .testTag("fenceMap"),
        )
    }
    Text(
        "© OpenStreetMap contributors",
        fontSize = 9.sp,
        color = ErpMuted,
    )
}

@Composable
private fun ProofCamera(
    onCaptured: (File) -> Unit,
    hasPhoto: Boolean,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var previewOn by remember { mutableStateOf(false) }
    var capture: ImageCapture? by remember { mutableStateOf(null) }

    if (!previewOn) {
        Button(
            onClick = { previewOn = true },
            colors = ButtonDefaults.buttonColors(containerColor = ErpInk),
            modifier = Modifier.testTag("proofShutterButton"),
        ) {
            Text(
                if (hasPhoto) stringResource(R.string.photoCaptured)
                else stringResource(R.string.captureProofPhoto),
            )
        }
        return
    }
    AndroidView(
        factory = { ctx ->
            PreviewView(ctx).also { pv ->
                val provider = ProcessCameraProvider.getInstance(ctx).get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(pv.surfaceProvider)
                }
                val ic = ImageCapture.Builder().build()
                capture = ic
                runCatching {
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, ic,
                    )
                }
            }
        },
        onRelease = {
            runCatching {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            }
        },
        modifier = Modifier.fillMaxWidth().height(200.dp)
            .clip(RoundedCornerShape(6.dp))
            .testTag("proofPreview"),
    )
    Button(
        onClick = {
            val ic = capture ?: return@Button
            val raw = File(
                context.filesDir,
                "proof_" + System.currentTimeMillis() + ".jpg",
            )
            scope.launch {
                withContext(Dispatchers.IO) {
                    ic.takePicture(
                        ImageCapture.OutputFileOptions.Builder(raw).build(),
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(
                                out: ImageCapture.OutputFileResults,
                            ) {
                                onCaptured(raw)
                                previewOn = false
                            }

                            override fun onError(e: ImageCaptureException) {
                                raw.delete()
                                previewOn = false
                            }
                        },
                    )
                }
            }
        },
        colors = ButtonDefaults.buttonColors(containerColor = ErpInk),
        modifier = Modifier.testTag("proofCaptureButton"),
    ) {
        Text(stringResource(R.string.captureProofPhoto))
    }
}
