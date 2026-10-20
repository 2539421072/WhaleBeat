package com.whalebeat.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whalebeat.tv.data.Song
import com.whalebeat.tv.ui.theme.Aqua
import com.whalebeat.tv.ui.theme.Dim
import com.whalebeat.tv.ui.theme.Foam
import com.whalebeat.tv.ui.theme.IceBlue
import com.whalebeat.tv.ui.theme.Mist

@Composable
fun SongRow(
    index: Int,
    song: Song,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showAlbum: Boolean = true,
) {
    TvCard(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(62.dp),
        shape = RoundedCornerShape(14.dp),
        glow = false,
    ) { focused ->
        Row(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.width(30.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isCurrent) {
                    EqualizerBars(Modifier.size(width = 18.dp, height = 13.dp), color = Aqua, bars = 3)
                } else {
                    Text(
                        text = "%02d".format(index + 1),
                        color = if (focused) IceBlue else Dim,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            CoverArt(
                url = song.coverSmall,
                title = song.title,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(9.dp)),
                shape = RoundedCornerShape(9.dp),
                showWatermark = false,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    color = if (isCurrent) Aqua else Foam,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    color = if (isCurrent) Aqua.copy(alpha = 0.8f) else Dim,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showAlbum) {
                Text(
                    text = song.album.ifBlank { "—" },
                    color = Dim,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(170.dp).padding(end = 12.dp),
                )
            }
            AccessBadge(song.isFree, song.privilege)
            Spacer(Modifier.width(12.dp))
            Text(
                text = formatDuration(song.durationMs),
                color = Mist,
                fontSize = 11.sp,
                modifier = Modifier.width(44.dp),
            )
        }
    }
}
