package com.samadhaansetu.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.samadhaansetu.util.tileUrl
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

private val TileBg = Color(0xFFF3F4F6)
private val AttributionGray = Color(0xFF6B7280)
private const val OSM_UA = "SamadhaanSetu/1.0 (contact@samadhaansetu.in)"

/**
 * Free-map thumbnail: osmdroid MAPNIK view (zoom 13 + marker), Coil
 * direct-tile fallback when the MapView cannot init. osmdroid caches
 * tiles on disk, so the offline case shows the cached tile; the fallback
 * never touches staticmap (dead host, see web Step 13.2).
 */
@Composable
fun OsmThumb(lat: Double, lon: Double, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val mapView = remember(lat, lon) {
        runCatching {
            // Tiles policy: identifying User-Agent, same as backend/app/osm.py.
            Configuration.getInstance().userAgentValue = OSM_UA
            MapView(context).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(false)
                controller.setZoom(13.0)
                val point = GeoPoint(lat, lon)
                controller.setCenter(point)
                overlays.add(
                    Marker(this).apply {
                        position = point
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    },
                )
            }
        }.getOrNull()
    }
    Column(modifier = modifier) {
        if (mapView != null) {
            AndroidView(
                factory = { mapView },
                onRelease = { it.onDetach() },
                modifier = Modifier.fillMaxWidth().height(120.dp)
                    .clip(RoundedCornerShape(6.dp)).background(TileBg),
            )
        } else {
            AsyncImage(
                model = tileUrl(lat, lon),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(120.dp)
                    .clip(RoundedCornerShape(6.dp)).background(TileBg),
            )
        }
        Text(
            "© OpenStreetMap contributors",
            fontSize = 9.sp,
            color = AttributionGray,
        )
    }
}
