package tech.hookin.challengor.ui.screens.support

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import tech.hookin.challengor.ui.navigation.DemoLaunch
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Gift
import com.adamglin.phosphoricons.regular.Heart
import com.adamglin.phosphoricons.regular.Sparkle
import com.adamglin.phosphoricons.regular.UsersThree
import tech.hookin.challengor.data.billing.BillingStore
import tech.hookin.challengor.data.billing.SupportProduct
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.SectionTitle
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.neumorphic

/**
 * Explains why connecting with others isn't there yet and how users can help pay for it:
 * a tip (one-time in-app purchase, unlocks nothing) or the monthly ad-free subscription.
 * Builds without a store or an API key show "Purchases are not available yet".
 */
@Composable
fun SupportScreen() {
    val container = LocalAppContainer.current
    SupportScreen(viewModel { SupportViewModel(container) })
}

@Composable
fun SupportScreen(viewModel: SupportViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val open: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }

    state.message?.let { MessageDialog(it, onDismiss = viewModel::dismissMessage) }

    // Debug screenshots open the page at the ways to help.
    val listState = rememberLazyListState()
    val thanks = state.entitlements.adFree || state.entitlements.supporter
    LaunchedEffect(Unit) {
        if (!DemoLaunch.scrollToOffers) return@LaunchedEffect
        DemoLaunch.scrollToOffers = false
        delay(300)
        listState.scrollToItem(if (thanks) 2 else 1)
    }

    ContentList(state = listState) {
        item { Intro() }

        if (thanks) {
            item { ThankYouCard(state, onManage = state.manageSubscriptionUrl?.let { url -> { open(url) } }) }
        }

        item { SectionTitle("How you can help") }

        when {
            state.available -> {
                item { AdFreeCard(state, onBuy = { viewModel.buy(SupportProduct.AD_FREE_MONTHLY) }, onRetry = viewModel::loadPrices, open = open) }
                item { TipCard(state, onTip = viewModel::buy, onRetry = viewModel::loadPrices) }
                item { StoreActions(state, onRestore = viewModel::restore, open = open) }
            }
            state.allowsExternalDonations -> item { WebDonationCard(open) }
            else -> item { NotAvailableCard() }
        }
    }
}

@Composable
private fun Intro() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
        SupportCard(title = "Why it isn't here yet") {
            Text(
                "Right now everything stays on your phone. Connecting people needs servers, and servers " +
                    "cost money every month. As soon as ads, tips and subscriptions cover those costs, " +
                    "I'll build it.",
            )
        }
    }
}

@Composable
private fun ThankYouCard(state: SupportUiState, onManage: (() -> Unit)?) {
    SupportCard(title = if (state.entitlements.adFree) "You're ad-free" else "You're a supporter", icon = PhosphorIcons.Regular.Heart) {
        Text(
            if (state.entitlements.adFree) {
                "Thank you for supporting Challengor every month. No ads for you, anywhere in the app."
            } else {
                "Thank you for your tip! It helps pay for the servers."
            },
        )
        if (state.entitlements.adFree && onManage != null) {
            OutlinedButton(onClick = onManage) { Text("Manage subscription") }
        }
    }
}

@Composable
private fun AdFreeCard(state: SupportUiState, onBuy: () -> Unit, onRetry: () -> Unit, open: (String) -> Unit) {
    SupportCard(title = "Go ad-free", icon = PhosphorIcons.Regular.Sparkle) {
        Text("No ads anywhere in the app, and you support development every month.")
        val price = state.subscriptionPrice
        when {
            state.entitlements.adFree -> Text("Active. Thank you!", fontWeight = FontWeight.SemiBold)
            price != null -> Button(
                onClick = onBuy,
                enabled = !state.busy,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            ) {
                if (state.buying == SupportProduct.AD_FREE_MONTHLY) Spinner() else Text("${price.formattedPrice} / month")
            }
            else -> PricesUnavailable(state.pricesState, onRetry)
        }
        Text(
            subscriptionDisclosure(state.store, price?.formattedPrice ?: SupportProduct.AD_FREE_MONTHLY.fallbackPrice),
            style = MaterialTheme.typography.bodySmall,
        )
        LegalLinks(state.store, open)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TipCard(state: SupportUiState, onTip: (SupportProduct) -> Unit, onRetry: () -> Unit) {
    SupportCard(title = "Leave a tip", icon = PhosphorIcons.Regular.Gift) {
        Text("A one-time thank-you that helps pay for the servers. It doesn't unlock anything.")
        val tips = state.tipPrices
        if (tips.isEmpty()) {
            PricesUnavailable(state.pricesState, onRetry)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tips.forEach { tip ->
                    OutlinedButton(onClick = { onTip(tip.product) }, enabled = !state.busy) {
                        if (state.buying == tip.product) Spinner() else Text(tip.formattedPrice)
                    }
                }
            }
        }
    }
}

@Composable
private fun StoreActions(state: SupportUiState, onRestore: () -> Unit, open: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onRestore, enabled = !state.busy) {
            if (state.restoring) Spinner() else Text("Restore purchases")
        }
        state.manageSubscriptionUrl?.let { url ->
            TextButton(onClick = { open(url) }) { Text("Manage subscription") }
        }
    }
}

@Composable
private fun WebDonationCard(open: (String) -> Unit) {
    SupportCard(title = "Leave a tip", icon = PhosphorIcons.Regular.Gift) {
        if (SupportLinks.WEB_DONATION_URL.isNotEmpty()) {
            Text("Any amount helps pay for the servers. Opens a donation page.")
            Button(onClick = { open(SupportLinks.WEB_DONATION_URL) }) { Text("Donate") }
        } else {
            Text("Tips and the ad-free subscription are available in the Android and iPhone apps.")
        }
    }
}

@Composable
private fun NotAvailableCard() {
    SupportCard(title = "Purchases are not available yet", icon = PhosphorIcons.Regular.Gift) {
        Text(
            "Soon you can leave a tip or go ad-free for ${SupportProduct.AD_FREE_MONTHLY.fallbackPrice} a month here. " +
                "Thank you for wanting to support Challengor!",
        )
    }
}

@Composable
private fun PricesUnavailable(state: PricesState, onRetry: () -> Unit) {
    when (state) {
        PricesState.LOADING -> Spinner()
        PricesState.LOADED -> Text("Not available in the store yet.", style = MaterialTheme.typography.bodySmall)
        PricesState.FAILED -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Prices couldn't be loaded.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onRetry) { Text("Try again") }
        }
    }
}

@Composable
private fun LegalLinks(store: BillingStore, open: (String) -> Unit) {
    val terms = if (store == BillingStore.APP_STORE) SupportLinks.APPLE_TERMS_URL else SupportLinks.GOOGLE_PLAY_TERMS_URL
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { open(terms) }) { Text("Terms of Use") }
        if (SupportLinks.PRIVACY_POLICY_URL.isNotEmpty()) {
            TextButton(onClick = { open(SupportLinks.PRIVACY_POLICY_URL) }) { Text("Privacy Policy") }
        }
    }
}

/** What Apple (guideline 3.1.2) and Google ask to be shown next to a subscription button. */
internal fun subscriptionDisclosure(store: BillingStore, price: String): String {
    val account = if (store == BillingStore.APP_STORE) "Apple ID" else "Google Play"
    val cancelRule = if (store == BillingStore.APP_STORE) {
        "unless you turn it off at least 24 hours before the end of the current month; " +
            "the renewal is charged within the 24 hours before that"
    } else {
        "unless you cancel before the end of the current month"
    }
    return "Challengor Ad-free is a monthly subscription for $price per month, charged to your $account account " +
        "when you confirm. It renews automatically every month $cancelRule. You can manage or cancel it any time " +
        "in your $account account settings."
}

@Composable
private fun MessageDialog(message: SupportMessage, onDismiss: () -> Unit) {
    val (title, text) = when (message) {
        is SupportMessage.ThankYouTip -> "Thank you!" to
            "Your ${message.price} tip helps keep Challengor running. You're now a supporter."
        SupportMessage.Subscribed -> "You're ad-free" to "Thank you for supporting Challengor! The ads are gone."
        SupportMessage.Pending -> "Waiting for approval" to
            "The purchase is waiting for approval. It's applied as soon as the store confirms it."
        is SupportMessage.Restored -> if (message.found) {
            "Purchases restored" to "Your purchases are back on this device."
        } else {
            "Nothing to restore" to "No earlier purchases were found for this store account."
        }
        is SupportMessage.Error -> "That didn't work" to message.text
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

@Composable
private fun Spinner() {
    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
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
