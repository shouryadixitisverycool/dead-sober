package dev.trueproof.feature.onboarding.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.trueproof.core.designsystem.theme.eyebrow
import dev.trueproof.feature.onboarding.parallax

/**
 * Eyebrow, headline, and one line of body copy. Each line sits on its own parallax layer, so
 * the block fans apart a little as you swipe.
 */
@Composable
internal fun PageHeader(
    eyebrow: String,
    title: String,
    body: String,
    pageOffset: () -> Float,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = MaterialTheme.typography.displaySmall,
    centered: Boolean = false,
) {
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Text(
            text = eyebrow,
            style = MaterialTheme.typography.eyebrow,
            color = MaterialTheme.colorScheme.primary,
            textAlign = align,
            modifier = Modifier.parallax(pageOffset, depth = 0.1f),
        )
        Text(
            text = title,
            style = titleStyle,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = align,
            modifier = Modifier
                .parallax(pageOffset, depth = 0.22f)
                .semantics { heading() },
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = align,
            modifier = Modifier.parallax(pageOffset, depth = 0.36f),
        )
    }
}
