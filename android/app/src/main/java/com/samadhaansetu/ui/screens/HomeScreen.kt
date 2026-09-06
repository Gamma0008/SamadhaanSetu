package com.samadhaansetu.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.samadhaansetu.R
import com.samadhaansetu.data.remote.dto.MarketplaceItem
import com.samadhaansetu.ui.components.ERPCard
import com.samadhaansetu.ui.components.StatusBadge
import com.samadhaansetu.ui.theme.*
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

@Composable
fun HomeScreen(
    challenges: List<MarketplaceItem>,
    currentLang: String,
    onSelectChallenge: (MarketplaceItem) -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ErpWhite)
    ) {
        // Top Heading
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(
                text = stringResource(id = R.string.nearby_heading),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = ErpDark
            )
            Text(
                text = stringResource(id = R.string.nearby_sub),
                style = MaterialTheme.typography.bodyMedium,
                color = ErpTextSecondary
            )
        }

        // osmdroid Map (Top 180dp)
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(8.dp)),
            factory = { ctx ->
                MapView(ctx).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    controller.setZoom(14.0)
                    controller.setCenter(GeoPoint(23.0400, 84.5400))

                    // User Pin
                    val userMarker = Marker(this).apply {
                        position = GeoPoint(23.0400, 84.5400)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        title = "Your Location (Gumla)"
                    }
                    overlays.add(userMarker)

                    // Challenge Pins
                    challenges.forEach { c ->
                        val marker = Marker(this).apply {
                            position = GeoPoint(c.lat, c.lon)
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                            title = c.title
                        }
                        overlays.add(marker)
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Feed of Cards
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 70.dp)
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

@Composable
fun ChallengeCard(
    item: MarketplaceItem,
    currentLang: String,
    onClick: () -> Unit
) {
    val displayTitle = when (currentLang) {
        "hi" -> item.title_hi ?: item.title
        "bn" -> item.title_bn ?: item.title
        else -> item.title
    }

    ERPCard(onClick = onClick) {
        // Thumbnail
        if (!item.thumb.isNullOrBlank()) {
            AsyncImage(
                model = item.thumb,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ErpMutedBg),
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Meta (District + Verification count)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(ErpMutedBg)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(text = item.district, fontSize = 11.sp, color = ErpDark)
            }
            Text(
                text = "${item.verifications_count}/3 verifies",
                fontSize = 12.sp,
                color = ErpTextSecondary
            )
        }

        // Title
        Text(
            text = displayTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = ErpDark,
            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
        )

        // Description snippet
        if (!item.description.isNullOrBlank()) {
            Text(
                text = item.description.take(55) + "…",
                style = MaterialTheme.typography.bodySmall,
                color = ErpTextSecondary
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Status badge + Distance / Budget
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusBadge(status = item.status)
            Text(
                text = "₹${(item.escrow_total / 1000).toInt()}k",
                fontSize = 13.sp,
                color = ErpTextSecondary
            )
        }
    }
}
