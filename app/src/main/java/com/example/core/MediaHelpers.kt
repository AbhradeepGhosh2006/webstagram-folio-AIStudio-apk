package com.example.core

import android.content.Context
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.example.ui.theme.TopicPalette

fun resolveDrawableOrUrl(raw: String?): Any? {
    if (raw.isNullOrBlank()) return null
    return when (raw) {
        "drawable://img_sample_vfx_1797878471852" -> R.drawable.img_sample_vfx_1797878471852
        "drawable://img_sample_film_1797878472944" -> R.drawable.img_sample_film_1797878472944
        "drawable://img_sample_cooking_1797878472572" -> R.drawable.img_sample_cooking_1797878472572
        "drawable://img_empty_feed_1797878470386" -> R.drawable.img_empty_feed_1797878470386
        else -> raw
    }
}

fun formatRelativeTime(timestampMillis: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestampMillis
    val minutes = diff / 60_000L
    val hours = diff / 3_600_000L
    val days = diff / 86_400_000L
    return when {
        diff < 0 -> formatArticleDate(timestampMillis)
        minutes < 1 -> "Just now"
        minutes < 60 -> "${minutes}m ago"
        hours < 24 -> "${hours}h ago"
        days < 7 -> "${days}d ago"
        else -> formatArticleDate(timestampMillis)
    }
}

fun formatArticleDate(timestampMillis: Long): String {
    val cal = java.util.Calendar.getInstance()
    val currentYear = cal.get(java.util.Calendar.YEAR)
    cal.timeInMillis = timestampMillis
    val year = cal.get(java.util.Calendar.YEAR)
    val pattern = if (year == currentYear) "MMM d" else "MMM d, yyyy"
    return java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault())
        .format(java.util.Date(timestampMillis))
}

fun isArchiveArticle(timestampMillis: Long): Boolean {
    return (System.currentTimeMillis() - timestampMillis) > 14L * 86_400_000L
}

fun topicColor(colorSeed: Int): Color = TopicPalette[colorSeed.mod(TopicPalette.size)]

val FeedIconOptions: List<Pair<String, ImageVector>> = listOf(
    "layers" to Icons.Rounded.Layers,
    "movie_filter" to Icons.Rounded.MovieFilter,
    "videocam" to Icons.Rounded.Videocam,
    "camera" to Icons.Rounded.CameraAlt,
    "restaurant" to Icons.Rounded.Restaurant,
    "explore" to Icons.Rounded.Explore,
    "palette" to Icons.Rounded.Palette,
    "code" to Icons.Rounded.Code,
    "music" to Icons.Rounded.MusicNote,
    "games" to Icons.Rounded.SportsEsports,
    "sparkles" to Icons.Rounded.AutoAwesome,
    "public" to Icons.Rounded.Public,
)

fun feedIconFor(key: String): ImageVector =
    FeedIconOptions.firstOrNull { it.first == key }?.second ?: Icons.Rounded.Layers

fun shareLink(context: Context, title: String, url: String) {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, "$title\n$url")
    }
    context.startActivity(Intent.createChooser(shareIntent, "Share link"))
}

fun extractFirstUrl(text: String?): String? {
    if (text.isNullOrBlank()) return null
    val match = Regex("""https?://\S+""", RegexOption.IGNORE_CASE).find(text)
    return match?.value?.trimEnd('.', ',', ';', ')', ']')
}
