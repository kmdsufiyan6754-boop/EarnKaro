package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AppSetting
import com.example.model.ReferralRecord
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.theme.EmeraldActionButton
import com.example.ui.theme.EmptyStateCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LiquidGlassCard
import com.example.ui.theme.LocalEarnKaroColors
import com.example.ui.theme.SectionHeader
import com.example.ui.theme.StatusPill
import com.example.util.AppStrings

@Composable
fun ReferScreen(
    strings: AppStrings,
    profileState: UiState<UserProfile?>,
    referralsState: UiState<List<ReferralRecord>>,
    settings: AppSetting,
    isSubmitting: Boolean,
    onApplyReferralCode: (String, String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ext = LocalEarnKaroColors.current
    val profile = (profileState as? UiState.Success)?.data
    val myCode = profile?.referralCode ?: "EKMEMBER"
    val referrals = (referralsState as? UiState.Success)?.data.orEmpty()
    var friendCodeInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Text(
                    text = strings.yourReferralCode,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = myCode,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = ext.goldAccent
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Earn ${settings.referralRewardPoints} PTS per qualified friend (limit: ${settings.dailyReferralLimit}/day). Self-referrals and duplicate accounts are blocked server-side.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(myCode))
                            onShowMessage("Referral code copied: $myCode")
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("copy_referral_button"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                        Spacer(Modifier.padding(4.dp))
                        Text(strings.copyCode)
                    }
                    EmeraldActionButton(
                        text = strings.shareInvite,
                        icon = Icons.Rounded.Share,
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Join EarnKaro and earn verified rewards! Use my referral code: $myCode"
                                )
                            }
                            context.startActivity(Intent.createChooser(shareIntent, strings.shareInvite))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("share_referral_button")
                    )
                }
            }
        }

        // Apply friend's referral code
        item {
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                SectionHeader(title = strings.enterFriendCode)
                Spacer(Modifier.height(10.dp))
                if (!profile?.referredByCode.isNullOrBlank()) {
                    StatusPill(
                        label = "Applied: ${profile?.referredByCode}",
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    OutlinedTextField(
                        value = friendCodeInput,
                        onValueChange = { friendCodeInput = it.uppercase().take(16) },
                        label = { Text("Referral Code") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("friend_referral_input")
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { onApplyReferralCode(myCode, friendCodeInput) },
                        enabled = !isSubmitting && friendCodeInput.trim().length >= 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("apply_referral_button"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(strings.applyCode)
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = strings.referralHistory,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            )
        }

        if (referrals.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.GroupAdd,
                    title = "No referrals tracked yet",
                    message = "Share your unique code. Qualified referrals appear here after server verification.",
                    modifier = Modifier.widthIn(max = 680.dp)
                )
            }
        } else {
            items(referrals, key = { it.id }) { ref ->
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
                                text = ref.referredEmail,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Reward: ${ref.rewardPoints} PTS",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val pillColor = when (ref.status) {
                            "qualified" -> ext.success
                            "rejected" -> ext.danger
                            else -> ext.warning
                        }
                        StatusPill(label = ref.status, color = pillColor)
                    }
                }
            }
        }
    }
}
