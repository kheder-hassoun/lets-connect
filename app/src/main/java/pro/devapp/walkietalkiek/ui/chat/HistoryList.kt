package pro.devapp.walkietalkiek.ui.chat

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.core.theme.extra
import pro.devapp.walkietalkiek.link.Transmission
import java.text.DateFormat
import java.util.Date

/** Who talked, when and for how long, newest first, grouped by day. */
@Composable
fun HistoryList(history: List<Transmission>, modifier: Modifier = Modifier) {
    if (history.isEmpty()) {
        Column(
            modifier.fillMaxSize().padding(Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Outlined.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
            Spacer(Modifier.size(Spacing.md))
            Text(
                stringResource(R.string.history_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }
    val rows = remember(history) { history.groupBy { dayKey(it.startedAtMs) }.entries.toList() }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        rows.forEach { (_, items) ->
            item(key = "day-${items.first().startedAtMs}") {
                Text(
                    relativeDay(items.first().startedAtMs),
                    modifier = Modifier.padding(top = Spacing.md, bottom = Spacing.xs, start = Spacing.sm),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(items, key = { it.id }) { TransmissionRow(it) }
        }
    }
}

@Composable
private fun TransmissionRow(item: Transmission) {
    val tint = if (item.outgoing) MaterialTheme.extra.talking else MaterialTheme.extra.listening
    val time = remember(item.startedAtMs) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(item.startedAtMs)) }
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.large)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).background(tint.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            // Arrows describe direction, so they mirror in right-to-left layouts.
            Icon(
                if (item.outgoing) Icons.Rounded.CallMade else Icons.Rounded.CallReceived,
                contentDescription = stringResource(if (item.outgoing) R.string.history_you else R.string.history_them),
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(
                item.peerName.ifBlank { stringResource(R.string.history_unknown) },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                stringResource(if (item.outgoing) R.string.history_outgoing else R.string.history_incoming) + " · " + time,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(formatDuration(item.durationMs), style = MaterialTheme.typography.titleSmall, color = tint)
    }
}

@Composable
private fun formatDuration(ms: Long): String {
    val seconds = ((ms + 500) / 1000).toInt().coerceAtLeast(1)
    return if (seconds < 60) stringResource(R.string.history_duration_seconds, seconds)
    else stringResource(R.string.history_duration_minutes, seconds / 60, seconds % 60)
}

private fun dayKey(ms: Long): Long = ms / DateUtils.DAY_IN_MILLIS + java.util.TimeZone.getDefault().getOffset(ms) / DateUtils.DAY_IN_MILLIS

@Composable
private fun relativeDay(ms: Long): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(ms) {
        DateUtils.getRelativeTimeSpanString(ms, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
            .takeIf { DateUtils.isToday(ms) || DateUtils.isToday(ms + DateUtils.DAY_IN_MILLIS) }
            ?: DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL)
    }
}
