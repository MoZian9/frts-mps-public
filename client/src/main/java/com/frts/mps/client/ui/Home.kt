package com.frts.mps.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.client.AppState
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.BrandTitle
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.TopBar

@Composable
fun HomeScreen(
    state: AppState,
    arabic: Boolean,
    blocked: Boolean = false,
    onSettings: () -> Unit,
    onUpload: () -> Unit,
    onBeats: () -> Unit,
    onMix: () -> Unit,
    onPackage: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TopBar("FRTS Services", action = {
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, null) }
        })
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            BrandTitle()
            if (blocked) {
                Spacer(Modifier.height(14.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Palette.Red.copy(alpha = 0.10f))
                        .padding(14.dp)
                ) {
                    Text(Str.accountBlocked.of(arabic), fontWeight = FontWeight.SemiBold, color = Palette.Red)
                    Spacer(Modifier.height(4.dp))
                    Text(Str.blockedBody.of(arabic), fontSize = 13.sp, color = Palette.InkSoft)
                }
            }
            Spacer(Modifier.height(18.dp))
            ServiceCard(
                icon = Icons.Filled.Mic,
                title = Str.serviceTracks.of(arabic),
                desc = Str.serviceTracksDesc.of(arabic),
                tint = Palette.Green,
                arabic = arabic,
                enabled = !blocked,
                onClick = onUpload
            )
            Spacer(Modifier.height(12.dp))
            ServiceCard(
                icon = Icons.Filled.MusicNote,
                title = Str.serviceBeats.of(arabic),
                desc = Str.serviceBeatsDesc.of(arabic),
                tint = Palette.Blue,
                arabic = arabic,
                onClick = onBeats
            )
            Spacer(Modifier.height(12.dp))
            ServiceCard(
                icon = Icons.Filled.Star,
                title = Str.mixTitle.of(arabic),
                desc = Str.mixDesc.of(arabic),
                tint = Palette.GreenDeep,
                arabic = arabic,
                enabled = !blocked,
                onClick = onMix
            )
            Spacer(Modifier.height(12.dp))
            ServiceCard(
                icon = Icons.Filled.Star,
                title = Str.packageTitle.of(arabic),
                desc = Str.packageDesc.of(arabic),
                tint = Palette.Red,
                arabic = arabic,
                enabled = !blocked,
                onClick = onPackage
            )
            Spacer(Modifier.height(18.dp))
            Text(Str.moreSoon.of(arabic), style = MaterialTheme.typography.bodyMedium, color = Palette.InkSoft)
        }
    }
}

@Composable
fun ServiceCard(
    icon: ImageVector,
    title: String,
    desc: String,
    tint: Color,
    arabic: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(enabled = enabled) { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = tint) }
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else Palette.InkSoft
            )
            Text(
                if (enabled) desc else Str.blockedService.of(arabic),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.InkSoft, fontSize = 13.sp
            )
        }
        Icon(Icons.Filled.ChevronLeft, null, tint = Palette.InkSoft)
    }
}
