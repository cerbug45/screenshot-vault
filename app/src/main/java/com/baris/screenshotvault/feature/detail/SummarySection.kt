package com.baris.screenshotvault.feature.detail

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.VisualAnalysisEntity
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.vision.Summary
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Screenshot

@get:StringRes
val ContentFormat.label: Int?
    get() = when (this) {
        ContentFormat.SCREENSHOT -> R.string.format_screenshot
        ContentFormat.CAMERA_PHOTO -> R.string.format_photo
        ContentFormat.SCAN -> R.string.format_scan
        ContentFormat.GRAPHIC -> R.string.format_graphic
        ContentFormat.UNKNOWN -> null
    }

/** One or two sentences on what the image is and shows, made only of what analysis has stored. */
@Composable
internal fun SummarySection(item: Screenshot, visual: VisualAnalysisEntity?) {
    val summary = Summary.of(visual?.labels, LocalConfiguration.current.locales[0].language)
    val lines = listOfNotNull(
        summary.seen.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.summary_seen, it.joinToString(", ")) },
        summary.maybe.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.summary_maybe, it.joinToString(", ")) },
    )
    Group {
        GroupRow(
            title = item.format.label?.let { stringResource(it) } ?: stringResource(R.string.summary_title),
            icon = R.drawable.ic_eye,
            text = when {
                lines.isNotEmpty() -> lines.joinToString("\n")
                visual == null || visual.state != "DONE" -> stringResource(R.string.summary_pending)
                else -> stringResource(R.string.summary_nothing)
            },
        )
    }
}
