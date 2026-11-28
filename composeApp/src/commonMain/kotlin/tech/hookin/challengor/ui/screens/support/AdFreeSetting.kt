package tech.hookin.challengor.ui.screens.support

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Heart
import tech.hookin.challengor.ui.LocalAppContainer

/** Profile setting row: whether this device is ad-free (and a supporter), with the way to the support page. */
@Composable
fun AdFreeSetting(onOpenSupport: () -> Unit) {
    val entitlements by LocalAppContainer.current.entitlements.entitlements.collectAsStateWithLifecycle()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Ad-free", style = MaterialTheme.typography.bodyLarge)
            Text(
                when {
                    entitlements.adFree -> "Active. Thank you for your support!"
                    entitlements.supporter -> "Off · You're a supporter, thank you!"
                    else -> "Off"
                },
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (entitlements.supporter) {
            Icon(PhosphorIcons.Regular.Heart, contentDescription = "Supporter", tint = MaterialTheme.colorScheme.primary)
        }
        OutlinedButton(onClick = onOpenSupport) { Text(if (entitlements.adFree) "Manage" else "Support") }
    }
}
