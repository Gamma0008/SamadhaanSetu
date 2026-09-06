package com.samadhaansetu.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samadhaansetu.R
import com.samadhaansetu.ui.theme.*

@Composable
fun ERPTopBar(
    currentLang: String,
    onLangChange: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ErpWhite)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // App Title & Live indicator
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(ErpGreen)
            )
            Text(
                text = stringResource(id = R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ErpDark
            )
        }

        // Language Switcher Toggle: EN / HI / BN
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LangButton(text = "EN", selected = currentLang == "en") { onLangChange("en") }
            LangButton(text = "हिंदी", selected = currentLang == "hi") { onLangChange("hi") }
            LangButton(text = "বাংলা", selected = currentLang == "bn") { onLangChange("bn") }
        }
    }
}

@Composable
fun LangButton(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .border(
                width = 1.dp,
                color = if (selected) ErpDark else ErpBorder,
                shape = RoundedCornerShape(4.dp)
            )
            .background(
                color = if (selected) ErpDark else ErpWhite,
                shape = RoundedCornerShape(4.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) ErpWhite else ErpTextSecondary
        )
    }
}

@Composable
fun OfflineBanner(
    unsyncedCount: Int,
    onSyncNow: () -> Unit
) {
    if (unsyncedCount > 0) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ErpYellowLight)
                .border(width = 1.dp, color = ErpBorder)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CloudOff,
                    contentDescription = null,
                    tint = ErpYellow,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(id = R.string.offline_banner, unsyncedCount),
                    fontSize = 12.sp,
                    color = ErpYellow,
                    fontWeight = FontWeight.Medium
                )
            }
            TextButton(
                onClick = onSyncNow,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.sync_now),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = ErpDark
                )
            }
        }
    }
}

@Composable
fun StatusBadge(status: String) {
    val (bgColor, textColor, label) = when (status.lowercase()) {
        "verified" -> Triple(ErpBlueLight, ErpBlue, "VERIFIED")
        "awaiting", "awaiting_verify" -> Triple(ErpYellowLight, ErpYellow, "AWAITING")
        "funded" -> Triple(ErpGreenLight, ErpGreen, "FUNDED")
        "completed" -> Triple(ErpPurpleLight, ErpPurple, "COMPLETED")
        "claimed" -> Triple(ErpRedLight, ErpRed, "CLAIMED")
        else -> Triple(ErpMutedBg, ErpDark, status.uppercase())
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .padding(horizontal = 10.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor
        )
    }
}

@Composable
fun ERPCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = ErpWhite),
        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ErpBorder)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            content = content
        )
    }
}

@Composable
fun ERPButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isSuccess: Boolean = false,
    isOutline: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val containerColor = if (isOutline) Color.Transparent else if (isSuccess) ErpGreen else ErpDark
    val contentColor = if (isOutline) ErpDark else ErpWhite

    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(42.dp),
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = ErpMutedBg,
            disabledContentColor = ErpTextMuted
        ),
        border = if (isOutline) ButtonDefaults.outlinedButtonBorder else null
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            Text(text = text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun ERPBottomNav(
    currentRoute: String,
    onNavigate: (String) -> Unit
) {
    NavigationBar(
        containerColor = ErpWhite,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .border(width = 1.dp, color = ErpBorder)
    ) {
        val items = listOf(
            Triple("home", Icons.Default.Home, stringResource(id = R.string.nav_home)),
            Triple("report", Icons.Default.AddCircle, stringResource(id = R.string.nav_report)),
            Triple("proof", Icons.Default.CloudUpload, stringResource(id = R.string.nav_proof)),
            Triple("my", Icons.Default.Person, stringResource(id = R.string.nav_my))
        )

        items.forEach { (route, icon, label) ->
            val selected = currentRoute == route
            NavigationBarItem(
                selected = selected,
                onClick = { onNavigate(route) },
                icon = { Icon(imageVector = icon, contentDescription = label) },
                label = { Text(text = label, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = ErpDark,
                    selectedTextColor = ErpDark,
                    unselectedIconColor = ErpTextSecondary,
                    unselectedTextColor = ErpTextSecondary,
                    indicatorColor = ErpMutedBg
                )
            )
        }
    }
}
