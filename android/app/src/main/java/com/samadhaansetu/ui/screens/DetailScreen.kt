package com.samadhaansetu.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
import com.samadhaansetu.data.remote.dto.AuditEntry
import com.samadhaansetu.data.remote.dto.MarketplaceItem
import com.samadhaansetu.ui.components.ERPButton
import com.samadhaansetu.ui.components.ERPCard
import com.samadhaansetu.ui.components.StatusBadge
import com.samadhaansetu.ui.theme.*

@Composable
fun DetailScreen(
    challenge: MarketplaceItem?,
    auditList: List<AuditEntry>,
    currentLang: String,
    onBack: () -> Unit,
    onVerify: (String) -> Unit,
    onConfirmRelease: (String, Int) -> Unit
) {
    if (challenge == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No challenge selected", color = ErpTextSecondary)
        }
        return
    }

    val displayTitle = when (currentLang) {
        "hi" -> challenge.title_hi ?: challenge.title
        "bn" -> challenge.title_bn ?: challenge.title
        else -> challenge.title
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ErpWhite)
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 80.dp)
    ) {
        // Back Header
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = ErpDark)
            }
            Text(
                text = "Challenge Detail",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ErpDark
            )
        }

        // Image Photo
        if (!challenge.thumb.isNullOrBlank()) {
            AsyncImage(
                model = challenge.thumb,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ErpMutedBg),
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Meta Tags
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusBadge(status = challenge.status)
            Text(text = "📍 ${challenge.district}", fontSize = 12.sp, color = ErpTextSecondary)
            Text(text = "₹${(challenge.escrow_total / 1000).toInt()}k", fontSize = 12.sp, color = ErpTextSecondary)
        }

        // Title & Description
        Text(
            text = displayTitle,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = ErpDark,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
        )
        Text(
            text = challenge.description ?: "Community submitted issue requiring student and funding support.",
            style = MaterialTheme.typography.bodyMedium,
            color = ErpTextSecondary,
            lineHeight = 20.sp
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 4-Stage Stepper: Submitted -> Verified (2/3) -> Funded -> Resolved
        ERPCard {
            Text(text = "Consensus & Escrow Progress", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ErpDark)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StepNode(number = "1", label = "Submitted", isDone = true)
                StepNode(number = "2", label = "Verified (2/3)", isDone = challenge.verifications_count >= 2)
                StepNode(number = "3", label = "Funded", isDone = challenge.status == "funded" || challenge.status == "completed")
                StepNode(number = "4", label = "Resolved", isDone = challenge.status == "completed")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Action Buttons
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Verifier Quorum Button
            ERPButton(
                text = "${stringResource(id = R.string.verify_btn)} (${challenge.verifications_count}/3)",
                icon = Icons.Default.Verified,
                onClick = { onVerify(challenge.id) }
            )

            // Citizen Confirm Button
            ERPButton(
                text = stringResource(id = R.string.confirm_release_btn),
                icon = Icons.Default.Handshake,
                isOutline = true,
                onClick = { onConfirmRelease(challenge.id, 2) }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Audit Log Timeline
        Text(
            text = stringResource(id = R.string.audit_heading),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = ErpDark
        )
        Spacer(modifier = Modifier.height(6.dp))

        if (auditList.isEmpty()) {
            Text(text = "No audit events recorded yet.", fontSize = 12.sp, color = ErpTextSecondary)
        } else {
            auditList.forEach { entry ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(text = entry.action, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = ErpDark)
                    Text(text = entry.actor_role, fontSize = 11.sp, color = ErpTextSecondary)
                    Text(text = entry.created_at.take(10), fontSize = 11.sp, color = ErpTextMuted)
                }
            }
        }
    }
}

@Composable
fun StepNode(number: String, label: String, isDone: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (isDone) ErpDark else ErpMutedBg)
                .border(1.dp, if (isDone) ErpDark else ErpBorderDark, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (isDone) {
                Icon(Icons.Default.Check, contentDescription = null, tint = ErpWhite, modifier = Modifier.size(14.dp))
            } else {
                Text(text = number, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ErpTextSecondary)
            }
        }
        Text(text = label, fontSize = 10.sp, color = if (isDone) ErpDark else ErpTextSecondary, modifier = Modifier.padding(top = 4.dp))
    }
}
