package com.samadhaansetu.ui.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samadhaansetu.R
import com.samadhaansetu.data.Challenge
import com.samadhaansetu.ui.common.OsmThumb

private val Border = Color(0xFFE5E7EB)
private val Ink = Color(0xFF111827)
private val Muted = Color(0xFF6B7280)
private val ChipBg = Color(0xFFF3F4F6)
private val LiveGreen = Color(0xFF16A34A)
private val CardShape = RoundedCornerShape(6.dp)

@Composable
fun HomeScreen(vm: HomeViewModel, onDetails: (String) -> Unit) {
    val state by vm.state.collectAsState()
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { vm.refresh() }
    LaunchedEffect(Unit) { permission.launch(Manifest.permission.ACCESS_FINE_LOCATION) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.marketplace), fontSize = 20.sp, color = Ink)
            Row(
                modifier = Modifier.padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(8.dp).clip(CircleShape)
                        .background(if (state.isLive) LiveGreen else Muted),
                )
                Text(
                    if (state.isLive) "Live" else "…",
                    fontSize = 12.sp,
                    color = Muted,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
        if (state.error != null) {
            Text(state.error!!, fontSize = 12.sp, color = Muted)
        }
        LazyColumn(
            modifier = Modifier.padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.cards, key = { it.challenge_id }) { card ->
                ChallengeCard(card, onDetails)
            }
        }
    }
}

@Composable
fun ChallengeCard(card: Challenge, onDetails: (String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, Border, CardShape)
            .clip(CardShape)
            .background(Color.White)
            .padding(12.dp),
    ) {
        OsmThumb(
            lat = card.lat,
            lon = card.lon,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            card.title,
            fontSize = 14.sp,
            color = Ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 6.dp),
        ) {
            Surface(color = ChipBg, shape = RoundedCornerShape(4.dp)) {
                Text(
                    card.district ?: stringResource(R.string.district),
                    fontSize = 12.sp,
                    color = Ink,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Text(
                card.distance_m?.let { "%.1f km".format(it / 1000.0) } ?: "",
                fontSize = 12.sp,
                color = Muted,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Button(
            onClick = { onDetails(card.challenge_id) },
            colors = ButtonDefaults.buttonColors(
                containerColor = Ink,
                contentColor = Color.White,
            ),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            Text(stringResource(R.string.viewDetails), fontSize = 14.sp)
        }
    }
}
