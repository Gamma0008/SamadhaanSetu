package com.samadhaansetu.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samadhaansetu.R
import com.samadhaansetu.ui.detail.DetailViewModel
import com.samadhaansetu.ui.detail.ProofSection
import kotlinx.coroutines.launch

@Composable
fun DetailScreen(id: String, vm: DetailViewModel) {
    val state by vm.state.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(id) {
        vm.refreshGps()
        vm.load(id)
    }

    Column(
        modifier = Modifier
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        when {
            state.loading -> Text(
                stringResource(R.string.loading),
                fontSize = 14.sp,
                color = Color(0xFF6B7280),
            )
            state.challenge == null -> Text(
                stringResource(R.string.notFound),
                fontSize = 14.sp,
                color = Color(0xFF6B7280),
            )
            else -> {
                val item = state.challenge!!
                Text(item.title, fontSize = 18.sp, color = Color(0xFF111827))
                Text(
                    "${item.district ?: "?"} · ${"%.1f".format((item.distance_m ?: 0.0) / 1000)} km",
                    fontSize = 12.sp,
                    color = Color(0xFF6B7280),
                )
                Spacer(Modifier.height(12.dp))
                ProofSection(
                    challenge = item,
                    escrow = state.escrow,
                    state = state,
                    onProof = { n, photo ->
                        scope.launch { vm.submitProof(n, photo) }
                    },
                    onConfirm = { n, confirmerId ->
                        scope.launch { vm.submitConfirm(n, confirmerId) }
                    },
                )
            }
        }
        state.error?.let {
            Text(it, fontSize = 13.sp, color = Color(0xFFB91C1C))
        }
    }
}
