package com.karmakameleon.android.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// Whether KarmaKameleonTheme is dark, read from its surface color (always ours, even with dynamic colors). Unlike
// isSystemInDarkTheme(), this matches the theme when it differs from the system setting, as in the dark screenshot
// tests.
@Composable
@ReadOnlyComposable
private fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

// The light and dark palettes share some colors on purpose, so the duplication check skips them.
// CPD-OFF
private val LightColorScheme =
    lightColorScheme(
        primary = Color(0xFFFF4500), // Reddit orange
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFDBD0),
        onPrimaryContainer = Color(0xFF3A0A00),
        secondary = Color(0xFF0079D3), // Reddit blue
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFD4E3FF),
        onSecondaryContainer = Color(0xFF001C3A),
        tertiary = Color(0xFF46A508),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFC6F68D),
        onTertiaryContainer = Color(0xFF0F2000),
        error = Color(0xFFBA1A1A),
        onError = Color.White,
        errorContainer = Color(0xFF8C1D18),
        onErrorContainer = Color(0xFFF9DEDC),
        background = Color.White,
        onBackground = Color(0xFF1A1A1A),
        surface = Color(0xFFFAFAFA), // Action bar, reply bar
        onSurface = Color(0xFF1A1A1A),
        surfaceContainer = Color(0xFFF5F5F5), // nav bar
        surfaceContainerHighest = Color(0xFFEFEFEF), // post card background
        surfaceVariant = Color(0xFFE8E8E8), // vote chip background
        onSurfaceVariant = Color(0xFF4A4A4A),
        outline = Color(0xFF808080),
        outlineVariant = Color(0xFFD0D0D0),
        inverseSurface = Color(0xFF2A2A2A),
        inverseOnSurface = Color(0xFFF0F0F0),
        inversePrimary = Color(0xFFFFB59E),
    )

private val DarkColorScheme =
    darkColorScheme(
        primary = Color(0xFFFF662E),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFDBD0),
        onPrimaryContainer = Color(0xFF3A0A00),
        secondary = Color(0xFFD4E3FF),
        onSecondary = Color(0xFF001C3A),
        secondaryContainer = Color(0xFF0079D3),
        onSecondaryContainer = Color.White,
        tertiary = Color(0xFF46A508),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFC6F68D),
        onTertiaryContainer = Color(0xFF0F2000),
        error = Color(0xFFBA1A1A),
        onError = Color.White,
        errorContainer = Color(0xFF8C1D18),
        onErrorContainer = Color(0xFFF9DEDC),
        background = Color(0xFF1A1A1A),
        onBackground = Color(0xFFE0E0E0),
        surface = Color(0xFF2A2A2A), // Action bar, reply bar
        onSurface = Color(0xFFE0E0E0),
        surfaceContainer = Color(0xFF191919), // nav bar
        surfaceContainerHighest = Color(0xFF262626), // post card background
        surfaceVariant = Color(0xFF3A3A3A), // vote chip background
        onSurfaceVariant = Color(0xFFB0B0B0),
        outline = Color(0xFF808080),
        outlineVariant = Color(0xFF4A4A4A),
        inverseSurface = Color(0xFFE0E0E0),
        inverseOnSurface = Color(0xFF2A2A2A),
        inversePrimary = Color(0xFFFFB59E),
    )
// CPD-ON

data class VoteColors(
    val upvoteColor: Color,
    val downvoteColor: Color,
)

@Composable
fun voteColors(darkTheme: Boolean = isDarkTheme()): VoteColors =
    VoteColors(
        upvoteColor = if (darkTheme) Color(0xFFFF662E) else Color(0xFFFF4500),
        downvoteColor = Color(0xFF7193FF),
    )

data class PostFlairColors(
    // The NSFW, Spoiler and Pinned chips are filled with these colors, the same in both themes.
    val nsfwChipColor: Color,
    val onNsfwChipColor: Color,
    val spoilerChipColor: Color,
    val onSpoilerChipColor: Color,
    val pinnedChipColor: Color,
    val onPinnedChipColor: Color,
    // Text on subreddit-colored flairs; whichever contrasts more with the flair is used
    val flairDarkTextColor: Color,
    val flairLightTextColor: Color,
)

private val PostFlairColorValues =
    PostFlairColors(
        nsfwChipColor = Color(0xFFD32F2F),
        onNsfwChipColor = Color.White,
        spoilerChipColor = Color(0xFFFFD700),
        onSpoilerChipColor = Color.Black,
        pinnedChipColor = Color(0xFF2E7D32),
        onPinnedChipColor = Color.White,
        flairDarkTextColor = Color.Black,
        flairLightTextColor = Color.White,
    )

fun postFlairColors(): PostFlairColors = PostFlairColorValues

data class CommentColors(
    val depthColors: List<Color>,
    val selectedBackground: Color,
    val linkedBackground: Color, // the comment a link points to
    val replyTargetOutline: Color, // around the comment or post being replied to, or the comment being edited
    val submitterColor: Color,
    val moderatorColor: Color,
    val adminColor: Color,
    val ownCommentColor: Color,
)

private val LightCommentColors =
    CommentColors(
        depthColors =
            listOf(
                Color(0xFFFF4500),
                Color(0xFF0079D3),
                Color(0xFF46A508),
                Color(0xFFFFD635),
                Color(0xFF7193FF),
                Color(0xFFFF66AC),
            ),
        selectedBackground = Color(0xFF0079D3).copy(alpha = 0.08f),
        linkedBackground = Color(0xFFFFF6C8),
        replyTargetOutline = Color(0xFF0079D3),
        submitterColor = Color(0xFF0079D3),
        moderatorColor = Color(0xFF46A508),
        adminColor = Color(0xFFFF4500),
        ownCommentColor = Color(0xFFFF0000),
    )

private val DarkCommentColors = LightCommentColors.copy(linkedBackground = Color(0xFF3D3820), replyTargetOutline = Color(0xFF4FA8F0))

@Composable
@ReadOnlyComposable
fun commentColors(darkTheme: Boolean = isDarkTheme()): CommentColors = if (darkTheme) DarkCommentColors else LightCommentColors

data class MessageColors(
    val selectedBackground: Color,
    val newMessageColor: Color,
)

private val MessageColorValues =
    MessageColors(
        selectedBackground = Color(0xFF0079D3).copy(alpha = 0.08f),
        newMessageColor = Color(0xFFFF0000),
    )

fun messageColors(): MessageColors = MessageColorValues

data class UserColors(
    // The cake next to a username on its account's cake day.
    val cakeDayColor: Color,
)

private val UserColorValues = UserColors(cakeDayColor = Color(0xFFFF66AC))

fun userColors(): UserColors = UserColorValues

data class MarkdownColors(
    val fadeMaskColor: Color, // erases a wide table's edge where it scrolls; only its alpha matters
)

private val MarkdownColorValues =
    MarkdownColors(
        fadeMaskColor = Color.Black,
    )

fun markdownColors(): MarkdownColors = MarkdownColorValues

// Media UI stays dark in both light and dark mode
data class MediaColors(
    val loopActiveColor: Color,
    val mediaBackgroundColor: Color, // behind videos and fullscreen images
    val overlayBadgeColor: Color, // badge drawn over a thumbnail, e.g. video or gallery count
    val pageIndicatorBackgroundColor: Color, // "2 / 5" pill in the fullscreen image viewer
    val controlsBackgroundColor: Color, // video player control bar
    val onOverlayColor: Color, // icons and text on media, overlays and scrims
    val noAudioColor: Color, // mute icon when a video has no audio track
    val seekBarInactiveTrackColor: Color,
    val blurScrimColor: Color, // darkens a blurred preview
    val hiddenPreviewColor: Color, // stands in for a hidden NSFW or spoiler preview
    val hiddenPreviewHintColor: Color, // "Tap to view" on a hidden preview
    val hiddenNsfwLabelColor: Color, // "NSFW" on a hidden preview
    val hiddenSpoilerLabelColor: Color, // "Spoiler" on a hidden preview
)

private val MediaColorValues =
    MediaColors(
        loopActiveColor = Color(0xFF4FC3F7),
        mediaBackgroundColor = Color.Black,
        overlayBadgeColor = Color.Black.copy(alpha = 0.6f),
        pageIndicatorBackgroundColor = Color.Black.copy(alpha = 0.5f),
        controlsBackgroundColor = Color.Black.copy(alpha = 0.6f),
        onOverlayColor = Color.White,
        noAudioColor = Color.Red,
        seekBarInactiveTrackColor = Color.White.copy(alpha = 0.3f),
        blurScrimColor = Color.Black.copy(alpha = 0.3f),
        hiddenPreviewColor = Color.Black,
        hiddenPreviewHintColor = Color.Gray,
        hiddenNsfwLabelColor = Color(0xFFFF4444),
        hiddenSpoilerLabelColor = Color(0xFFFFD700),
    )

fun mediaColors(): MediaColors = MediaColorValues

data class ReadStateColors(
    val readTitleColor: Color,
)

@Composable
fun readStateColors(darkTheme: Boolean = isDarkTheme()): ReadStateColors =
    ReadStateColors(
        readTitleColor = if (darkTheme) Color(0xFF8090B0) else Color(0xFF516181),
    )

@Composable
fun KarmaKameleonTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val ourColors = if (darkTheme) DarkColorScheme else LightColorScheme
    val colorScheme =
        if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val context = LocalContext.current
            val dynamic = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            // The wallpaper's accent colors, on our own backgrounds and surfaces.
            dynamic.copy(
                background = ourColors.background,
                onBackground = ourColors.onBackground,
                surface = ourColors.surface,
                onSurface = ourColors.onSurface,
                surfaceContainer = ourColors.surfaceContainer,
                surfaceContainerHighest = ourColors.surfaceContainerHighest,
                surfaceVariant = ourColors.surfaceVariant,
                onSurfaceVariant = ourColors.onSurfaceVariant,
            )
        } else {
            ourColors
        }

    TransparentSystemBars(darkTheme)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}

// Draws behind transparent status and navigation bars, with icons that contrast with the theme.
@Composable
private fun TransparentSystemBars(darkTheme: Boolean) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                @Suppress("DEPRECATION")
                window.statusBarColor = Color.Transparent.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = Color.Transparent.toArgb()
            }
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
        }
    }
}
