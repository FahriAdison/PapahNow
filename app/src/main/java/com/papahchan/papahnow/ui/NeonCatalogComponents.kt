package com.papahchan.papahnow.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

@Composable
fun NeonCatalogLoadingState() {
    Card(
        colors = CardDefaults.cardColors(containerColor = NeonNoir.Ink900),
        shape = RoundedCornerShape(NeonNoir.RadiusMd),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .border(1.dp, NeonNoir.Line, RoundedCornerShape(NeonNoir.RadiusMd))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = NeonNoir.Amber,
                strokeWidth = 2.dp
            )
            Column {
                Text("Memuat katalog GFN", color = NeonNoir.Txt, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("Mengambil game dan artwork resmi…", color = NeonNoir.Txt2, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun NeonCatalogErrorState(message: String, onRetry: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = NeonNoir.Ink900),
        shape = RoundedCornerShape(NeonNoir.RadiusMd),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .border(1.dp, NeonNoir.Danger, RoundedCornerShape(NeonNoir.RadiusMd))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("Katalog GFN tidak dapat dimuat", color = NeonNoir.Danger, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(5.dp))
            Text(message, color = NeonNoir.Txt2, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = NeonNoir.Amber, contentColor = NeonNoir.AmberInk),
                modifier = Modifier.height(NeonNoir.MinTouchTarget)
            ) {
                Text("Coba lagi", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun NeonCatalogEmptyState(onRetry: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = NeonNoir.Ink900),
        shape = RoundedCornerShape(NeonNoir.RadiusMd),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .border(1.dp, NeonNoir.Line, RoundedCornerShape(NeonNoir.RadiusMd))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("Katalog GFN kosong", color = NeonNoir.Txt, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(5.dp))
            Text("API GFN belum mengembalikan game. Tidak ada game contoh yang ditampilkan.", color = NeonNoir.Txt2, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = NeonNoir.Ink850, contentColor = NeonNoir.Amber),
                modifier = Modifier
                    .height(NeonNoir.MinTouchTarget)
                    .border(1.dp, NeonNoir.Line, RoundedCornerShape(NeonNoir.RadiusMd))
            ) {
                Text("Muat ulang", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun NeonGfnCatalogRail(
    games: List<NeonGame>,
    totalCount: Int,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    loadMoreError: String?,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
    onGameClick: (NeonGame) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Katalog GeForce NOW",
                color = NeonNoir.Txt,
                fontSize = 16.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.sp
            )
            Text(
                text = "${games.size} dari $totalCount",
                color = NeonNoir.Txt2,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Spacer(modifier = Modifier.width(6.dp)) }
            items(games, key = { it.id }) { game ->
                NeonGfnCatalogCard(game = game, onClick = { onGameClick(game) })
            }
            if (hasMore) {
                item(key = "catalog-load-more") {
                    Box(
                        modifier = Modifier
                            .width(124.dp)
                            .height(208.dp)
                            .clip(RoundedCornerShape(NeonNoir.RadiusMd))
                            .background(NeonNoir.Ink900)
                            .border(1.dp, NeonNoir.Line, RoundedCornerShape(NeonNoir.RadiusMd)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLoadingMore) {
                            CircularProgressIndicator(color = NeonNoir.Amber, strokeWidth = 2.dp)
                        } else {
                            Button(
                                onClick = onLoadMore,
                                colors = ButtonDefaults.buttonColors(containerColor = NeonNoir.Ink850, contentColor = NeonNoir.Amber),
                                modifier = Modifier.padding(8.dp)
                            ) {
                                Text("Muat 48 game lagi", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.width(6.dp)) }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Input, RTX, dan co-op ditampilkan bila tercantum di metadata GFN. Katalog publik yang dipakai tidak mengembalikan FPS per game.",
            color = NeonNoir.Txt3,
            fontSize = 10.5.sp,
            modifier = Modifier.padding(horizontal = 18.dp)
        )
        loadMoreError?.let { message ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(message, color = NeonNoir.Danger, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Button(
                    onClick = onRetryLoadMore,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonNoir.Ink850, contentColor = NeonNoir.Amber),
                    modifier = Modifier.height(NeonNoir.MinTouchTarget)
                ) {
                    Text("Coba lagi", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun NeonGfnCatalogCard(game: NeonGame, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(124.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(width = 124.dp, height = 156.dp)
                .clip(RoundedCornerShape(NeonNoir.RadiusMd))
                .background(NeonNoir.Ink850)
                .border(1.dp, NeonNoir.Line, RoundedCornerShape(NeonNoir.RadiusMd))
        ) {
            GfnCatalogArtwork(
                imageUrl = game.artworkUrl,
                placeholder = game.inputBadge,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(7.dp)
                    .background(if (game.tagType == "free") NeonNoir.Amber else NeonNoir.Ink950, RoundedCornerShape(NeonNoir.RadiusSm))
                    .border(1.dp, if (game.tagType == "free") NeonNoir.Amber else NeonNoir.Line, RoundedCornerShape(NeonNoir.RadiusSm))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = (game.tag ?: "GFN").uppercase(),
                    color = if (game.tagType == "free") NeonNoir.AmberInk else NeonNoir.Txt,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp)
                    .background(NeonNoir.Ink950.copy(alpha = 0.88f), RoundedCornerShape(NeonNoir.RadiusSm))
                    .border(1.dp, NeonNoir.Line, RoundedCornerShape(NeonNoir.RadiusSm))
                    .padding(horizontal = 5.dp, vertical = 3.dp)
            ) {
                Text(text = game.inputBadge, color = NeonNoir.Txt, fontSize = 11.sp)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = game.title,
            color = NeonNoir.Txt,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = game.meta,
            color = NeonNoir.Txt3,
            fontSize = 9.sp,
            lineHeight = 11.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GfnCatalogArtwork(imageUrl: String?, placeholder: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<Bitmap?>(initialValue = imageUrl?.let(CatalogArtworkCache::get), key1 = imageUrl) {
        if (value == null && imageUrl?.startsWith("https://") == true) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    CatalogArtworkCache.get(imageUrl)
                        ?: decodeDownsampledArtwork(imageUrl)?.also { CatalogArtworkCache.put(imageUrl, it) }
                }.getOrNull()
            }
        }
    }
    // Cache the ImageBitmap conversion so recompositions don't re-wrap every frame.
    val imageBitmap = remember(bitmap) { bitmap?.asImageBitmap() }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = "Artwork game dari GeForce NOW",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(text = placeholder, color = NeonNoir.Txt2, fontSize = 14.sp)
        }
    }
}

/**
 * Two-pass decode with downsampling: box art / hero images are 1080p-4K, but the
 * slots render at ~124dp-160dp. Decoding at full resolution (~8-16 MB per bitmap)
 * churned the 12 MB LruCache, forced constant re-downloads, and risked OOM.
 */
private const val ARTWORK_MAX_DIMENSION = 512

private fun decodeDownsampledArtwork(imageUrl: String): Bitmap? {
    val connection = URL(imageUrl).openConnection() as? java.net.HttpURLConnection ?: return null
    try {
        connection.connectTimeout = 8_000
        connection.readTimeout = 10_000
        val source = connection.inputStream
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(source, null, bounds)
        source.close()

        var sampleSize = 1
        while (bounds.outWidth / (sampleSize * 2) >= ARTWORK_MAX_DIMENSION ||
            bounds.outHeight / (sampleSize * 2) >= ARTWORK_MAX_DIMENSION
        ) {
            sampleSize *= 2
        }

        val input = connection.inputStream
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val bitmap = BitmapFactory.decodeStream(input, null, options)
        input.close()
        return bitmap
    } finally {
        connection.disconnect()
    }
}

private object CatalogArtworkCache {
    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun get(key: String?): Bitmap? = key?.let(cache::get)
    fun put(key: String, bitmap: Bitmap) = cache.put(key, bitmap)
}
