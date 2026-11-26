package com.example.data

import android.content.Context
import com.example.BuildConfig
import com.example.R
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
import com.example.model.UserProfile
import com.example.model.Wallet
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

class EarnKaroRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> Flow<T>.handleFirestoreErrors(uid: String, op: OperationType, path: String): Flow<T> =
        this.catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, op, path)
            }
            throw error
        }

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val safeName = (user.displayName?.trim()?.takeIf { it.isNotEmpty() } ?: "EarnKaro Member").take(80)
                val safeEmail = (user.email?.trim()?.takeIf { it.length >= 3 } ?: "${uid.take(8)}@earnkaro.app").take(120)
                val refCode = ("EK" + uid.filter { it.isLetterOrDigit() }.take(6)).uppercase().padEnd(6, 'X')
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "referralCode" to refCode,
                    "status" to "active",
                    "language" to "en",
                    "themeMode" to "dark",
                    "deletionRequested" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun checkIsAdmin(user: FirebaseUser?): Boolean {
        if (user == null) return false
        if (user.email == "kmdsufiyan6754@gmail.com" && user.isEmailVerified) return true
        return try {
            val snap = db.collection("admins").document(user.uid).get().await()
            snap.exists()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .handleFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    fun observeWallet(userId: String): Flow<Wallet> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "wallets/$uid"
        emitAll(
            db.collection("wallets").document(uid)
                .snapshots()
                .map { snap ->
                    snap.toObject(Wallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: Wallet(userId = uid)
                }
                .handleFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    fun observeTransactions(userId: String): Flow<List<RewardTransaction>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "transactions"
        emitAll(
            db.collection(path)
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(RewardTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    private fun DocumentSnapshot.toEarnTaskOrNull(): EarnTask? {
        val parsed = toObject(EarnTask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return null
        val resolvedPoints = (get("rewardPoints") as? Number)?.toLong()
            ?: (get("reward_points") as? Number)?.toLong()
            ?: parsed.rewardPoints
        val reqApproval = getBoolean("requiresApproval") ?: parsed.requiresApproval
        return parsed.copy(rewardPoints = resolvedPoints, requiresApproval = reqApproval)
    }

    fun observeActiveTasks(userId: String): Flow<List<EarnTask>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "tasks"
        emitAll(
            db.collection(path)
                .whereEqualTo("active", true)
                .snapshots()
                .map { snap ->
                    snap.documents
                        .mapNotNull { it.toEarnTaskOrNull() }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeAllTasks(userId: String): Flow<List<EarnTask>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "tasks"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.documents
                        .mapNotNull { it.toEarnTaskOrNull() }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeTaskSubmissions(userId: String): Flow<List<TaskSubmission>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "taskSubmissions"
        emitAll(
            db.collection(path)
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(TaskSubmission::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeActiveQuizzes(userId: String): Flow<List<Quiz>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "quizzes"
        emitAll(
            db.collection(path)
                .whereEqualTo("active", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Quiz::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeQuizAttempts(userId: String): Flow<List<QuizAttempt>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "quizAttempts"
        emitAll(
            db.collection(path)
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(QuizAttempt::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeAdRewards(userId: String): Flow<List<AdRewardClaim>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "adRewards"
        emitAll(
            db.collection(path)
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AdRewardClaim::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeReferrals(userId: String): Flow<List<ReferralRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "referrals"
        emitAll(
            db.collection(path)
                .whereEqualTo("referrerId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ReferralRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    private fun isExpiryDatePast(expiryDate: String?): Boolean {
        val raw = expiryDate?.trim().orEmpty()
        if (raw.isEmpty() || raw.equals("No Expiry", ignoreCase = true)) return false
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = sdf.parse(raw) ?: return false
            val todayStr = sdf.format(Date())
            val today = sdf.parse(todayStr) ?: return false
            parsed.before(today)
        } catch (_: Exception) {
            false
        }
    }

    private fun parseRealCodes(raw: String): List<String> =
        raw.split('\n', '\r', ',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    fun observeGiftCards(userId: String): Flow<List<GiftCardItem>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "giftCards"
        emitAll(
            db.collection(path)
                .whereEqualTo("active", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(GiftCardItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { !isExpiryDatePast(it.expiryDate) }
                        .sortedBy { it.requiredPoints }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeRedemptions(userId: String): Flow<List<RedemptionRequest>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "redemptions"
        emitAll(
            db.collection(path)
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(RedemptionRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeNotifications(userId: String): Flow<List<AppNotification>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "notifications"
        emitAll(
            db.collection(path)
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AppNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeAppSettings(userId: String): Flow<AppSetting> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "appSettings"
        emitAll(
            db.collection(path)
                .whereEqualTo("publicReadable", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .firstOrNull() ?: AppSetting()
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    // --- Admin Streams (subscribed ONLY when verified admin) ---
    fun observeAllTaskSubmissions(userId: String): Flow<List<TaskSubmission>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "taskSubmissions"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.toObjects(TaskSubmission::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeAllRedemptions(userId: String): Flow<List<RedemptionRequest>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "redemptions"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.toObjects(RedemptionRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeAllGiftCards(userId: String): Flow<List<GiftCardItem>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "giftCards"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.toObjects(GiftCardItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeAllGiftCardCodes(userId: String): Flow<List<GiftCardCode>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "giftCardCodes"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.toObjects(GiftCardCode::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    // --- User Mutations (All wrapped in Result<T> & aligned with firestore.rules) ---

    suspend fun submitTaskProof(
        task: EarnTask,
        proofNote: String,
        proofUri: String?
    ): Result<String> {
        val uid = auth.currentUser?.uid
        val submissionId = "${uid ?: "unauth"}_${task.id}"
        val docRef = db.collection("taskSubmissions").document(submissionId)
        return try {
            val currentUid = requireUserId()
            val trimmedNote = proofNote.trim()
            require(trimmedNote.length in 3..500) { "Proof note must be between 3 and 500 characters." }
            require(task.id.isNotBlank()) { "Invalid task ID." }
            val safeUri = proofUri?.trim()?.takeIf { it.isNotEmpty() }?.take(500)

            // Fetch authoritative task config from Firestore
            val taskSnap = db.collection("tasks").document(task.id).get().await()
            if (!taskSnap.exists() || taskSnap.getBoolean("active") != true) {
                return Result.failure(IllegalStateException("This task is no longer active."))
            }
            val authoritativePoints = ((taskSnap.get("rewardPoints") as? Number)?.toLong()
                ?: (taskSnap.get("reward_points") as? Number)?.toLong()
                ?: task.rewardPoints).coerceIn(1L, 10000L)
            val authoritativeTitle = (taskSnap.getString("title") ?: task.title).take(100)
            val requiresApproval = taskSnap.getBoolean("requiresApproval") ?: task.requiresApproval

            // Prevent duplicate submissions / rewards for the same task
            val existingSub = docRef.get().await()
            if (existingSub.exists()) {
                when (existingSub.getString("status")) {
                    "approved" -> return Result.failure(
                        IllegalStateException("Reward already claimed for this task. Duplicate rewards are not allowed.")
                    )
                    "pending" -> return Result.failure(
                        IllegalStateException("You already submitted this task. It is pending admin approval.")
                    )
                    "rejected" -> {
                        val updatePayload = mutableMapOf<String, Any>(
                            "proofNote" to trimmedNote,
                            "rewardPoints" to authoritativePoints,
                            "status" to "pending",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        if (safeUri != null) {
                            updatePayload["proofUri"] = safeUri
                        }
                        docRef.update(updatePayload).await()
                        return Result.success("Proof resubmitted! Waiting for admin review.")
                    }
                }
            }

            val payload = mutableMapOf<String, Any>(
                "userId" to currentUid,
                "taskId" to task.id,
                "taskTitle" to authoritativeTitle,
                "proofNote" to trimmedNote,
                "rewardPoints" to authoritativePoints,
                "status" to "pending",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (safeUri != null) {
                payload["proofUri"] = safeUri
            }
            docRef.set(payload).await()

            if (!requiresApproval && configuredBackendUrlOrNull() != null) {
                val backendRes = callBackendJson("/api/tasks/complete", mapOf("submissionId" to submissionId))
                if (backendRes.isSuccess) {
                    return Result.success("Task verified! +$authoritativePoints PTS added to your wallet.")
                }
            }

            Result.success("Proof submitted! +$authoritativePoints PTS will be credited after admin approval.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun submitQuizAttempt(
        quiz: Quiz,
        selectedAnswers: List<Long>,
        correctCount: Long
    ): Result<String> {
        val docRef = db.collection("quizAttempts").document()
        return try {
            val uid = requireUserId()
            require(quiz.id.isNotBlank()) { "Invalid quiz ID." }
            require(selectedAnswers.isNotEmpty() && selectedAnswers.size <= 20) { "Invalid answer set." }
            val payload = mapOf(
                "userId" to uid,
                "quizId" to quiz.id,
                "quizTitle" to quiz.title.take(100),
                "selectedAnswers" to selectedAnswers,
                "correctCount" to correctCount.coerceIn(0L, 20L),
                "totalQuestions" to quiz.questions.size.toLong().coerceIn(1L, 20L),
                "pointsAwarded" to 0L, // Server-authoritative grading credits points on backend
                "status" to "submitted",
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()

            if (configuredBackendUrlOrNull() != null) {
                val backendRes = callBackendJson("/api/quizzes/grade", mapOf("attemptId" to docRef.id))
                if (backendRes.isSuccess) {
                    val json = backendRes.getOrNull()
                    val awarded = json?.optLong("awarded", 0L) ?: 0L
                    return if (awarded > 0L) {
                        Result.success("Quiz passed! +$awarded PTS credited to your wallet.")
                    } else {
                        Result.success("Quiz graded — minimum passing score not reached.")
                    }
                }
            }

            Result.success("Quiz submitted for server-side grading & verification.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun logAdRewardClaim(adUnitId: String, nonce: String): Result<String> {
        val safeNonce = nonce.trim().take(80)
        val docRef = db.collection("adRewards").document(safeNonce.ifBlank { UUID.randomUUID().toString() })
        return try {
            val uid = requireUserId()
            require(safeNonce.length >= 8) { "Invalid SSV verification nonce." }

            // Handle case where Google AdMob SSV callback already arrived and verified this nonce
            val existing = docRef.get().await()
            if (existing.exists()) {
                val status = existing.getString("status")
                val awarded = (existing.get("pointsAwarded") as? Number)?.toLong() ?: 0L
                return if (status == "verified") {
                    Result.success("Rewarded ad verified! +$awarded PTS credited to your wallet.")
                } else {
                    Result.success("Rewarded ad claim recorded — awaiting SSV verification.")
                }
            }

            val payload = mapOf(
                "userId" to uid,
                "adUnitId" to adUnitId.take(100),
                "nonce" to safeNonce,
                "pointsAwarded" to 0L, // Server-side verification callback sets points
                "status" to "pending_ssv",
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success("Rewarded ad completed — awaiting backend SSV verification before crediting points.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun applyReferralCode(ownReferralCode: String, friendCode: String): Result<Unit> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}"
        return try {
            val currentUid = requireUserId()
            val normalized = friendCode.trim().uppercase()
            require(normalized.length in 4..16) { "Referral code must be 4-16 characters." }
            require(normalized != ownReferralCode.uppercase()) { "Self-referral is prohibited." }
            db.collection("users").document(currentUid).update(
                mapOf(
                    "referredByCode" to normalized,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun requestRedemption(card: GiftCardItem, recipientEmail: String): Result<String> {
        val docRef = db.collection("redemptions").document()
        return try {
            val uid = requireUserId()
            val cleanEmail = recipientEmail.trim()
            require(cleanEmail.length in 3..120 && cleanEmail.contains("@")) { "Valid recipient email required." }
            require(card.id.isNotBlank()) { "Invalid gift card ID." }

            // Verify authoritative gift card catalog state & real stock
            val cardSnap = db.collection("giftCards").document(card.id).get().await()
            if (!cardSnap.exists() || cardSnap.getBoolean("active") != true) {
                return Result.failure(IllegalStateException("This gift card is currently unavailable."))
            }
            val expiry = cardSnap.getString("expiryDate")?.trim()?.takeIf { it.isNotEmpty() }
            if (isExpiryDatePast(expiry)) {
                return Result.failure(IllegalStateException("This gift card has expired."))
            }
            val stock = (cardSnap.get("stockCount") as? Number)?.toLong() ?: 0L
            if (stock <= 0L) {
                return Result.failure(IllegalStateException("Gift Card Out of Stock"))
            }
            val authoritativePoints = ((cardSnap.get("requiredPoints") as? Number)?.toLong() ?: card.requiredPoints)
                .coerceIn(10L, 1000000L)
            val authoritativeTitle = (cardSnap.getString("title") ?: card.title).take(100)
            val authoritativeBrand = (cardSnap.getString("brand") ?: card.brand).take(60)
            val authoritativeDenom = (cardSnap.getString("denominationLabel") ?: card.denominationLabel).take(40)

            // Verify authoritative wallet balance before proceeding
            val walletSnap = db.collection("wallets").document(uid).get().await()
            val avail = (walletSnap.get("availablePoints") as? Number)?.toLong() ?: 0L
            if (avail < authoritativePoints) {
                return Result.failure(
                    IllegalStateException("Insufficient points ($avail PTS available, $authoritativePoints PTS required).")
                )
            }

            // If backend server is configured, run instant server-side atomic code assignment & wallet debit
            if (configuredBackendUrlOrNull() != null) {
                val backendRes = callBackendJson(
                    "/api/redemptions/redeem",
                    mapOf("cardId" to card.id, "recipientEmail" to cleanEmail)
                )
                return backendRes.fold(
                    onSuccess = {
                        Result.success("Gift card redeemed! Your real code is ready in My Redemptions.")
                    },
                    onFailure = { err ->
                        Result.failure(err)
                    }
                )
            }

            // Spark / client-only fallback: create pending request without deducting points until admin assigns real code
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "cardId" to card.id,
                "giftCardName" to authoritativeTitle,
                "brand" to authoritativeBrand,
                "denominationLabel" to authoritativeDenom,
                "pointsCost" to authoritativePoints,
                "recipientEmail" to cleanEmail,
                "status" to "pending",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (expiry != null) {
                payload["expiryDate"] = expiry.take(40)
            }
            docRef.set(payload).await()
            Result.success("Redemption request submitted! Points are deducted only when a real code is assigned.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(language: String, themeMode: String): Result<Unit> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}"
        return try {
            val currentUid = requireUserId()
            require(language in listOf("en", "hi"))
            require(themeMode in listOf("dark", "light", "system"))
            db.collection("users").document(currentUid).update(
                mapOf(
                    "language" to language,
                    "themeMode" to themeMode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun requestAccountDeletion(): Result<Unit> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}"
        return try {
            val currentUid = requireUserId()
            db.collection("users").document(currentUid).update(
                mapOf(
                    "deletionRequested" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        val path = "notifications/$notificationId"
        return try {
            requireUserId()
            require(notificationId.isNotBlank())
            db.collection("notifications").document(notificationId).update(
                mapOf(
                    "read" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Admin Actions (Enforced by firestore.rules isAdmin() + atomic transactions) ---

    suspend fun adminCreateTask(
        title: String,
        description: String,
        instructions: String,
        category: String,
        rewardPoints: Long,
        requiresApproval: Boolean = true
    ): Result<String> {
        val docRef = db.collection("tasks").document()
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(100)
            val cleanDesc = description.trim().take(600)
            val cleanInst = instructions.trim().take(1000)
            require(cleanTitle.length >= 3) { "Task title must be at least 3 characters." }
            require(cleanDesc.length >= 5) { "Task description must be at least 5 characters." }
            require(cleanInst.length >= 5) { "Task instructions must be at least 5 characters." }
            require(category in listOf("survey", "verification", "learning", "partner")) { "Invalid task category." }
            require(rewardPoints in 1L..10000L) { "Reward points must be between 1 and 10,000." }

            val payload = mapOf(
                "title" to cleanTitle,
                "description" to cleanDesc,
                "instructions" to cleanInst,
                "category" to category,
                "rewardPoints" to rewardPoints,
                "reward_points" to rewardPoints,
                "requiresApproval" to requiresApproval,
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            writeAdminLog(uid, "CREATE_TASK", docRef.path, "Created task: $cleanTitle (+$rewardPoints PTS)")
            Result.success("Task \"$cleanTitle\" published (+$rewardPoints PTS).")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun adminToggleTaskActive(taskId: String, active: Boolean): Result<String> {
        val docRef = db.collection("tasks").document(taskId)
        return try {
            val uid = requireUserId()
            require(taskId.isNotBlank())
            docRef.update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            writeAdminLog(uid, if (active) "ACTIVATE_TASK" else "PAUSE_TASK", docRef.path, "active=$active")
            Result.success(if (active) "Task activated." else "Task paused.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun adminCreateGiftCard(
        giftCardName: String,
        brand: String,
        denominationLabel: String,
        requiredPoints: Long,
        redeemCodesRaw: String,
        expiryDate: String,
        quantity: Long,
        active: Boolean
    ): Result<String> {
        val cardRef = db.collection("giftCards").document()
        return try {
            val uid = requireUserId()
            val cleanName = giftCardName.trim().take(100)
            val cleanBrand = brand.trim().take(60)
            val cleanValue = denominationLabel.trim().take(40)
            val cleanExpiry = expiryDate.trim().take(40)
            require(cleanName.length >= 2) { "Gift card name must be at least 2 characters." }
            require(cleanBrand.length >= 2) { "Brand name must be at least 2 characters." }
            require(cleanValue.isNotEmpty()) { "Gift card value is required." }
            require(requiredPoints in 10L..1000000L) { "Required points must be between 10 and 1,000,000." }
            require(quantity in 1L..500L) { "Gift card quantity must be between 1 and 500." }
            if (cleanExpiry.isNotEmpty()) {
                require(!isExpiryDatePast(cleanExpiry)) { "Expiry date cannot already be in the past." }
            }

            val realCodes = parseRealCodes(redeemCodesRaw)
            require(realCodes.isNotEmpty()) { "Enter at least one actual redeem code. Random/fake codes are not permitted." }
            require(realCodes.all { it.length in 4..120 }) { "Each redeem code must be between 4 and 120 characters." }
            require(realCodes.size.toLong() == quantity) {
                "Quantity ($quantity) must match the number of unique real redeem codes entered (${realCodes.size}). Separate multiple codes by newline or comma."
            }

            val batch = db.batch()
            val cardPayload = mutableMapOf<String, Any>(
                "brand" to cleanBrand,
                "title" to cleanName,
                "denominationLabel" to cleanValue,
                "requiredPoints" to requiredPoints,
                "stockCount" to realCodes.size.toLong(),
                "active" to active,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanExpiry.isNotEmpty()) {
                cardPayload["expiryDate"] = cleanExpiry
            }
            batch.set(cardRef, cardPayload)

            realCodes.forEach { realCode ->
                val codeRef = db.collection("giftCardCodes").document()
                val codePayload = mutableMapOf<String, Any>(
                    "cardId" to cardRef.id,
                    "brand" to cleanBrand,
                    "giftCardName" to cleanName,
                    "code" to realCode,
                    "status" to "available",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanExpiry.isNotEmpty()) {
                    codePayload["expiryDate"] = cleanExpiry
                }
                batch.set(codeRef, codePayload)
            }

            batch.commit().await()
            writeAdminLog(
                uid,
                "CREATE_GIFT_CARD",
                cardRef.path,
                "Added $cleanBrand ($cleanName $cleanValue) with ${realCodes.size} real code(s), active=$active"
            )
            Result.success("Gift card \"$cleanName\" added with ${realCodes.size} real code(s).")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, cardRef.path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateGiftCard(
        cardId: String,
        giftCardName: String,
        brand: String,
        denominationLabel: String,
        requiredPoints: Long,
        expiryDate: String,
        active: Boolean
    ): Result<String> {
        val cardRef = db.collection("giftCards").document(cardId)
        return try {
            val uid = requireUserId()
            require(cardId.isNotBlank()) { "Invalid gift card ID." }
            val cleanName = giftCardName.trim().take(100)
            val cleanBrand = brand.trim().take(60)
            val cleanValue = denominationLabel.trim().take(40)
            val cleanExpiry = expiryDate.trim().take(40)
            require(cleanName.length >= 2) { "Gift card name must be at least 2 characters." }
            require(cleanBrand.length >= 2) { "Brand name must be at least 2 characters." }
            require(cleanValue.isNotEmpty()) { "Gift card value is required." }
            require(requiredPoints in 10L..1000000L) { "Required points must be between 10 and 1,000,000." }

            val updates = mutableMapOf<String, Any>(
                "title" to cleanName,
                "brand" to cleanBrand,
                "denominationLabel" to cleanValue,
                "requiredPoints" to requiredPoints,
                "active" to active,
                "expiryDate" to cleanExpiry,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            cardRef.update(updates).await()
            writeAdminLog(uid, "UPDATE_GIFT_CARD", cardRef.path, "Updated $cleanName ($requiredPoints PTS, active=$active)")
            Result.success("Gift card updated.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, cardRef.path)
            Result.failure(e)
        }
    }

    suspend fun adminAddGiftCardCodes(
        card: GiftCardItem,
        redeemCodesRaw: String,
        expiryDate: String
    ): Result<String> {
        val cardRef = db.collection("giftCards").document(card.id)
        return try {
            val uid = requireUserId()
            require(card.id.isNotBlank()) { "Invalid gift card ID." }
            val newCodes = parseRealCodes(redeemCodesRaw)
            require(newCodes.isNotEmpty()) { "Enter at least one actual redeem code." }
            require(newCodes.all { it.length in 4..120 }) { "Each code must be 4-120 characters." }
            val cleanExpiry = expiryDate.trim().ifEmpty { card.expiryDate.orEmpty() }.take(40)
            if (cleanExpiry.isNotEmpty()) {
                require(!isExpiryDatePast(cleanExpiry)) { "Expiry date cannot be in the past." }
            }

            // Prevent duplicating already-stored codes for this gift card
            val existingDocs = db.collection("giftCardCodes")
                .whereEqualTo("cardId", card.id)
                .get()
                .await()
            val existingCodeStrings = existingDocs.documents
                .mapNotNull { it.getString("code")?.trim() }
                .toSet()
            val duplicate = newCodes.firstOrNull { it in existingCodeStrings }
            require(duplicate == null) { "Code already exists in vault; each code must be unique." }

            db.runTransaction { tx ->
                val snap = tx.get(cardRef)
                if (!snap.exists()) throw IllegalStateException("Gift card not found.")
                val curStock = (snap.get("stockCount") as? Number)?.toLong() ?: 0L
                val brand = snap.getString("brand") ?: card.brand
                val name = snap.getString("title") ?: card.title

                newCodes.forEach { realCode ->
                    val codeRef = db.collection("giftCardCodes").document()
                    val codePayload = mutableMapOf<String, Any>(
                        "cardId" to card.id,
                        "brand" to brand.take(60),
                        "giftCardName" to name.take(100),
                        "code" to realCode,
                        "status" to "available",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (cleanExpiry.isNotEmpty()) {
                        codePayload["expiryDate"] = cleanExpiry
                    }
                    tx.set(codeRef, codePayload)
                }

                tx.update(
                    cardRef,
                    mapOf(
                        "stockCount" to (curStock + newCodes.size.toLong()).coerceAtMost(100000L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            writeAdminLog(uid, "ADD_GIFT_CARD_CODES", cardRef.path, "Added ${newCodes.size} real code(s)")
            Result.success("Added ${newCodes.size} real code(s) to ${card.title}.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, cardRef.path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateGiftCardCode(
        codeId: String,
        newCode: String,
        expiryDate: String
    ): Result<String> {
        val codeRef = db.collection("giftCardCodes").document(codeId)
        return try {
            val uid = requireUserId()
            val cleanCode = newCode.trim()
            val cleanExpiry = expiryDate.trim().take(40)
            require(codeId.isNotBlank()) { "Invalid code ID." }
            require(cleanCode.length in 4..120) { "Redeem code must be 4-120 characters." }

            db.runTransaction { tx ->
                val snap = tx.get(codeRef)
                if (!snap.exists()) throw IllegalStateException("Gift card code not found.")
                if (snap.getString("status") != "available") {
                    throw IllegalStateException("Already assigned codes cannot be modified.")
                }
                tx.update(
                    codeRef,
                    mapOf(
                        "code" to cleanCode,
                        "expiryDate" to cleanExpiry,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            writeAdminLog(uid, "UPDATE_GIFT_CARD_CODE", codeRef.path, "Updated unused code")
            Result.success("Gift card code updated.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, codeRef.path)
            Result.failure(e)
        }
    }

    suspend fun adminDeleteGiftCardCode(codeId: String): Result<String> {
        val codeRef = db.collection("giftCardCodes").document(codeId)
        return try {
            val uid = requireUserId()
            require(codeId.isNotBlank()) { "Invalid code ID." }

            db.runTransaction { tx ->
                val codeSnap = tx.get(codeRef)
                if (!codeSnap.exists()) throw IllegalStateException("Gift card code not found.")
                if (codeSnap.getString("status") != "available") {
                    throw IllegalStateException("Assigned codes are part of audit history and cannot be deleted.")
                }
                val cardId = codeSnap.getString("cardId") ?: ""
                val cardRef = if (cardId.isNotBlank()) db.collection("giftCards").document(cardId) else null
                val cardSnap = if (cardRef != null) tx.get(cardRef) else null

                tx.delete(codeRef)
                if (cardRef != null && cardSnap != null && cardSnap.exists()) {
                    val curStock = (cardSnap.get("stockCount") as? Number)?.toLong() ?: 0L
                    tx.update(
                        cardRef,
                        mapOf(
                            "stockCount" to (curStock - 1L).coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()

            writeAdminLog(uid, "DELETE_GIFT_CARD_CODE", codeRef.path, "Deleted unused code")
            Result.success("Unused gift card code deleted.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, codeRef.path)
            Result.failure(e)
        }
    }

    suspend fun adminDeleteGiftCard(cardId: String): Result<String> {
        val cardRef = db.collection("giftCards").document(cardId)
        return try {
            val uid = requireUserId()
            require(cardId.isNotBlank()) { "Invalid gift card ID." }
            val codeDocs = db.collection("giftCardCodes").whereEqualTo("cardId", cardId).get().await()
            val hasAssigned = codeDocs.documents.any { it.getString("status") == "assigned" }

            val batch = db.batch()
            codeDocs.documents.forEach { doc ->
                if (doc.getString("status") == "available") {
                    batch.delete(doc.reference)
                }
            }
            if (hasAssigned) {
                batch.update(
                    cardRef,
                    mapOf(
                        "active" to false,
                        "stockCount" to 0L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.delete(cardRef)
            }
            batch.commit().await()

            val msg = if (hasAssigned) {
                "Unused codes removed and card archived (redemption history preserved)."
            } else {
                "Gift card and unused codes deleted."
            }
            writeAdminLog(uid, "DELETE_GIFT_CARD", cardRef.path, msg)
            Result.success(msg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, cardRef.path)
            Result.failure(e)
        }
    }

    suspend fun adminReviewSubmission(
        submissionId: String,
        newStatus: String,
        reviewNote: String
    ): Result<String> {
        val subRef = db.collection("taskSubmissions").document(submissionId)
        return try {
            val adminUid = requireUserId()
            require(newStatus in listOf("approved", "rejected")) { "Invalid review decision." }
            val cleanNote = reviewNote.trim().take(300)

            if (configuredBackendUrlOrNull() != null) {
                val backendRes = callBackendJson(
                    "/api/admin/tasks/review",
                    mapOf("submissionId" to submissionId, "decision" to newStatus, "reviewNote" to cleanNote)
                )
                if (backendRes.isSuccess) {
                    val awarded = backendRes.getOrNull()?.optLong("pointsAwarded", 0L) ?: 0L
                    return if (newStatus == "approved") {
                        Result.success("Approved! +$awarded PTS credited to user's wallet.")
                    } else {
                        Result.success("Submission marked rejected.")
                    }
                }
            }

            val creditedPoints = db.runTransaction { tx ->
                val subSnap = tx.get(subRef)
                if (!subSnap.exists()) {
                    throw IllegalStateException("Submission not found.")
                }
                val currentStatus = subSnap.getString("status") ?: "pending"
                if (currentStatus != "pending") {
                    throw IllegalStateException("Submission already reviewed ($currentStatus).")
                }

                val targetUserId = subSnap.getString("userId")
                    ?: throw IllegalStateException("Submission missing userId.")
                val taskId = subSnap.getString("taskId")
                    ?: throw IllegalStateException("Submission missing taskId.")
                val taskTitle = (subSnap.getString("taskTitle") ?: "Verified Task").take(100)

                val taskRef = db.collection("tasks").document(taskId)
                val taskSnap = tx.get(taskRef)
                val fallbackPoints = (subSnap.get("rewardPoints") as? Number)?.toLong() ?: 0L
                val authoritativePoints = if (taskSnap.exists()) {
                    ((taskSnap.get("rewardPoints") as? Number)?.toLong()
                        ?: (taskSnap.get("reward_points") as? Number)?.toLong()
                        ?: fallbackPoints)
                } else {
                    fallbackPoints
                }.coerceIn(1L, 10000L)

                val txId = "task_${targetUserId}_${taskId}"
                val txRef = db.collection("transactions").document(txId)
                val existingTx = tx.get(txRef)

                val walletRef = db.collection("wallets").document(targetUserId)
                val walletSnap = tx.get(walletRef)

                if (newStatus == "approved") {
                    if (existingTx.exists()) {
                        throw IllegalStateException("Duplicate reward blocked: user was already rewarded for this task.")
                    }

                    val curAvail = (walletSnap.get("availablePoints") as? Number)?.toLong() ?: 0L
                    val curLifetime = (walletSnap.get("lifetimePoints") as? Number)?.toLong() ?: 0L
                    val curEarned = (walletSnap.get("earnedPoints") as? Number)?.toLong() ?: 0L
                    val curRedeemed = (walletSnap.get("redeemedPoints") as? Number)?.toLong() ?: 0L

                    tx.set(
                        walletRef,
                        mapOf(
                            "userId" to targetUserId,
                            "availablePoints" to (curAvail + authoritativePoints),
                            "lifetimePoints" to (curLifetime + authoritativePoints),
                            "earnedPoints" to (curEarned + authoritativePoints),
                            "redeemedPoints" to curRedeemed,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )

                    tx.set(
                        txRef,
                        mapOf(
                            "userId" to targetUserId,
                            "type" to "credit",
                            "source" to "task",
                            "points" to authoritativePoints,
                            "referenceId" to submissionId,
                            "title" to "Task Approved: $taskTitle".take(160),
                            "status" to "completed",
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )

                    val notifRef = db.collection("notifications").document()
                    tx.set(
                        notifRef,
                        mapOf(
                            "userId" to targetUserId,
                            "title" to "Task Approved (+$authoritativePoints PTS)".take(120),
                            "body" to "Your proof for \"$taskTitle\" was approved and $authoritativePoints PTS were added to your wallet.".take(500),
                            "category" to "task",
                            "read" to false,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    val notifRef = db.collection("notifications").document()
                    tx.set(
                        notifRef,
                        mapOf(
                            "userId" to targetUserId,
                            "title" to "Task Proof Rejected".take(120),
                            "body" to "\"$taskTitle\" was rejected: ${cleanNote.ifBlank { "Please resubmit valid proof." }}".take(500),
                            "category" to "task",
                            "read" to false,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.update(
                    subRef,
                    mapOf(
                        "status" to newStatus,
                        "reviewNote" to cleanNote,
                        "rewardPoints" to authoritativePoints,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (newStatus == "approved") authoritativePoints else 0L
            }.await()

            writeAdminLog(
                adminUid,
                "REVIEW_SUBMISSION_${newStatus.uppercase()}",
                subRef.path,
                if (newStatus == "approved") "Approved and credited +$creditedPoints PTS" else "Rejected: $cleanNote"
            )
            if (newStatus == "approved") {
                Result.success("Approved! +$creditedPoints PTS credited to user wallet.")
            } else {
                Result.success("Submission marked rejected.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, subRef.path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateRedemption(
        redemptionId: String,
        newStatus: String,
        fulfillmentNote: String
    ): Result<String> {
        val redRef = db.collection("redemptions").document(redemptionId)
        return try {
            val adminUid = requireUserId()
            require(newStatus in listOf("rejected", "delivered")) { "Redemption status must be delivered or rejected." }
            val cleanNote = fulfillmentNote.trim().take(300)

            if (configuredBackendUrlOrNull() != null) {
                val backendRes = callBackendJson(
                    "/api/admin/redemptions/fulfill",
                    mapOf("redemptionId" to redemptionId, "status" to newStatus, "fulfillmentNote" to cleanNote)
                )
                return backendRes.fold(
                    onSuccess = {
                        if (newStatus == "delivered") {
                            Result.success("Real gift card code assigned and points deducted.")
                        } else {
                            Result.success("Redemption request rejected.")
                        }
                    },
                    onFailure = { err -> Result.failure(err) }
                )
            }

            if (newStatus == "rejected") {
                db.runTransaction { tx ->
                    val redSnap = tx.get(redRef)
                    if (!redSnap.exists()) throw IllegalStateException("Redemption not found.")
                    val curStatus = redSnap.getString("status") ?: "pending"
                    if (curStatus != "pending") throw IllegalStateException("Redemption already processed ($curStatus).")
                    val targetUserId = redSnap.getString("userId")
                        ?: throw IllegalStateException("Redemption missing userId.")
                    val brand = redSnap.getString("brand") ?: "Gift Card"
                    val denom = redSnap.getString("denominationLabel") ?: ""

                    tx.update(
                        redRef,
                        mapOf(
                            "status" to "rejected",
                            "fulfillmentNote" to cleanNote.ifBlank { "Rejected by admin" },
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    val notifRef = db.collection("notifications").document()
                    tx.set(
                        notifRef,
                        mapOf(
                            "userId" to targetUserId,
                            "title" to "Redemption Rejected".take(120),
                            "body" to "$brand $denom request was rejected: ${cleanNote.ifBlank { "No points were deducted." }}".take(500),
                            "category" to "redemption",
                            "read" to false,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }.await()
                writeAdminLog(adminUid, "REJECT_REDEMPTION", redRef.path, cleanNote.ifBlank { "Rejected" })
                return Result.success("Redemption request rejected (no points deducted).")
            }

            // Delivering a real gift card code requires an available unused code in /giftCardCodes
            val initialRedSnap = redRef.get().await()
            if (!initialRedSnap.exists()) throw IllegalStateException("Redemption not found.")
            val redCardId = initialRedSnap.getString("cardId") ?: ""
            if (redCardId.isBlank()) throw IllegalStateException("Redemption missing cardId.")

            val candidateCodes = db.collection("giftCardCodes")
                .whereEqualTo("cardId", redCardId)
                .whereEqualTo("status", "available")
                .limit(10)
                .get()
                .await()
                .documents
                .filter { !isExpiryDatePast(it.getString("expiryDate")) }

            if (candidateCodes.isEmpty()) {
                return Result.failure(IllegalStateException("Gift Card Out of Stock"))
            }

            var assignedCodeId: String? = null
            var lastError: Exception? = null

            for (candidate in candidateCodes) {
                try {
                    val codeId = db.runTransaction { tx ->
                        val redSnap = tx.get(redRef)
                        if (!redSnap.exists()) throw IllegalStateException("Redemption not found.")
                        val curStatus = redSnap.getString("status") ?: "pending"
                        if (curStatus != "pending") {
                            throw IllegalStateException("Redemption already processed ($curStatus).")
                        }
                        val targetUserId = redSnap.getString("userId")
                            ?: throw IllegalStateException("Redemption missing userId.")
                        val cardId = redSnap.getString("cardId")
                            ?: throw IllegalStateException("Redemption missing cardId.")
                        val brand = redSnap.getString("brand") ?: "Gift Card"
                        val denom = redSnap.getString("denominationLabel") ?: ""
                        val pointsCost = (redSnap.get("pointsCost") as? Number)?.toLong() ?: 0L

                        val codeRef = db.collection("giftCardCodes").document(candidate.id)
                        val codeSnap = tx.get(codeRef)
                        if (!codeSnap.exists() ||
                            codeSnap.getString("status") != "available" ||
                            codeSnap.getString("cardId") != cardId
                        ) {
                            throw CodeClaimConflictException("Selected gift card code was already claimed.")
                        }
                        val realCode = codeSnap.getString("code")?.trim()
                        if (realCode.isNullOrBlank() || realCode.length < 4) {
                            throw IllegalStateException("Invalid gift card code record.")
                        }
                        val codeExpiry = codeSnap.getString("expiryDate")?.trim()?.takeIf { it.isNotEmpty() }
                        if (isExpiryDatePast(codeExpiry)) {
                            throw CodeClaimConflictException("Selected gift card code has expired.")
                        }

                        val txId = "red_${redemptionId}"
                        val txRef = db.collection("transactions").document(txId)
                        val existingTx = tx.get(txRef)
                        if (existingTx.exists()) {
                            throw IllegalStateException("Duplicate redemption transaction blocked.")
                        }

                        val walletRef = db.collection("wallets").document(targetUserId)
                        val walletSnap = tx.get(walletRef)
                        val avail = (walletSnap.get("availablePoints") as? Number)?.toLong() ?: 0L
                        if (avail < pointsCost) {
                            throw IllegalStateException("Insufficient wallet balance ($avail PTS available, $pointsCost PTS required).")
                        }
                        val curLifetime = (walletSnap.get("lifetimePoints") as? Number)?.toLong() ?: 0L
                        val curEarned = (walletSnap.get("earnedPoints") as? Number)?.toLong() ?: 0L
                        val curRedeemed = (walletSnap.get("redeemedPoints") as? Number)?.toLong() ?: 0L

                        val cardRef = db.collection("giftCards").document(cardId)
                        val cardSnap = tx.get(cardRef)
                        val curStock = if (cardSnap.exists()) {
                            (cardSnap.get("stockCount") as? Number)?.toLong() ?: 0L
                        } else {
                            0L
                        }

                        // Atomically claim the real code so no second user can ever receive it
                        tx.update(
                            codeRef,
                            mapOf(
                                "status" to "assigned",
                                "assignedToUserId" to targetUserId,
                                "assignedRedemptionId" to redemptionId,
                                "assignedAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )

                        // Deduct wallet points atomically
                        tx.set(
                            walletRef,
                            mapOf(
                                "userId" to targetUserId,
                                "availablePoints" to (avail - pointsCost),
                                "lifetimePoints" to curLifetime,
                                "earnedPoints" to curEarned,
                                "redeemedPoints" to (curRedeemed + pointsCost),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )

                        // Create immutable debit transaction
                        tx.set(
                            txRef,
                            mapOf(
                                "userId" to targetUserId,
                                "type" to "debit",
                                "source" to "redemption",
                                "points" to pointsCost,
                                "referenceId" to redemptionId,
                                "title" to "$brand $denom".trim().take(160),
                                "status" to "completed",
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )

                        if (cardSnap.exists()) {
                            tx.update(
                                cardRef,
                                mapOf(
                                    "stockCount" to (curStock - 1L).coerceAtLeast(0L),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                        }

                        val redUpdates = mutableMapOf<String, Any>(
                            "status" to "delivered",
                            "assignedCode" to realCode,
                            "assignedCodeId" to codeRef.id,
                            "fulfillmentNote" to cleanNote.ifBlank { "Gift card code delivered" },
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        if (codeExpiry != null) {
                            redUpdates["expiryDate"] = codeExpiry.take(40)
                        }
                        tx.update(redRef, redUpdates)

                        val notifRef = db.collection("notifications").document()
                        tx.set(
                            notifRef,
                            mapOf(
                                "userId" to targetUserId,
                                "title" to "Gift Card Delivered".take(120),
                                "body" to "Your $brand $denom gift card ($pointsCost PTS) is ready in My Redemptions.".take(500),
                                "category" to "redemption",
                                "read" to false,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )

                        codeRef.id
                    }.await()
                    assignedCodeId = codeId
                    break
                } catch (conflict: CodeClaimConflictException) {
                    lastError = conflict
                    continue
                }
            }

            if (assignedCodeId == null) {
                return Result.failure(lastError ?: IllegalStateException("Gift Card Out of Stock"))
            }

            writeAdminLog(
                adminUid,
                "DELIVER_REDEMPTION",
                redRef.path,
                "Assigned codeId=$assignedCodeId"
            )
            Result.success("Gift card code assigned and points deducted.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, redRef.path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateAdSettings(dailyAdLimit: Long, adRewardPoints: Long): Result<String> {
        val settingRef = db.collection("appSettings").document("global")
        return try {
            val adminUid = requireUserId()
            require(dailyAdLimit in 0L..100000L) { "Daily rewarded ad limit must be between 0 and 100,000." }
            require(adRewardPoints in 0L..1000L) { "Reward points per ad must be between 0 and 1,000." }

            val existingSnap = db.collection("appSettings")
                .whereEqualTo("publicReadable", true)
                .limit(1)
                .get()
                .await()
            val targetRef = existingSnap.documents.firstOrNull()?.reference ?: settingRef
            val targetDoc = existingSnap.documents.firstOrNull()

            val payload = mapOf(
                "publicReadable" to true,
                "dailyAdLimit" to dailyAdLimit,
                "dailyQuizLimit" to ((targetDoc?.get("dailyQuizLimit") as? Number)?.toLong() ?: 1L).coerceIn(0L, 50L),
                "dailyReferralLimit" to ((targetDoc?.get("dailyReferralLimit") as? Number)?.toLong() ?: 10L).coerceIn(0L, 100L),
                "referralRewardPoints" to ((targetDoc?.get("referralRewardPoints") as? Number)?.toLong() ?: 100L).coerceIn(0L, 10000L),
                "adRewardPoints" to adRewardPoints,
                "maintenanceMode" to (targetDoc?.getBoolean("maintenanceMode") ?: false),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            targetRef.set(payload).await()
            writeAdminLog(
                adminUid,
                "UPDATE_AD_SETTINGS",
                targetRef.path,
                "Set dailyAdLimit=$dailyAdLimit, adRewardPoints=$adRewardPoints"
            )
            Result.success("Daily rewarded ad limit updated to $dailyAdLimit/day ($adRewardPoints PTS/ad).")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, settingRef.path)
            Result.failure(e)
        }
    }

    private class CodeClaimConflictException(message: String) : IllegalStateException(message)

    private fun configuredBackendUrlOrNull(): String? {
        val base = BuildConfig.BACKEND_BASE_URL.trim().trim('"').trimEnd('/')
        return base.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    }

    private suspend fun callBackendJson(path: String, body: Map<String, Any>): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            try {
                val base = configuredBackendUrlOrNull()
                    ?: return@withContext Result.failure(IllegalStateException("Backend URL not configured"))
                val token = auth.currentUser?.getIdToken(false)?.await()?.token
                    ?: return@withContext Result.failure(IllegalStateException("Missing auth token"))

                val url = URL("$base$path")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8000
                    readTimeout = 8000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Authorization", "Bearer $token")
                }
                val jsonPayload = JSONObject(body).toString()
                conn.outputStream.use { it.write(jsonPayload.toByteArray(Charsets.UTF_8)) }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()

                if (code in 200..299) {
                    Result.success(if (text.isNotBlank()) JSONObject(text) else JSONObject())
                } else {
                    val errMsg = runCatching { JSONObject(text).optString("error") }.getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: "Backend HTTP $code"
                    Result.failure(IllegalStateException(errMsg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private suspend fun writeAdminLog(adminUid: String, action: String, targetPath: String, details: String) {
        try {
            db.collection("adminLogs").document().set(
                mapOf(
                    "adminUid" to adminUid,
                    "action" to action.take(80),
                    "targetPath" to targetPath.take(200),
                    "details" to details.take(500),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
            // Do not block primary admin write if audit log fails silently
        }
    }
}
