package com.siwing.instax.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siwing.instax.data.InstaxPhotoItem
import com.siwing.instax.imaging.ChemicalDevelopmentCurve
import com.siwing.instax.imaging.InstaxCardGeometry
import com.siwing.instax.ui.theme.InstaxChassisBorder
import com.siwing.instax.ui.theme.InstaxChassisSurface
import com.siwing.instax.ui.theme.InstaxGreenAccent
import com.siwing.instax.ui.theme.InstaxPaperCream
import com.siwing.instax.ui.theme.InstaxTextPrimary
import com.siwing.instax.ui.theme.InstaxTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Minimalist full-screen gallery modal launched from the corner stacked paper icon.
 * Syncs with system MediaStore deletions and provides explicit Download & Delete actions.
 */
@Composable
fun InstaxGalleryOverlay(
    photos: List<InstaxPhotoItem>,
    activeDevelopingId: String?,
    activeDevelopingElapsedMs: Long,
    statusMessage: String?,
    onDownloadPhoto: (InstaxPhotoItem) -> Unit,
    onDeletePhoto: (InstaxPhotoItem) -> Unit,
    onDismiss: () -> Unit
) {
    val dateFormatter = remember { SimpleDateFormat("yyyy.MM.dd  HH:mm", Locale.getDefault()) }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF511100F))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (photos.isEmpty()) "相纸盒为空" else "已拍相纸 (${photos.size})",
                    color = InstaxTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(InstaxChassisSurface)
                        .border(1.dp, InstaxChassisBorder, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭相册",
                        tint = InstaxTextPrimary
                    )
                }
            }

            if (photos.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "尚未拍摄拍立得相片",
                        color = InstaxTextSecondary,
                        fontSize = 14.sp
                    )
                }
            } else {
                val pagerState = rememberPagerState(pageCount = { photos.size })

                HorizontalPager(
                    state = pagerState,
                    contentPadding = PaddingValues(horizontal = if (isLandscape) 80.dp else 32.dp),
                    pageSpacing = 18.dp,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { page ->
                    val item = photos[page]
                    var bitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }

                    LaunchedEffect(item.file.absolutePath) {
                        bitmap = withContext(Dispatchers.IO) {
                            runCatching { BitmapFactory.decodeFile(item.file.absolutePath) }.getOrNull()
                        }
                    }

                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        val loaded = bitmap
                        if (loaded != null) {
                            val geometry = remember(loaded.width, loaded.height) {
                                InstaxCardGeometry.forBitmapSize(loaded.width, loaded.height)
                            }
                            val cardModifier = if (isLandscape) {
                                Modifier
                                    .fillMaxHeight(0.92f)
                                    .aspectRatio(geometry.cardAspect)
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(geometry.cardAspect)
                            }
                            val isStillDeveloping = item.id == activeDevelopingId &&
                                activeDevelopingElapsedMs < ChemicalDevelopmentCurve.TOTAL_DURATION_MS

                            if (isStillDeveloping) {
                                InstaxDevelopingCard(
                                    cardImage = loaded.asImageBitmap(),
                                    geometry = geometry,
                                    visualParams = ChemicalDevelopmentCurve.computeVisualParams(
                                        activeDevelopingElapsedMs
                                    ),
                                    modifier = cardModifier
                                )
                            } else {
                                Image(
                                    bitmap = loaded.asImageBitmap(),
                                    contentDescription = "Instax photo ${page + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = cardModifier
                                        .shadow(16.dp, RoundedCornerShape(8.dp))
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            }
                        }
                    }
                }

                val currentIndex = pagerState.currentPage.coerceIn(0, photos.lastIndex)
                val currentItem = photos[currentIndex]

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${currentIndex + 1} / ${photos.size}  ·  ${dateFormatter.format(Date(currentItem.createdAtMillis))}",
                        color = InstaxTextSecondary,
                        fontSize = 12.sp
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(InstaxPaperCream)
                                .clickable(role = Role.Button) { onDownloadPhoto(currentItem) }
                                .padding(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "下载到系统相册",
                                    tint = Color(0xFF161513),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "下载",
                                    color = Color(0xFF161513),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(InstaxChassisSurface)
                                .border(1.dp, InstaxChassisBorder, RoundedCornerShape(18.dp))
                                .clickable(role = Role.Button) { onDeletePhoto(currentItem) }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "删除相片",
                                    tint = InstaxTextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "删除",
                                    color = InstaxTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Transient status feedback pill when user taps Download
        AnimatedVisibility(
            visible = statusMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 72.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xE622201D))
                    .border(1.dp, InstaxChassisBorder, RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(InstaxGreenAccent)
                )
                Text(
                    text = statusMessage ?: "",
                    color = InstaxTextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
