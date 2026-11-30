package com.karmakameleon.android.ui.components

import com.karmakameleon.shared.ui.comment.ReplyImage

/** What the reply bar does with images. Where replies can't have them, only [disabledReason] is given. */
data class ReplyImageActions(
    // Why the button that adds an image is disabled, shown when it's tapped. Null where it's enabled. Images the keyboard
    // sends are handled either way.
    val disabledReason: String?,
    val images: List<ReplyImage> = emptyList(),
    // This and attachImageFromUrl return the text to put at the cursor, or null when there's none. Without attachImage,
    // the keyboard's images aren't taken, except GIFs that come with a link, which go in as the link.
    val attachImage: ((location: String, mimeType: String?, linkUrl: String?) -> String?)? = null,
    val attachImageFromUrl: (url: String) -> String? = { null },
    val retryImage: (key: String) -> Unit = {},
    val removeImage: (key: String) -> Unit = {},
)
