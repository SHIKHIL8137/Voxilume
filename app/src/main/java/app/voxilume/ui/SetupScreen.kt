package app.voxilume.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.voxilume.R
import app.voxilume.control.Need

/**
 * What is still missing, one button each. It sits on the home screen instead of covering it:
 * the engine can stop during a call, and "Use my real voice" must stay in reach then.
 */
@Composable
fun SetupSteps(needs: List<Need>, onFix: (Need) -> Unit) {
    if (needs.isEmpty()) return
    Text(
        stringResource(R.string.setup),
        Modifier.padding(bottom = 8.dp).semantics { heading() },
        style = typography.titleMedium,
    )
    Panel(Modifier.padding(bottom = 24.dp)) {
        needs.forEachIndexed { i, need ->
            if (i > 0) HorizontalDivider(color = colorScheme.line)
            val (title, why, action) = when (need) {
                Need.DEVELOPER -> Triple(R.string.developer, R.string.developer_why, R.string.developer_do)
                Need.WIFI -> Triple(R.string.wifi, R.string.wifi_why, R.string.wifi_do)
                Need.PAIR -> Triple(R.string.pair, R.string.pair_why, R.string.pair_do)
                Need.DEBUGGING -> Triple(R.string.debugging, R.string.debugging_why, R.string.pair_do)
                Need.ALLOW_ALERTS -> Triple(R.string.allow_alerts, R.string.allow_alerts_why, R.string.allow)
                Need.ALLOW_POPUP -> Triple(R.string.allow_popup, R.string.allow_popup_why, R.string.allow)
                Need.ALLOW_BACKGROUND -> Triple(R.string.allow_background, R.string.allow_background_why, R.string.allow_background_do)
            }
            Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) {
                Text(stringResource(title), style = typography.labelLarge)
                Text(stringResource(why), color = colorScheme.onSurfaceVariant, style = typography.bodyMedium)
                MainButton(stringResource(action), Modifier.padding(top = 8.dp)) { onFix(need) }
            }
        }
    }
}
