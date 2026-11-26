package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ads.AdBannerCard
import com.example.model.GiftCardItem
import com.example.model.RedemptionRequest
import com.example.model.RewardTransaction
import com.example.model.UiState
import com.example.model.Wallet
import com.example.ui.theme.AnimatedPointCounter
import com.example.ui.theme.EmeraldActionButton
import com.example.ui.theme.EmptyStateCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LiquidGlassCard
import com.example.ui.theme.LocalEarnKaroColors
import com.example.ui.theme.SectionHeader
import com.example.ui.theme.StatusPill
import com.example.util.AppStrings

@Composable
fun WalletStoreScreen(
    strings: AppStrings,
    userEmail: String,
    walletState: UiState<Wallet>,
    giftCardsState: UiState<List<GiftCardItem>>,
    redemptionsState: UiState<List<RedemptionRequest>>,
    transactionsState: UiState<List<RewardTransaction>>,
    canRequestAds: Boolean,
    isSubmitting: Boolean,
    onRequestRedemption: (GiftCardItem, String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalEarnKaroColors.current
    val wallet = (walletState as? UiState.Success)?.data ?: Wallet()
    val giftCards = (giftCardsState as? UiState.Success)?.data.orEmpty()
    val redemptions = (redemptionsState as? UiState.Success)?.data.orEmpty()
    val transactions = (transactionsState as? UiState.Success)?.data.orEmpty()

    var selectedCard by remember { mutableStateOf<GiftCardItem?>(null) }
    var recipientEmail by remember(userEmail) { mutableStateOf(userEmail) }

    if (selectedCard != null) {
        val card = selectedCard!!
        val hasEnoughPoints = wallet.availablePoints >= card.requiredPoints
        val inStock = card.stockCount > 0L
        AlertDialog(
            onDismissRequest = { selectedCard = null },
            title = { Text("${card.brand} ${card.denominationLabel}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = card.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!card.expiryDate.isNullOrBlank()) {
                        Text(
                            text = "Valid until: ${card.expiryDate}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Cost: ${card.requiredPoints} PTS • Available: ${wallet.availablePoints} PTS",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (hasEnoughPoints) ext.success else ext.danger
                    )
                    if (!inStock) {
                        Text(
                            text = "Gift Card Out of Stock",
                            style = MaterialTheme.typography.titleSmall,
                            color = ext.danger
                        )
                    }
                    Text(
                        text = "Only verified, unused gift card codes from secure inventory are assigned. Points are deducted only when a real code is assigned.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = recipientEmail,
                        onValueChange = { recipientEmail = it.take(120) },
                        label = { Text("Delivery Email") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("redemption_email_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRequestRedemption(card, recipientEmail)
                        selectedCard = null
                    },
                    enabled = !isSubmitting && inStock && hasEnoughPoints && recipientEmail.contains("@"),
                    modifier = Modifier.testTag("confirm_redemption_button")
                ) {
                    Text(if (inStock) strings.redeemNow else "Gift Card Out of Stock")
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedCard = null }) { Text("Cancel") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Vault Hero & Balance
        item {
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                contentPadding = 0.dp
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_gift_vault),
                    contentDescription = strings.giftCardStore,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp),
                    contentScale = ContentScale.Crop
                )
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = strings.availablePoints,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    when (walletState) {
                        is UiState.Loading -> CircularProgressIndicator()
                        is UiState.Error -> Text(
                            text = walletState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.danger
                        )
                        is UiState.Success -> AnimatedPointCounter(targetPoints = wallet.availablePoints)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${strings.earnedPoints}: ${wallet.earnedPoints} PTS",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.success
                        )
                        Text(
                            text = "${strings.redeemedPoints}: ${wallet.redeemedPoints} PTS",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.goldAccent
                        )
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = strings.giftCardStore,
                subtitle = "Authorized denominations • Verified real code delivery",
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            )
        }

        when (giftCardsState) {
            is UiState.Loading -> item { CircularProgressIndicator() }
            is UiState.Error -> item {
                EmptyStateCard(
                    icon = Icons.Rounded.CardGiftcard,
                    title = "Unable to load catalog",
                    message = giftCardsState.message,
                    modifier = Modifier.widthIn(max = 680.dp)
                )
            }
            is UiState.Success -> {
                if (giftCards.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.CardGiftcard,
                            title = "Gift Card Out of Stock",
                            message = strings.noGiftCardsBody,
                            modifier = Modifier.widthIn(max = 680.dp)
                        )
                    }
                } else {
                    items(giftCards, key = { it.id }) { card ->
                        val inStock = card.stockCount > 0L
                        val enoughPoints = wallet.availablePoints >= card.requiredPoints
                        LiquidGlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 680.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${card.brand} • ${card.denominationLabel}",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = card.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        StatusPill(
                                            label = if (inStock) "${card.stockCount} Available" else "Gift Card Out of Stock",
                                            color = if (inStock) ext.success else ext.danger
                                        )
                                        if (!card.expiryDate.isNullOrBlank()) {
                                            StatusPill(
                                                label = "Exp: ${card.expiryDate}",
                                                color = ext.goldAccent
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${card.requiredPoints} PTS",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = ext.goldAccent
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            EmeraldActionButton(
                                text = when {
                                    !inStock -> "Gift Card Out of Stock"
                                    !enoughPoints -> "Need ${card.requiredPoints - wallet.availablePoints} More PTS"
                                    else -> strings.redeemNow
                                },
                                enabled = inStock && enoughPoints && !isSubmitting,
                                onClick = { selectedCard = card },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("redeem_card_${card.id}")
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "My Redemptions",
                subtitle = "Your assigned gift card codes appear here once verified",
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            )
        }

        if (redemptions.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.CardGiftcard,
                    title = "No redemption requests",
                    message = "Your redeemed gift cards and assigned codes appear here.",
                    modifier = Modifier.widthIn(max = 680.dp)
                )
            }
        } else {
            items(redemptions, key = { it.id }) { req ->
                val color = when (req.status) {
                    "delivered", "approved" -> ext.success
                    "rejected" -> ext.danger
                    else -> ext.warning
                }
                LiquidGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                    contentPadding = 14.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = listOfNotNull(req.giftCardName, "${req.brand} ${req.denominationLabel}")
                                    .distinct()
                                    .joinToString(" • "),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${req.pointsCost} PTS • ${req.recipientEmail}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!req.expiryDate.isNullOrBlank()) {
                                Text(
                                    text = "Expiry: ${req.expiryDate}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!req.fulfillmentNote.isNullOrBlank()) {
                                Text(
                                    text = req.fulfillmentNote,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (req.status == "rejected") ext.danger else ext.goldAccent
                                )
                            }
                        }
                        StatusPill(label = req.status, color = color)
                    }

                    if (req.status == "delivered" && !req.assignedCode.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, ext.success.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Assigned Redeem Code",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.success
                                    )
                                    Text(
                                        text = req.assignedCode,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.testTag("assigned_code_${req.id}")
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("Gift Card Code", req.assignedCode))
                                        onShowMessage("Gift card code copied!")
                                    },
                                    modifier = Modifier.testTag("copy_code_${req.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy Gift Card Code",
                                        modifier = Modifier.size(20.dp),
                                        tint = ext.success
                                    )
                                }
                            }
                        }
                    } else if (req.status == "pending") {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Awaiting real gift card code assignment (points are deducted only on delivery).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = strings.recentTransactions,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            )
        }

        if (transactions.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                    title = strings.noTransactionsTitle,
                    message = strings.noTransactionsBody,
                    modifier = Modifier.widthIn(max = 680.dp)
                )
            }
        } else {
            items(transactions, key = { it.id }) { tx ->
                TransactionRowCard(
                    tx = tx,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                )
            }
        }

        item {
            AdBannerCard(
                canRequestAds = canRequestAds,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            )
        }
    }
}

