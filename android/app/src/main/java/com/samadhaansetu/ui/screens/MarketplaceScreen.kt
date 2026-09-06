package com.samadhaansetu.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samadhaansetu.data.remote.dto.MarketplaceItem
import com.samadhaansetu.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarketplaceScreen(
    challenges: List<MarketplaceItem>,
    currentLang: String,
    onFilterChange: (district: String?, status: String) -> Unit,
    onSelectChallenge: (MarketplaceItem) -> Unit
) {
    var selectedDistrict by remember { mutableStateOf("All Districts") }
    var selectedStatus by remember { mutableStateOf("all") }
    var districtExpanded by remember { mutableStateOf(false) }

    val districts = listOf("All Districts", "Gumla", "Ranchi", "Dhanbad", "Dumka", "Khunti", "Bokaro", "Hazaribagh")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ErpWhite)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Marketplace",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = ErpDark
        )
        Text(
            text = "Verified civic challenges ready for funding & solutions",
            style = MaterialTheme.typography.bodyMedium,
            color = ErpTextSecondary,
            modifier = Modifier.padding(bottom = 10.dp)
        )

        // Filters Bar
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExposedDropdownMenuBox(
                expanded = districtExpanded,
                onExpandedChange = { districtExpanded = !districtExpanded },
                modifier = Modifier.weight(1f)
            ) {
                OutlinedTextField(
                    value = selectedDistrict,
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = districtExpanded) },
                    modifier = Modifier.fillMaxWidth().menuAnchor(),
                    shape = RoundedCornerShape(6.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ErpDark,
                        unfocusedBorderColor = ErpBorder
                    ),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                )
                ExposedDropdownMenu(
                    expanded = districtExpanded,
                    onDismissRequest = { districtExpanded = false }
                ) {
                    districts.forEach { dist ->
                        DropdownMenuItem(
                            text = { Text(dist, fontSize = 12.sp) },
                            onClick = {
                                selectedDistrict = dist
                                districtExpanded = false
                                onFilterChange(if (dist == "All Districts") null else dist, selectedStatus)
                            }
                        )
                    }
                }
            }
        }

        // List of Cards
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            items(challenges) { item ->
                ChallengeCard(
                    item = item,
                    currentLang = currentLang,
                    onClick = { onSelectChallenge(item) }
                )
            }
        }
    }
}
