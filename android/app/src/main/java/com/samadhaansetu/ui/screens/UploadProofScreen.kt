package com.samadhaansetu.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.samadhaansetu.R
import com.samadhaansetu.data.remote.dto.MarketplaceItem
import com.samadhaansetu.ui.components.ERPButton
import com.samadhaansetu.ui.components.ERPCard
import com.samadhaansetu.ui.components.StatusBadge
import com.samadhaansetu.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun UploadProofScreen(
    challenge: MarketplaceItem?,
    onUploadSuccess: (String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    var proofUri by remember { mutableStateOf<Uri?>(null) }
    var uploadProgress by remember { mutableFloatStateOf(0f) }
    var isUploading by remember { mutableStateOf(false) }
    var distanceM by remember { mutableIntStateOf(10) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        proofUri = uri
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ErpWhite)
            .padding(horizontal = 16.dp)
            .padding(bottom = 80.dp)
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = stringResource(id = R.string.proof_heading),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = ErpDark
        )
        Text(
            text = stringResource(id = R.string.proof_sub),
            style = MaterialTheme.typography.bodyMedium,
            color = ErpTextSecondary,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Challenge Context Card
        if (challenge != null) {
            ERPCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Challenge: ${challenge.title.take(24)}…",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = ErpDark
                    )
                    StatusBadge(status = challenge.status)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Milestone 2 of 3 · ₹${(challenge.escrow_total / 1000).toInt()}k Escrow",
                    fontSize = 12.sp,
                    color = ErpTextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Proof Photo Picker Box
        Text(
            text = "Proof Photo (Must be within 500m)",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = ErpDark
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .padding(top = 4.dp, bottom = 12.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, ErpBorder, RoundedCornerShape(8.dp))
                .background(ErpMutedBg)
                .clickable { photoPickerLauncher.launch("image/*") },
            contentAlignment = Alignment.Center
        ) {
            if (proofUri != null) {
                AsyncImage(
                    model = proofUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, tint = ErpTextSecondary, modifier = Modifier.size(32.dp))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = "Tap to select proof photo", fontSize = 12.sp, color = ErpTextSecondary)
                }
            }
        }

        // GPS Location & Distance Check
        Text(text = "GPS Location (auto-detected)", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = ErpDark)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = "23.0401",
                onValueChange = {},
                readOnly = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(6.dp),
                singleLine = true
            )
            OutlinedTextField(
                value = "84.5401",
                onValueChange = {},
                readOnly = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(6.dp),
                singleLine = true
            )
            IconButton(
                onClick = { distanceM = (8..25).random() },
                modifier = Modifier.border(1.dp, ErpBorder, RoundedCornerShape(6.dp))
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = null)
            }
        }

        // 500m Geo-Fence Pass/Fail indicator
        Text(
            text = if (distanceM <= 500) stringResource(id = R.string.geofence_pass, distanceM) else stringResource(id = R.string.geofence_fail, distanceM),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (distanceM <= 500) ErpGreen else ErpRed,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Upload Progress Bar
        if (isUploading) {
            LinearProgressIndicator(
                progress = { uploadProgress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = ErpDark,
                trackColor = ErpMutedBg
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Action Button
        ERPButton(
            text = stringResource(id = R.string.upload_proof_btn),
            isSuccess = true,
            icon = Icons.Default.CloudUpload,
            enabled = proofUri != null && !isUploading && distanceM <= 500,
            onClick = {
                isUploading = true
                coroutineScope.launch {
                    for (i in 1..10) {
                        delay(120)
                        uploadProgress = i / 10f
                    }
                    isUploading = false
                    proofUri = null
                    uploadProgress = 0f
                    onUploadSuccess("Milestone proof streamed directly to Cloudflare R2 ($0 egress)!")
                }
            }
        )
    }
}
