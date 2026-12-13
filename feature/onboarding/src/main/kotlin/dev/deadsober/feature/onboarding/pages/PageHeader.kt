package dev.deadsober.feature.onboarding.pages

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
import dev.deadsober.feature.onboarding.parallax

/**
 * The page headline, plus an optional short line under it. Each line sits on its own parallax
 * layer, so the block fans apart a little as you swipe.
 */
@Composable
internal fun PageHeader(
    title: String,
    pageOffset: () -> Float,
    modifier: Modifier = Modifier,
    body: String? = null,
    titleStyle: TextStyle = MaterialTheme.typography.displaySmall,
    centered: Boolean = false,
) {
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Text(
            text = title,
            style = titleStyle,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = align,
            modifier = Modifier
                .parallax(pageOffset, depth = 0.22f)
                .semantics { heading() },
        )
        if (body != null) {
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = align,
                modifier = Modifier.parallax(pageOffset, depth = 0.36f),
            )
        }
    }
}
