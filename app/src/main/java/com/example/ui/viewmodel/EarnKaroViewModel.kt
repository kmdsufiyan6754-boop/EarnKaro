package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.EarnKaroRepository
import com.example.data.UserPreferencesRepository
import com.example.model.AdRewardClaim
import com.example.model.AppNotification
import com.example.model.AppSetting
import com.example.model.EarnTask
import com.example.model.GiftCardCode
import com.example.model.GiftCardItem
import com.example.model.Quiz
import com.example.model.QuizAttempt
import com.example.model.RedemptionRequest
import com.example.model.ReferralRecord
import com.example.model.RewardTransaction
import com.example.model.TaskSubmission
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.model.Wallet
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class EarnKaroViewModel(
    private val repository: EarnKaroRepository,
    private val prefsRepository: UserPreferencesRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    init {
        viewModelScope.launch {
            val user = Firebase.auth.currentUser
            if (user != null && user.uid == currentUserId) {
                repository.ensureUserProfile(user)
                _isAdmin.value = repository.checkIsAdmin(user)
            }
        }
    }

    private fun <T> Flow<T>.toUiState(label: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing $label", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val userProfile: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId).toUiState("profile")

    val wallet: StateFlow<UiState<Wallet>> =
        repository.observeWallet(currentUserId).toUiState("wallet")

    val transactions: StateFlow<UiState<List<RewardTransaction>>> =
        repository.observeTransactions(currentUserId).toUiState("transactions")

    val tasks: StateFlow<UiState<List<EarnTask>>> =
        repository.observeActiveTasks(currentUserId).toUiState("tasks")

    val taskSubmissions: StateFlow<UiState<List<TaskSubmission>>> =
        repository.observeTaskSubmissions(currentUserId).toUiState("task submissions")

    val quizzes: StateFlow<UiState<List<Quiz>>> =
        repository.observeActiveQuizzes(currentUserId).toUiState("quizzes")

    val quizAttempts: StateFlow<UiState<List<QuizAttempt>>> =
        repository.observeQuizAttempts(currentUserId).toUiState("quiz attempts")

    val adRewards: StateFlow<UiState<List<AdRewardClaim>>> =
        repository.observeAdRewards(currentUserId).toUiState("ad rewards")

    val referrals: StateFlow<UiState<List<ReferralRecord>>> =
        repository.observeReferrals(currentUserId).toUiState("referrals")

    val giftCards: StateFlow<UiState<List<GiftCardItem>>> =
        repository.observeGiftCards(currentUserId).toUiState("gift cards")

    val redemptions: StateFlow<UiState<List<RedemptionRequest>>> =
        repository.observeRedemptions(currentUserId).toUiState("redemptions")

    val notifications: StateFlow<UiState<List<AppNotification>>> =
        repository.observeNotifications(currentUserId).toUiState("notifications")

    val appSettings: StateFlow<AppSetting> =
        repository.observeAppSettings(currentUserId)
            .catch { error ->
                if (error is CancellationException) throw error
                emit(AppSetting())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), AppSetting())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val adminTasks: StateFlow<List<EarnTask>> =
        _isAdmin.flatMapLatest { admin ->
            if (admin) repository.observeAllTasks(currentUserId) else flowOf(emptyList())
        }.catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing admin tasks", error)
            emit(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val adminSubmissions: StateFlow<List<TaskSubmission>> =
        _isAdmin.flatMapLatest { admin ->
            if (admin) repository.observeAllTaskSubmissions(currentUserId) else flowOf(emptyList())
        }.catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing admin submissions", error)
            emit(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val adminRedemptions: StateFlow<List<RedemptionRequest>> =
        _isAdmin.flatMapLatest { admin ->
            if (admin) repository.observeAllRedemptions(currentUserId) else flowOf(emptyList())
        }.catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing admin redemptions", error)
            emit(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val adminGiftCards: StateFlow<List<GiftCardItem>> =
        _isAdmin.flatMapLatest { admin ->
            if (admin) repository.observeAllGiftCards(currentUserId) else flowOf(emptyList())
        }.catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing admin gift cards", error)
            emit(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val adminGiftCardCodes: StateFlow<List<GiftCardCode>> =
        _isAdmin.flatMapLatest { admin ->
            if (admin) repository.observeAllGiftCardCodes(currentUserId) else flowOf(emptyList())
        }.catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing admin gift card codes", error)
            emit(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    fun submitTaskProof(task: EarnTask, proofNote: String, proofUri: String?) {
        launchMessageMutation {
            repository.submitTaskProof(task, proofNote, proofUri)
        }
    }

    fun submitQuizAttempt(quiz: Quiz, selectedAnswers: List<Long>, correctCount: Long) {
        launchMessageMutation {
            repository.submitQuizAttempt(quiz, selectedAnswers, correctCount)
        }
    }

    fun logAdRewardClaim(adUnitId: String, nonce: String) {
        launchMessageMutation {
            repository.logAdRewardClaim(adUnitId, nonce)
        }
    }

    fun applyReferralCode(ownCode: String, friendCode: String) {
        launchMutation("Referral code saved for backend qualification") {
            repository.applyReferralCode(ownCode, friendCode)
        }
    }

    fun requestRedemption(card: GiftCardItem, recipientEmail: String) {
        launchMessageMutation {
            repository.requestRedemption(card, recipientEmail)
        }
    }

    fun setThemeAndLanguage(language: String, themeMode: String) {
        viewModelScope.launch {
            prefsRepository.setLanguage(language)
            prefsRepository.setThemeMode(themeMode)
            val result = repository.updateProfilePreferences(language, themeMode)
            result.onFailure { err ->
                _events.emit(err.localizedMessage ?: "Failed to sync preferences")
            }
        }
    }

    fun requestAccountDeletion() {
        launchMutation("Account deletion request recorded") {
            repository.requestAccountDeletion()
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            repository.markNotificationRead(notificationId)
        }
    }

    fun adminCreateTask(
        title: String,
        description: String,
        instructions: String,
        category: String,
        rewardPoints: Long,
        requiresApproval: Boolean = true
    ) {
        launchMessageMutation {
            repository.adminCreateTask(title, description, instructions, category, rewardPoints, requiresApproval)
        }
    }

    fun adminToggleTaskActive(taskId: String, active: Boolean) {
        launchMessageMutation {
            repository.adminToggleTaskActive(taskId, active)
        }
    }

    fun adminCreateGiftCard(
        giftCardName: String,
        brand: String,
        denominationLabel: String,
        requiredPoints: Long,
        redeemCodesRaw: String,
        expiryDate: String,
        quantity: Long,
        active: Boolean
    ) {
        launchMessageMutation {
            repository.adminCreateGiftCard(
                giftCardName = giftCardName,
                brand = brand,
                denominationLabel = denominationLabel,
                requiredPoints = requiredPoints,
                redeemCodesRaw = redeemCodesRaw,
                expiryDate = expiryDate,
                quantity = quantity,
                active = active
            )
        }
    }

    fun adminUpdateGiftCard(
        cardId: String,
        giftCardName: String,
        brand: String,
        denominationLabel: String,
        requiredPoints: Long,
        expiryDate: String,
        active: Boolean
    ) {
        launchMessageMutation {
            repository.adminUpdateGiftCard(
                cardId = cardId,
                giftCardName = giftCardName,
                brand = brand,
                denominationLabel = denominationLabel,
                requiredPoints = requiredPoints,
                expiryDate = expiryDate,
                active = active
            )
        }
    }

    fun adminAddGiftCardCodes(card: GiftCardItem, redeemCodesRaw: String, expiryDate: String) {
        launchMessageMutation {
            repository.adminAddGiftCardCodes(card, redeemCodesRaw, expiryDate)
        }
    }

    fun adminUpdateGiftCardCode(codeId: String, newCode: String, expiryDate: String) {
        launchMessageMutation {
            repository.adminUpdateGiftCardCode(codeId, newCode, expiryDate)
        }
    }

    fun adminDeleteGiftCardCode(codeId: String) {
        launchMessageMutation {
            repository.adminDeleteGiftCardCode(codeId)
        }
    }

    fun adminDeleteGiftCard(cardId: String) {
        launchMessageMutation {
            repository.adminDeleteGiftCard(cardId)
        }
    }

    fun adminReviewSubmission(submissionId: String, status: String, note: String) {
        launchMessageMutation {
            repository.adminReviewSubmission(submissionId, status, note)
        }
    }

    fun adminUpdateRedemption(redemptionId: String, status: String, note: String) {
        launchMessageMutation {
            repository.adminUpdateRedemption(redemptionId, status, note)
        }
    }

    fun adminUpdateAdSettings(dailyAdLimit: Long, adRewardPoints: Long) {
        launchMessageMutation {
            repository.adminUpdateAdSettings(dailyAdLimit, adRewardPoints)
        }
    }

    private fun launchMutation(successMessage: String, block: suspend () -> Result<Unit>) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = block()
            _isSubmitting.value = false
            result.fold(
                onSuccess = { _events.emit(successMessage) },
                onFailure = { err -> _events.emit(err.localizedMessage ?: "Operation failed") }
            )
        }
    }

    private fun launchMessageMutation(block: suspend () -> Result<String>) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = block()
            _isSubmitting.value = false
            result.fold(
                onSuccess = { msg -> _events.emit(msg) },
                onFailure = { err -> _events.emit(err.localizedMessage ?: "Operation failed") }
            )
        }
    }

    private companion object {
        const val TAG = "EarnKaroVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
