package com.whalebeat.tv.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * Lightweight animated desktop-pet player.
 *
 * Each WebP is a 10x10 sprite sheet: 100 frames of 120x144 at 10 fps. The
 * source clips are 10.04s pulled at 10 fps, so 100 frames is exactly one full
 * action — the earlier 10x5 sheets only carried the first 5s and every clip
 * visibly stopped mid-motion. Rebuilt by `tools/make_pet.py`.
 * Only the current sheet is decoded, so the footprint stays at one bitmap.
 */
private val PET_SHEETS = (1..30).map { "pet_%02d.webp".format(it) }
private const val PET_IDLE = "pet_idle.webp"

private const val PET_COLUMNS = 10
private const val PET_ROWS = 10
private const val PET_FRAMES = 100
private const val PET_FRAME_MS = 100L
private const val PET_IDLE_MIN_MS = 7_000L
private const val PET_IDLE_MAX_MS = 13_000L

@Composable
fun PetView(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var frame by remember { mutableIntStateOf(0) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var playing by remember { mutableStateOf(false) }
    var lastAction by remember { mutableIntStateOf(-1) }

    suspend fun load(asset: String): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            context.assets.open("pet/$asset").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        }.getOrNull()
    }

    LaunchedEffect(Unit) {
        image = load(PET_IDLE)
        while (true) {
            delay(Random.nextLong(PET_IDLE_MIN_MS, PET_IDLE_MAX_MS))
            var next = Random.nextInt(PET_SHEETS.size)
            if (next == lastAction) next = (next + 1) % PET_SHEETS.size
            lastAction = next
            image = load(PET_SHEETS[next])
            frame = 0
            playing = true
            delay(PET_FRAMES * PET_FRAME_MS)
            playing = false
            image = load(PET_IDLE)
        }
    }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        while (playing) {
            delay(PET_FRAME_MS)
            frame = (frame + 1) % PET_FRAMES
        }
    }

    Box(modifier.semantics { contentDescription = "桌宠动画" }) {
        val bitmap = image
        if (bitmap != null) {
            Canvas(Modifier.fillMaxSize()) {
                // Idle is a single 120x144 image; actions are 10x10 sheets.
                val isSheet = bitmap.width >= 120 * 2
                val frameW = if (isSheet) bitmap.width / PET_COLUMNS else bitmap.width
                val frameH = if (isSheet) bitmap.height / PET_ROWS else bitmap.height
                val srcCol = if (isSheet) frame % PET_COLUMNS else 0
                val srcRow = if (isSheet) frame / PET_COLUMNS else 0
                val scale = minOf(size.width / frameW, size.height / frameH)
                val dstW = (frameW * scale).toInt()
                val dstH = (frameH * scale).toInt()
                drawImage(
                    image = bitmap,
                    srcOffset = IntOffset(srcCol * frameW, srcRow * frameH),
                    srcSize = IntSize(frameW, frameH),
                    dstOffset = IntOffset(
                        ((size.width - dstW) / 2f).toInt(),
                        ((size.height - dstH) / 2f).toInt(),
                    ),
                    dstSize = IntSize(dstW, dstH),
                    // Mipmapped sampling: downscaling 200x240 to a 54dp badge
                    // with bilinear alone gives shimmering edges.
                    filterQuality = FilterQuality.Medium,
                )
            }
        }
    }
}
