package com.karmakameleon.android.ui.components

import androidx.compose.runtime.Immutable

/** One page of the image viewer: an image, or an animated image (a gallery's GIF), which plays as a looping video. */
@Immutable
data class ViewerMedia(
    val url: String,
    val isAnimated: Boolean = false,
    val gifUrl: String? = null,
)
