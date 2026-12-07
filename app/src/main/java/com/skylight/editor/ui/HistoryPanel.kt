package com.skylight.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skylight.editor.EditorState

enum class SidePanel { None, Layers, History, Library }

/** Photoshop's History panel: tap any step to jump back (or forward) to it. */
@Composable
fun HistoryPanel(state: EditorState, modifier: Modifier, onClose: () -> Unit) {
    state.historyVersion // recompose when history changes
    val (entries, current) = state.historyEntries()
    val listState = rememberLazyListState()
    LaunchedEffect(current, entries.size) { listState.animateScrollToItem(current.coerceAtLeast(0)) }

    Column(
        modifier
            .width(260.dp)
            .fillMaxHeight()
            .background(SkyColors.Panel)
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("History", color = SkyColors.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.weight(1f))
            BarIcon(Icons.Outlined.Close, "Close", size = 32.dp, onClick = onClose)
        }
        Text(
            "Tap a step to go back to it. Grayed steps can be redone until you make a new change.",
            color = SkyColors.Muted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 8.dp),
        )
        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            itemsIndexed(entries) { i, label ->
                val isCurrent = i == current
                val isFuture = i > current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isCurrent) SkyColors.Accent.copy(alpha = 0.25f) else SkyColors.PanelHigh)
                        .clickable { state.jumpToHistory(i) }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.History, null,
                        tint = if (isFuture) SkyColors.Muted.copy(alpha = 0.4f) else SkyColors.Muted,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        label,
                        color = when {
                            isCurrent -> SkyColors.Accent
                            isFuture -> SkyColors.Muted.copy(alpha = 0.5f)
                            else -> SkyColors.Text
                        },
                        fontSize = 13.sp,
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
