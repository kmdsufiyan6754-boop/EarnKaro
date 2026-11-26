package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val referralCode: String = "",
    val referredByCode: String? = null,
    val status: String = "active",
    val language: String = "en",
    val themeMode: String = "dark",
    val deletionRequested: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Wallet(
    @DocumentId val id: String = "",
    val userId: String = "",
    val availablePoints: Long = 0L,
    val lifetimePoints: Long = 0L,
    val earnedPoints: Long = 0L,
    val redeemedPoints: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RewardTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val type: String = "credit",
    val source: String = "task",
    val points: Long = 0L,
    val referenceId: String = "",
    val title: String = "",
    val status: String = "completed",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EarnTask(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String = "",
    val instructions: String = "",
    val category: String = "survey",
    val rewardPoints: Long = 0L,
    val requiresApproval: Boolean = true,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TaskSubmission(
    @DocumentId val id: String = "",
    val userId: String = "",
    val taskId: String = "",
    val taskTitle: String = "",
    val proofNote: String = "",
    val proofUri: String? = null,
    val rewardPoints: Long = 0L,
    val status: String = "pending",
    val reviewNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReferralRecord(
    @DocumentId val id: String = "",
    val referrerId: String = "",
    val referrerCode: String = "",
    val referredUserId: String = "",
    val referredEmail: String = "",
    val rewardPoints: Long = 0L,
    val status: String = "pending",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QuizQuestion(
    val prompt: String = "",
    val options: List<String> = emptyList(),
    val correctIndex: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class Quiz(
    @DocumentId val id: String = "",
    val title: String = "",
    val category: String = "",
    val description: String = "",
    val rewardPoints: Long = 0L,
    val timeLimitSeconds: Long = 60L,
    val active: Boolean = true,
    val questions: List<QuizQuestion> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QuizAttempt(
    @DocumentId val id: String = "",
    val userId: String = "",
    val quizId: String = "",
    val quizTitle: String = "",
    val selectedAnswers: List<Long> = emptyList(),
    val correctCount: Long = 0L,
    val totalQuestions: Long = 0L,
    val pointsAwarded: Long = 0L,
    val status: String = "submitted",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdRewardClaim(
    @DocumentId val id: String = "",
    val userId: String = "",
    val adUnitId: String = "",
    val nonce: String = "",
    val pointsAwarded: Long = 0L,
    val status: String = "pending_ssv",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GiftCardItem(
    @DocumentId val id: String = "",
    val brand: String = "",
    val title: String = "",
    val denominationLabel: String = "",
    val requiredPoints: Long = 0L,
    val stockCount: Long = 0L,
    val expiryDate: String? = null,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GiftCardCode(
    @DocumentId val id: String = "",
    val cardId: String = "",
    val brand: String = "",
    val giftCardName: String = "",
    val code: String = "",
    val expiryDate: String? = null,
    val status: String = "available",
    val assignedToUserId: String? = null,
    val assignedRedemptionId: String? = null,
    @ServerTimestamp val assignedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RedemptionRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val cardId: String = "",
    val giftCardName: String? = null,
    val brand: String = "",
    val denominationLabel: String = "",
    val pointsCost: Long = 0L,
    val recipientEmail: String = "",
    val status: String = "pending",
    val assignedCode: String? = null,
    val assignedCodeId: String? = null,
    val expiryDate: String? = null,
    val fulfillmentNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppNotification(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val body: String = "",
    val category: String = "system",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppSetting(
    @DocumentId val id: String = "",
    val publicReadable: Boolean = true,
    val dailyAdLimit: Long = 10000L,
    val dailyQuizLimit: Long = 1L,
    val dailyReferralLimit: Long = 10L,
    val referralRewardPoints: Long = 100L,
    val adRewardPoints: Long = 15L,
    val maintenanceMode: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
