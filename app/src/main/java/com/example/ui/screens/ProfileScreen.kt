package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.AppNotification
import com.example.model.AppSetting
import com.example.model.EarnTask
import com.example.model.GiftCardCode
import com.example.model.GiftCardItem
import com.example.model.RedemptionRequest
import com.example.model.TaskSubmission
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.theme.EmptyStateCard
import com.example.ui.theme.LiquidGlassCard
import com.example.ui.theme.LocalEarnKaroColors
import com.example.ui.theme.SectionHeader
import com.example.ui.theme.StatusPill
import com.example.util.AppStrings

@Composable
fun ProfileScreen(
    strings: AppStrings,
    profileState: UiState<UserProfile?>,
    notificationsState: UiState<List<AppNotification>>,
    themeMode: String,
    language: String,
    isAdmin: Boolean,
    isPrivacyOptionsRequired: Boolean,
    adminTasks: List<EarnTask>,
    adminSubmissions: List<TaskSubmission>,
    adminRedemptions: List<RedemptionRequest>,
    adminGiftCards: List<GiftCardItem>,
    adminGiftCardCodes: List<GiftCardCode>,
    appSettings: AppSetting,
    onThemeAndLanguageChange: (String, String) -> Unit,
    onManagePrivacyConsent: () -> Unit,
    onMarkNotificationRead: (String) -> Unit,
    onRequestAccountDeletion: () -> Unit,
    onSignOut: () -> Unit,
    onAdminCreateTask: (String, String, String, String, Long, Boolean) -> Unit,
    onAdminToggleTaskActive: (String, Boolean) -> Unit,
    onAdminCreateGiftCard: (String, String, String, Long, String, String, Long, Boolean) -> Unit,
    onAdminUpdateGiftCard: (String, String, String, String, Long, String, Boolean) -> Unit,
    onAdminAddGiftCardCodes: (GiftCardItem, String, String) -> Unit,
    onAdminUpdateGiftCardCode: (String, String, String) -> Unit,
    onAdminDeleteGiftCardCode: (String) -> Unit,
    onAdminDeleteGiftCard: (String) -> Unit,
    onAdminReviewSubmission: (String, String, String) -> Unit,
    onAdminUpdateRedemption: (String, String, String) -> Unit,
    onAdminUpdateAdSettings: (Long, Long) -> Unit
) {
    val ext = LocalEarnKaroColors.current
    val profile = (profileState as? UiState.Success)?.data
    val notifications = (notificationsState as? UiState.Success)?.data.orEmpty()

    var showDeleteDialog by remember { mutableStateOf(false) }
    var showCreateTaskDialog by remember { mutableStateOf(false) }
    var showCreateCardDialog by remember { mutableStateOf(false) }
    var showAdSettingsDialog by remember { mutableStateOf(false) }
    var editingGiftCard by remember { mutableStateOf<GiftCardItem?>(null) }
    var managingCodesForCardId by remember { mutableStateOf<String?>(null) }
    var deletingGiftCard by remember { mutableStateOf<GiftCardItem?>(null) }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(strings.accountDeletion) },
            text = {
                Text("Submitting an account deletion request flags your profile for compliance removal by the platform administrator.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRequestAccountDeletion()
                        showDeleteDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger),
                    modifier = Modifier.testTag("confirm_delete_account_button")
                ) { Text("Confirm Request") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCreateTaskDialog) {
        var title by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var instructions by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("survey") }
        var points by remember { mutableStateOf("50") }
        var requiresApproval by remember { mutableStateOf(true) }
        val parsedPoints = points.toLongOrNull()
        val pointsValid = parsedPoints != null && parsedPoints in 1L..10000L
        AlertDialog(
            onDismissRequest = { showCreateTaskDialog = false },
            title = { Text("Publish Verified Task") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.take(100) },
                        label = { Text("Title (min 3 chars)") }
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it.take(600) },
                        label = { Text("Description (min 5 chars)") }
                    )
                    OutlinedTextField(
                        value = instructions,
                        onValueChange = { instructions = it.take(1000) },
                        label = { Text("Instructions (min 5 chars)") }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("survey", "verification", "learning", "partner").forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.take(6)) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = points,
                        onValueChange = { points = it.filter { c -> c.isDigit() }.take(5) },
                        label = { Text("Reward Points (1 - 10,000)") },
                        isError = points.isNotEmpty() && !pointsValid
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Require Admin Approval",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(
                            checked = requiresApproval,
                            onCheckedChange = { requiresApproval = it }
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAdminCreateTask(
                            title,
                            desc,
                            instructions,
                            category,
                            parsedPoints!!,
                            requiresApproval
                        )
                        showCreateTaskDialog = false
                    },
                    enabled = title.trim().length >= 3 &&
                        desc.trim().length >= 5 &&
                        instructions.trim().length >= 5 &&
                        pointsValid
                ) { Text("Publish") }
            },
            dismissButton = { TextButton(onClick = { showCreateTaskDialog = false }) { Text("Cancel") } }
        )
    }

    if (showCreateCardDialog) {
        AddGiftCardDialog(
            onDismiss = { showCreateCardDialog = false },
            onSubmit = { name, brand, valueLabel, points, codesRaw, expiry, qty, active ->
                onAdminCreateGiftCard(name, brand, valueLabel, points, codesRaw, expiry, qty, active)
                showCreateCardDialog = false
            }
        )
    }

    editingGiftCard?.let { card ->
        EditGiftCardDialog(
            card = card,
            onDismiss = { editingGiftCard = null },
            onSave = { cardId, name, brand, valueLabel, points, expiry, active ->
                onAdminUpdateGiftCard(cardId, name, brand, valueLabel, points, expiry, active)
                editingGiftCard = null
            }
        )
    }

    managingCodesForCardId?.let { cardId ->
        val card = adminGiftCards.firstOrNull { it.id == cardId }
        if (card != null) {
            ManageGiftCardCodesDialog(
                card = card,
                codes = adminGiftCardCodes.filter { it.cardId == card.id },
                onDismiss = { managingCodesForCardId = null },
                onAddCodes = onAdminAddGiftCardCodes,
                onUpdateCode = onAdminUpdateGiftCardCode,
                onDeleteCode = onAdminDeleteGiftCardCode
            )
        }
    }

    deletingGiftCard?.let { card ->
        DeleteGiftCardConfirmDialog(
            card = card,
            onDismiss = { deletingGiftCard = null },
            onConfirm = { target ->
                onAdminDeleteGiftCard(target.id)
                deletingGiftCard = null
            }
        )
    }

    if (showAdSettingsDialog) {
        var limitText by remember(appSettings.dailyAdLimit) {
            mutableStateOf(appSettings.dailyAdLimit.coerceAtLeast(10000L).toString())
        }
        var pointsText by remember(appSettings.adRewardPoints) {
            mutableStateOf(appSettings.adRewardPoints.toString())
        }
        val parsedLimit = limitText.toLongOrNull()
        val parsedPoints = pointsText.toLongOrNull()
        AlertDialog(
            onDismissRequest = { showAdSettingsDialog = false },
            title = { Text("Rewarded Ad Daily Limit") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = limitText,
                        onValueChange = { limitText = it.filter(Char::isDigit).take(6) },
                        label = { Text("Daily Ads Per User (0 - 100,000)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pointsText,
                        onValueChange = { pointsText = it.filter(Char::isDigit).take(4) },
                        label = { Text("Reward Points Per Verified Ad (0 - 1,000)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAdminUpdateAdSettings(parsedLimit ?: 10000L, parsedPoints ?: 15L)
                        showAdSettingsDialog = false
                    },
                    enabled = parsedLimit != null && parsedLimit in 0L..100000L &&
                        parsedPoints != null && parsedPoints in 0L..1000L
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAdSettingsDialog = false }) { Text("Cancel") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // User Identity Card
        item {
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = (profile?.displayName?.firstOrNull() ?: 'E').uppercase(),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile?.displayName ?: "EarnKaro User",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = profile?.email ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(
                                label = profile?.status ?: "active",
                                color = if (profile?.status == "suspended") ext.danger else ext.success
                            )
                            if (isAdmin) {
                                StatusPill(label = "ADMIN", color = ext.goldAccent)
                            }
                        }
                    }
                }
            }
        }

        // Theme & Language Card
        item {
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                SectionHeader(title = strings.settingsAppearance)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = themeMode == "dark",
                        onClick = { onThemeAndLanguageChange(language, "dark") },
                        label = { Text(strings.darkMode) },
                        leadingIcon = { Icon(Icons.Rounded.DarkMode, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("theme_dark_chip")
                    )
                    FilterChip(
                        selected = themeMode == "light",
                        onClick = { onThemeAndLanguageChange(language, "light") },
                        label = { Text(strings.lightMode) },
                        leadingIcon = { Icon(Icons.Rounded.LightMode, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("theme_light_chip")
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = language == "en",
                        onClick = { onThemeAndLanguageChange("en", themeMode) },
                        label = { Text("English") },
                        leadingIcon = { Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("lang_en_chip")
                    )
                    FilterChip(
                        selected = language == "hi",
                        onClick = { onThemeAndLanguageChange("hi", themeMode) },
                        label = { Text("हिन्दी") },
                        modifier = Modifier.testTag("lang_hi_chip")
                    )
                }
                if (isPrivacyOptionsRequired) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onManagePrivacyConsent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manage_privacy_consent_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Manage Privacy & Ad Consent")
                    }
                }
            }
        }

        // Spark vs Blaze Transparency Card
        item {
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = ext.goldAccent)
                    Text(
                        text = strings.backendNoticeTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.backendNoticeBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Notifications
        item {
            SectionHeader(
                title = strings.notifications,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            )
        }

        if (notifications.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.Notifications,
                    title = "All caught up",
                    message = "Server updates on task approvals, quiz credits, and gift cards appear here.",
                    modifier = Modifier.widthIn(max = 680.dp)
                )
            }
        } else {
            items(notifications, key = { it.id }) { note ->
                LiquidGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                    contentPadding = 14.dp,
                    onClick = { if (!note.read) onMarkNotificationRead(note.id) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(note.title, style = MaterialTheme.typography.titleMedium)
                            Text(note.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!note.read) {
                            StatusPill(label = "NEW", color = ext.goldAccent)
                        }
                    }
                }
            }
        }

        // Admin Review Section (Only visible when verified admin)
        if (isAdmin) {
            item {
                LiquidGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                    borderColor = ext.goldAccent.copy(alpha = 0.6f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = ext.goldAccent)
                        Text(strings.adminConsole, style = MaterialTheme.typography.titleLarge)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { showCreateTaskDialog = true },
                            modifier = Modifier.weight(1f)
                        ) { Text("+ Task") }
                        Button(
                            onClick = { showCreateCardDialog = true },
                            modifier = Modifier.weight(1f)
                        ) { Text("+ Gift Card") }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { showAdSettingsDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_ad_settings_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Daily Ad Limit: ${appSettings.dailyAdLimit}/day • ${appSettings.adRewardPoints} PTS/ad (Edit)")
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Tasks: ${adminTasks.size} • Pending Submissions: ${adminSubmissions.count { it.status == "pending" }} • Pending Redemptions: ${adminRedemptions.count { it.status == "pending" }}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    adminTasks.forEach { task ->
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${task.title} (+${task.rewardPoints} PTS • ${task.category})",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onAdminToggleTaskActive(task.id, !task.active) }) {
                                Text(if (task.active) "Pause" else "Activate")
                            }
                        }
                    }
                    adminSubmissions.filter { it.status == "pending" }.forEach { sub ->
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${sub.taskTitle} (+${sub.rewardPoints} PTS): ${sub.proofNote}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onAdminReviewSubmission(sub.id, "approved", "Verified & approved") }) {
                                Text("Approve")
                            }
                            TextButton(onClick = { onAdminReviewSubmission(sub.id, "rejected", "Insufficient proof") }) {
                                Text("Reject", color = ext.danger)
                            }
                        }
                    }
                    adminRedemptions.filter { it.status == "pending" }.forEach { req ->
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${req.brand} ${req.denominationLabel} (${req.pointsCost} PTS) -> ${req.recipientEmail}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onAdminUpdateRedemption(req.id, "delivered", "Gift card code delivered") }) {
                                Text("Assign & Deliver")
                            }
                            TextButton(onClick = { onAdminUpdateRedemption(req.id, "rejected", "Cancelled by admin") }) {
                                Text("Reject", color = ext.danger)
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    GiftCardManagementSection(
                        adminGiftCards = adminGiftCards,
                        adminGiftCardCodes = adminGiftCardCodes,
                        onAddGiftCardClick = { showCreateCardDialog = true },
                        onEditGiftCard = { editingGiftCard = it },
                        onManageCodes = { managingCodesForCardId = it.id },
                        onDeleteGiftCard = { deletingGiftCard = it }
                    )
                }
            }
        }

        // Account Actions
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showDeleteDialog = true },
                    enabled = profile?.deletionRequested != true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("delete_account_button"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = ext.danger)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (profile?.deletionRequested == true) strings.accountDeletionConfirm else strings.accountDeletion,
                        color = ext.danger
                    )
                }

                Button(
                    onClick = onSignOut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("sign_out_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.signOut, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
