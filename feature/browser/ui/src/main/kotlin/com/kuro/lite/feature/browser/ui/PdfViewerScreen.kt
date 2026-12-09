package com.kuro.lite.feature.browser.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuro.lite.core.designsystem.component.KuroFadeDivider
import com.kuro.lite.core.designsystem.theme.KuroColors
import com.kuro.lite.core.designsystem.theme.KuroTypography

@Composable
fun PdfViewerScreen(
    pageIndex: Int,
    pageCount: Int,
    renderedBitmap: Bitmap?,
    isLoading: Boolean,
    onClose: () -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit
) {
    var scale by remember(pageIndex) { mutableFloatStateOf(1f) }
    var offset by remember(pageIndex) { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KuroColors.Obsidian)
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(KuroColors.InkSurface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Закрыть",
                            tint = KuroColors.Washi
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "KURO PDF",
                        style = KuroTypography.EditorialDisplay.copy(
                            fontSize = 16.sp,
                            letterSpacing = 2.4.sp
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    if (pageCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = KuroColors.InkElevated,
                            border = BorderStroke(1.dp, KuroColors.HairlineTop)
                        ) {
                            Text(
                                text = "${pageIndex + 1} / $pageCount",
                                style = KuroTypography.Tabular.copy(
                                    fontSize = 12.sp,
                                    color = KuroColors.Ash,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                }
                KuroFadeDivider()
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(pageIndex) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = nextScale
                            offset = if (nextScale > 1f) {
                                offset + pan
                            } else {
                                Offset.Zero
                            }
                        }
                    }
                    .pointerInput(pageIndex) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2f
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    isLoading -> {
                        CircularProgressIndicator(
                            color = KuroColors.Vermilion,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    renderedBitmap != null -> {
                        Image(
                            bitmap = renderedBitmap.asImageBitmap(),
                            contentDescription = "Страница PDF",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y
                                )
                                .background(Color.White)
                        )
                    }
                }
            }
        }

        if (pageCount > 0) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = KuroColors.InkSurface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, KuroColors.HairlineTop),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    IconButton(
                        onClick = onPreviousPage,
                        enabled = pageIndex > 0
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Предыдущая",
                            tint = if (pageIndex > 0) KuroColors.Washi else KuroColors.Mist
                        )
                    }
                    Text(
                        text = "${pageIndex + 1} / $pageCount",
                        style = KuroTypography.Tabular.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = KuroColors.Washi
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                    IconButton(
                        onClick = onNextPage,
                        enabled = pageIndex < pageCount - 1
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Следующая",
                            tint = if (pageIndex < pageCount - 1) KuroColors.Washi else KuroColors.Mist
                        )
                    }
                }
            }
        }
    }
}
