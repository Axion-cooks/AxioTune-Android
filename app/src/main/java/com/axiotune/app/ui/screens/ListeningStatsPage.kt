package com.axiotune.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axiotune.app.model.Track
import com.axiotune.app.player.PlayerUiState
import com.axiotune.app.ui.components.AxioImage
import com.axiotune.app.ui.theme.AxioColors
import com.axiotune.app.ui.theme.AxioSpacing

@Composable
internal fun SettingsStatsPage(state: PlayerUiState) {
    val stats = remember(state.history, state.playCounts) {
        val totalPlays = state.playCounts.values.sum().coerceAtLeast(state.history.size)
        val estMinutes = ((state.history.sumOf {
            val plays = (state.playCounts[it.id] ?: 1).coerceAtLeast(1)
            val dur = if (it.durationMs > 0L) it.durationMs else 210_000L
            dur * plays
        }) / 60_000L).toInt()
        val artistCounts = mutableMapOf<String, Int>()
        state.history.forEach { tr ->
            val primary = tr.artist.substringBefore(",").substringBefore("&").trim()
            if (primary.isNotBlank() && primary != "YouTube Music") {
                val plays = (state.playCounts[tr.id] ?: 1).coerceAtLeast(1)
                artistCounts[primary] = (artistCounts[primary] ?: 0) + plays
            }
        }
        val topArtists = artistCounts.entries.sortedByDescending { it.value }.take(5)
        val topSongs: List<Pair<Track, Int>> = state.history
            .map { tr -> tr to (state.playCounts[tr.id] ?: 1).coerceAtLeast(1) }
            .sortedByDescending { it.second }
            .take(5)
        Triple(Pair(totalPlays, estMinutes), topArtists, topSongs)
    }

    val (totals, topArtists, topSongs) = stats
    val (totalPlays, estMinutes) = totals

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AxioSpacing.ScreenHorizontal)
    ) {
        SectionLabel("OVERVIEW")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile(label = "Plays tracked", value = totalPlays.toString(), modifier = Modifier.weight(1f))
            StatTile(
                label = "Est. listening",
                value = if (estMinutes >= 60) "${estMinutes / 60}h ${estMinutes % 60}m" else "${estMinutes}m",
                modifier = Modifier.weight(1f)
            )
            StatTile(label = "Liked", value = state.likes.size.toString(), modifier = Modifier.weight(1f))
        }

        Spacer(Modifier.height(24.dp))
        SectionLabel("TOP ARTISTS")
        SettingsCard {
            if (topArtists.isEmpty()) {
                Text(
                    "Play some tracks to see your top artists.",
                    color = AxioColors.TextSecondary,
                    fontSize = 13.5.sp,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                topArtists.forEachIndexed { idx, (name, count) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                    ) {
                        Text(
                            "${idx + 1}",
                            color = AxioColors.Accent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            modifier = Modifier.width(24.dp)
                        )
                        Text(name, color = AxioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("$count plays", color = AxioColors.TextSecondary, fontSize = 12.5.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                    }
                    if (idx < topArtists.lastIndex) SettingsDivider()
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        SectionLabel("MOST PLAYED")
        SettingsCard {
            if (topSongs.isEmpty()) {
                Text(
                    "Your most played songs will show up here.",
                    color = AxioColors.TextSecondary,
                    fontSize = 13.5.sp,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                topSongs.forEachIndexed { idx, (track, count) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)
                    ) {
                        AxioImage(track.coverUrl, track.title, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(40.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, color = AxioColors.TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, color = AxioColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("${count}×", color = AxioColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(fontFeatureSettings = "tnum"))
                    }
                    if (idx < topSongs.lastIndex) SettingsDivider()
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(AxioColors.Surface)
            .padding(horizontal = 12.dp, vertical = 14.dp)
    ) {
        Text(
            value,
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(label, color = AxioColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
