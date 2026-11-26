package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.GiftCardCode
import com.example.model.GiftCardItem
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalEarnKaroColors
import com.example.ui.theme.StatusPill

@Composable
fun GiftCardManagementSection(
    adminGiftCards: List<GiftCardItem>,
    adminGiftCardCodes: List<GiftCardCode>,
    onAddGiftCardClick: () -> Unit,
    onEditGiftCard: (GiftCardItem) -> Unit,
    onManageCodes: (GiftCardItem) -> Unit,
    onDeleteGiftCard: (GiftCardItem) -> Unit
) {
    val ext = LocalEarnKaroColors.current
    val availableTotal = adminGiftCardCodes.count { it.status == "available" }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.CardGiftcard, contentDescription = null, tint = ext.goldAccent)
                Column {
                    Text(
                        text = "Gift Card Management",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Cards: ${adminGiftCards.size} • Unused Real Codes: $availableTotal",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            OutlinedButton(
                onClick = onAddGiftCardClick,
                modifier = Modifier.testTag("admin_add_gift_card_btn")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Add Card")
            }
        }

        if (adminGiftCards.isEmpty()) {
            Text(
                text = "No gift cards in catalog yet. Tap Add Card to enter real gift card inventory.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            adminGiftCards.forEach { card ->
                val cardCodes = adminGiftCardCodes.filter { it.cardId == card.id }
                val unusedCount = cardCodes.count { it.status == "available" }
                val assignedCount = cardCodes.count { it.status == "assigned" }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${card.title} (${card.brand} • ${card.denominationLabel})",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${card.requiredPoints} PTS • Stock: ${card.stockCount} (Unused: $unusedCount, Used: $assignedCount)" +
                                    if (!card.expiryDate.isNullOrBlank()) " • Exp: ${card.expiryDate}" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            label = if (card.active) "Active" else "Inactive",
                            color = if (card.active) ext.success else ext.danger
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { onManageCodes(card) }) {
                            Icon(Icons.Rounded.Key, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Codes ($unusedCount)")
                        }
                        TextButton(onClick = { onEditGiftCard(card) }) {
                            Icon(Icons.Rounded.Edit, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Edit")
                        }
                        TextButton(onClick = { onDeleteGiftCard(card) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = ext.danger)
                            Spacer(Modifier.width(4.dp))
                            Text("Delete", color = ext.danger)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddGiftCardDialog(
    onDismiss: () -> Unit,
    onSubmit: (
        giftCardName: String,
        brand: String,
        denominationLabel: String,
        requiredPoints: Long,
        redeemCodesRaw: String,
        expiryDate: String,
        quantity: Long,
        active: Boolean
    ) -> Unit
) {
    var giftCardName by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var valueLabel by remember { mutableStateOf("₹100") }
    var requiredPoints by remember { mutableStateOf("1000") }
    var redeemCodesRaw by remember { mutableStateOf("") }
    var expiryDate by remember { mutableStateOf("2027-12-31") }
    var quantity by remember { mutableStateOf("1") }
    var active by remember { mutableStateOf(true) }

    val parsedCodes = remember(redeemCodesRaw) {
        redeemCodesRaw.split('\n', '\r', ',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }
    val parsedPoints = requiredPoints.toLongOrNull()
    val parsedQty = quantity.toLongOrNull()
    val codesValid = parsedCodes.isNotEmpty() &&
        parsedCodes.all { it.length in 4..120 } &&
        parsedQty != null &&
        parsedQty in 1L..500L &&
        parsedCodes.size.toLong() == parsedQty

    val canSubmit = giftCardName.trim().length >= 2 &&
        brand.trim().length >= 2 &&
        valueLabel.trim().isNotEmpty() &&
        parsedPoints != null &&
        parsedPoints in 10L..1000000L &&
        codesValid

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Gift Card Inventory") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = giftCardName,
                    onValueChange = { giftCardName = it.take(100) },
                    label = { Text("Gift Card Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it.take(60) },
                    label = { Text("Brand Name (e.g. Amazon)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = valueLabel,
                    onValueChange = { valueLabel = it.take(40) },
                    label = { Text("Gift Card Value (e.g. ₹100 / $10)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = requiredPoints,
                    onValueChange = { requiredPoints = it.filter { c -> c.isDigit() }.take(7) },
                    label = { Text("Required User Points (min 10)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = quantity,
                    onValueChange = { quantity = it.filter { c -> c.isDigit() }.take(3) },
                    label = { Text("Gift Card Quantity") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = redeemCodesRaw,
                    onValueChange = { redeemCodesRaw = it.take(12000) },
                    label = { Text("Actual Redeem Code(s)") },
                    supportingText = {
                        Text(
                            "Real codes entered: ${parsedCodes.size} (must match Quantity = ${parsedQty ?: 0}; separate multiple by newline/comma). Never enter fake codes."
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = expiryDate,
                    onValueChange = { expiryDate = it.take(40) },
                    label = { Text("Expiry Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (active) "Status: Active" else "Status: Inactive",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(checked = active, onCheckedChange = { active = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(
                        giftCardName,
                        brand,
                        valueLabel,
                        parsedPoints!!,
                        redeemCodesRaw,
                        expiryDate,
                        parsedQty!!,
                        active
                    )
                },
                enabled = canSubmit
            ) { Text("Save Gift Card") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EditGiftCardDialog(
    card: GiftCardItem,
    onDismiss: () -> Unit,
    onSave: (
        cardId: String,
        giftCardName: String,
        brand: String,
        denominationLabel: String,
        requiredPoints: Long,
        expiryDate: String,
        active: Boolean
    ) -> Unit
) {
    var giftCardName by remember(card.id) { mutableStateOf(card.title) }
    var brand by remember(card.id) { mutableStateOf(card.brand) }
    var valueLabel by remember(card.id) { mutableStateOf(card.denominationLabel) }
    var requiredPoints by remember(card.id) { mutableStateOf(card.requiredPoints.toString()) }
    var expiryDate by remember(card.id) { mutableStateOf(card.expiryDate.orEmpty()) }
    var active by remember(card.id) { mutableStateOf(card.active) }
    val parsedPoints = requiredPoints.toLongOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Gift Card") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = giftCardName,
                    onValueChange = { giftCardName = it.take(100) },
                    label = { Text("Gift Card Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it.take(60) },
                    label = { Text("Brand Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = valueLabel,
                    onValueChange = { valueLabel = it.take(40) },
                    label = { Text("Gift Card Value") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = requiredPoints,
                    onValueChange = { requiredPoints = it.filter { c -> c.isDigit() }.take(7) },
                    label = { Text("Required User Points") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = expiryDate,
                    onValueChange = { expiryDate = it.take(40) },
                    label = { Text("Expiry Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (active) "Status: Active" else "Status: Inactive",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(checked = active, onCheckedChange = { active = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        card.id,
                        giftCardName,
                        brand,
                        valueLabel,
                        parsedPoints!!,
                        expiryDate,
                        active
                    )
                },
                enabled = giftCardName.trim().length >= 2 &&
                    brand.trim().length >= 2 &&
                    valueLabel.trim().isNotEmpty() &&
                    parsedPoints != null &&
                    parsedPoints in 10L..1000000L
            ) { Text("Update") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ManageGiftCardCodesDialog(
    card: GiftCardItem,
    codes: List<GiftCardCode>,
    onDismiss: () -> Unit,
    onAddCodes: (GiftCardItem, String, String) -> Unit,
    onUpdateCode: (codeId: String, newCode: String, expiryDate: String) -> Unit,
    onDeleteCode: (codeId: String) -> Unit
) {
    val ext = LocalEarnKaroColors.current
    var newCodesRaw by remember { mutableStateOf("") }
    var newExpiry by remember(card.id) { mutableStateOf(card.expiryDate.orEmpty()) }
    var editingCode by remember { mutableStateOf<GiftCardCode?>(null) }
    var editCodeText by remember { mutableStateOf("") }
    var editCodeExpiry by remember { mutableStateOf("") }

    if (editingCode != null) {
        val codeObj = editingCode!!
        AlertDialog(
            onDismissRequest = { editingCode = null },
            title = { Text("Edit Unused Redeem Code") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editCodeText,
                        onValueChange = { editCodeText = it.take(120) },
                        label = { Text("Actual Redeem Code") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = editCodeExpiry,
                        onValueChange = { editCodeExpiry = it.take(40) },
                        label = { Text("Expiry Date (YYYY-MM-DD)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateCode(codeObj.id, editCodeText, editCodeExpiry)
                        editingCode = null
                    },
                    enabled = editCodeText.trim().length in 4..120
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingCode = null }) { Text("Cancel") }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${card.brand} ${card.denominationLabel} Codes") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newCodesRaw,
                    onValueChange = { newCodesRaw = it.take(8000) },
                    label = { Text("Add Real Redeem Code(s)") },
                    supportingText = { Text("Separate multiple real codes by newline or comma.") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newExpiry,
                    onValueChange = { newExpiry = it.take(40) },
                    label = { Text("Expiry Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        onAddCodes(card, newCodesRaw, newExpiry)
                        newCodesRaw = ""
                    },
                    enabled = newCodesRaw.trim().length >= 4,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("+ Add Real Codes to Stock") }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                if (codes.isEmpty()) {
                    Text(
                        text = "No redeem codes stored for this gift card.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    codes.forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.code,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                                Text(
                                    text = if (entry.status == "available") {
                                        "Available" + if (!entry.expiryDate.isNullOrBlank()) " • Exp: ${entry.expiryDate}" else ""
                                    } else {
                                        "Assigned to ${entry.assignedToUserId?.take(10) ?: "user"}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (entry.status == "available") ext.success else ext.goldAccent
                                )
                            }
                            if (entry.status == "available") {
                                IconButton(
                                    onClick = {
                                        editingCode = entry
                                        editCodeText = entry.code
                                        editCodeExpiry = entry.expiryDate.orEmpty()
                                    }
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit code")
                                }
                                IconButton(onClick = { onDeleteCode(entry.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete code", tint = ext.danger)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun DeleteGiftCardConfirmDialog(
    card: GiftCardItem,
    onDismiss: () -> Unit,
    onConfirm: (GiftCardItem) -> Unit
) {
    val ext = LocalEarnKaroColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete Gift Card") },
        text = {
            Text(
                "Remove \"${card.title}\" (${card.brand} ${card.denominationLabel}) and its unused codes? Assigned redemption records are preserved."
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(card) },
                colors = ButtonDefaults.buttonColors(containerColor = ext.danger)
            ) { Text("Delete") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
