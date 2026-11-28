package tech.hookin.challengor.ui.screens.support

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Gift
import com.adamglin.phosphoricons.regular.Sparkle
import com.adamglin.phosphoricons.regular.UsersThree
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.SectionTitle
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.neumorphic

/** Prices shown on the support page. Replaced by the real store products once payments are switched on. */
object SupportPrices {
    val donations = listOf("€1.99", "€4.99", "€9.99")
    const val AD_FREE_MONTHLY = "€1.99"
}

/**
 * Explains why connecting with others isn't there yet and how users can help pay for it:
 * donating once or going ad-free with a subscription.
 */
@Composable
fun SupportScreen() {
    var comingSoon by remember { mutableStateOf(false) }

    if (comingSoon) ComingSoonDialog(onDismiss = { comingSoon = false })

    ContentList {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    PhosphorIcons.Regular.UsersThree,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "Connecting with friends is coming",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text("Follow your friends, see each other's progress and do challenges together.")
            }
        }

        item {
            SupportCard(title = "Why it isn't here yet") {
                Text(
                    "Right now everything stays on your phone. Connecting people needs servers, and servers " +
                        "cost money every month. As soon as ads, donations and subscriptions cover those costs, " +
                        "I'll build it.",
                )
            }
        }

        item { SectionTitle("How you can help") }

        item {
            SupportCard(title = "Donate once", icon = PhosphorIcons.Regular.Gift) {
                Text("Any amount helps pay for the servers.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SupportPrices.donations.forEach { price ->
                        OutlinedButton(onClick = { comingSoon = true }) { Text(price) }
                    }
                }
            }
        }

        item {
            SupportCard(title = "Go ad-free", icon = PhosphorIcons.Regular.Sparkle) {
                Text("No ads, and you support development every month.")
                Button(
                    onClick = { comingSoon = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) { Text("${SupportPrices.AD_FREE_MONTHLY} / month") }
            }
        }

        item {
            Text(
                "Payments aren't switched on yet.",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun SupportCard(
    title: String,
    icon: ImageVector? = null,
    content: @Composable () -> Unit,
) {
    OnCard {
        Card(
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (icon != null) Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                content()
            }
        }
    }
}

@Composable
private fun ComingSoonDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Coming soon") },
        text = { Text("Thank you for wanting to support Challengor! Payments will be switched on in a later version.") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}
