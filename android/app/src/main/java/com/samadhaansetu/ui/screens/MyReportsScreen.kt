package com.samadhaansetu.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samadhaansetu.R
import com.samadhaansetu.data.local.PendingSyncEntity
import com.samadhaansetu.data.remote.dto.AuditEntry
import com.samadhaansetu.ui.components.ERPCard
import com.samadhaansetu.ui.components.StatusBadge
import com.samadhaansetu.ui.theme.*

@Composable
fun MyReportsScreen(
    pendingList: List<PendingSyncEntity>,
    globalAuditList: List<AuditEntry>,
    onRetrySync: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ErpWhite)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = stringResource(id = R.string.my_reports_heading),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = ErpDark
        )
        Text(
            text = "Local SQLite queue & PostgreSQL audit trail",
            style = MaterialTheme.typography.bodyMedium,
            color = ErpTextSecondary,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            // Section 1: Local SQLite Pending Queue
            item {
                Text(
                    text = "Room WAL Offline Queue (${pendingList.size})",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ErpDark
                )
            }

            if (pendingList.isEmpty()) {
                item {
                    ERPCard {
                        Text(
                            text = "All submissions synchronized to FastAPI server.",
                            fontSize = 12.sp,
                            color = ErpTextSecondary
                        )
                    }
                }
            } else {
                items(pendingList) { item ->
                    ERPCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = ErpDark
                                )
                                Text(
                                    text = "ID: ${item.client_request_id} · ${item.status.uppercase()}",
                                    fontSize = 11.sp,
                                    color = ErpTextSecondary
                                )
                            }
                            IconButton(onClick = { onRetrySync(item.client_request_id) }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Retry", tint = ErpDark)
                            }
                        }
                    }
                }
            }

            // Section 2: PostgreSQL Immutable Audit Trail
            item {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(id = R.string.audit_heading),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ErpDark
                )
            }

            items(globalAuditList) { entry ->
                ERPCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(ErpDark)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${entry.action} · ${entry.actor_role}",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = ErpDark
                            )
                            Text(
                                text = entry.created_at.take(19),
                                fontSize = 11.sp,
                                color = ErpTextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}
