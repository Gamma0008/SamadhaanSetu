package com.samadhaansetu.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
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
import com.samadhaansetu.ui.components.ERPButton
import com.samadhaansetu.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(
    onSubmit: (title: String, category: String, desc: String, mediaPath: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Governance") }
    var description by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var latText by remember { mutableStateOf("23.0400") }
    var lonText by remember { mutableStateOf("84.5400") }
    var categoryExpanded by remember { mutableStateOf(false) }

    val categories = listOf("Governance", "Livelihood", "Environment", "Infrastructure", "Education", "Healthcare")

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        photoUri = uri
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ErpWhite)
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 80.dp)
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = stringResource(id = R.string.report_heading),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = ErpDark
        )
        Text(
            text = stringResource(id = R.string.report_sub),
            style = MaterialTheme.typography.bodyMedium,
            color = ErpTextSecondary,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Title Input (10-200 chars)
        Text(
            text = stringResource(id = R.string.title_label) + " (10-200 chars)",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = ErpDark
        )
        OutlinedTextField(
            value = title,
            onValueChange = { if (it.length <= 200) title = it },
            placeholder = { Text(stringResource(id = R.string.title_hint), fontSize = 13.sp) },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
            shape = RoundedCornerShape(6.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ErpDark,
                unfocusedBorderColor = ErpBorder
            ),
            singleLine = true
        )

        // Category Dropdown
        Text(
            text = stringResource(id = R.string.category_label),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = ErpDark
        )
        ExposedDropdownMenuBox(
            expanded = categoryExpanded,
            onExpandedChange = { categoryExpanded = !categoryExpanded },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp)
        ) {
            OutlinedTextField(
                value = category,
                onValueChange = {},
                readOnly = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                modifier = Modifier.fillMaxWidth().menuAnchor(),
                shape = RoundedCornerShape(6.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ErpDark,
                    unfocusedBorderColor = ErpBorder
                )
            )
            ExposedDropdownMenu(
                expanded = categoryExpanded,
                onDismissRequest = { categoryExpanded = false }
            ) {
                categories.forEach { cat ->
                    DropdownMenuItem(
                        text = { Text(cat) },
                        onClick = {
                            category = cat
                            categoryExpanded = false
                        }
                    )
                }
            }
        }

        // Description
        Text(
            text = stringResource(id = R.string.description_label),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = ErpDark
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            placeholder = { Text(stringResource(id = R.string.description_hint), fontSize = 13.sp) },
            modifier = Modifier.fillMaxWidth().height(100.dp).padding(top = 4.dp, bottom = 12.dp),
            shape = RoundedCornerShape(6.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ErpDark,
                unfocusedBorderColor = ErpBorder
            ),
            maxLines = 4
        )

        // Location Lat / Lon + Auto GPS
        Text(
            text = stringResource(id = R.string.location_label),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = ErpDark
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = latText,
                onValueChange = { latText = it },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(6.dp),
                singleLine = true
            )
            OutlinedTextField(
                value = lonText,
                onValueChange = { lonText = it },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(6.dp),
                singleLine = true
            )
            IconButton(
                onClick = {
                    latText = "23.0400"
                    lonText = "84.5400"
                },
                modifier = Modifier.border(1.dp, ErpBorder, RoundedCornerShape(6.dp))
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Get GPS")
            }
        }

        // Evidence Photo (CameraX / Picker)
        Text(
            text = stringResource(id = R.string.photo_label),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = ErpDark
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
                .padding(top = 4.dp, bottom = 16.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, ErpBorder, RoundedCornerShape(8.dp))
                .background(ErpMutedBg)
                .clickable { photoPickerLauncher.launch("image/*") },
            contentAlignment = Alignment.Center
        ) {
            if (photoUri != null) {
                AsyncImage(
                    model = photoUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, tint = ErpTextSecondary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(id = R.string.tap_to_capture),
                        fontSize = 12.sp,
                        color = ErpTextSecondary
                    )
                }
            }
        }

        // Submit Button
        ERPButton(
            text = stringResource(id = R.string.submit_report_btn),
            enabled = title.length >= 10,
            onClick = {
                onSubmit(
                    title,
                    category,
                    description,
                    photoUri?.toString() ?: "file:///dummy.jpg"
                )
                title = ""
                description = ""
                photoUri = null
            }
        )
    }
}
