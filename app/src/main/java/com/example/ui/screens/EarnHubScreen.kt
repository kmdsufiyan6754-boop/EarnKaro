package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ads.AdLoadState
import com.example.ads.AdMobConfig
import com.example.model.AdRewardClaim
import com.example.model.AppSetting
import com.example.model.EarnTask
import com.example.model.Quiz
import com.example.model.QuizAttempt
import com.example.model.TaskSubmission
import com.example.model.UiState
import com.example.ui.theme.EmeraldActionButton
import com.example.ui.theme.EmptyStateCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LiquidGlassCard
import com.example.ui.theme.LocalEarnKaroColors
import com.example.ui.theme.SectionHeader
import com.example.ui.theme.StatusPill
import com.example.util.AppStrings
import com.google.firebase.Timestamp
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.TimeZone

private fun isSameUtcDay(ts: Timestamp?): Boolean {
    if (ts == null) return false
    val utc = TimeZone.getTimeZone("UTC")
    val nowCal = Calendar.getInstance(utc)
    val itemCal = Calendar.getInstance(utc).apply { time = ts.toDate() }
    return nowCal.get(Calendar.YEAR) == itemCal.get(Calendar.YEAR) &&
        nowCal.get(Calendar.DAY_OF_YEAR) == itemCal.get(Calendar.DAY_OF_YEAR)
}

@Composable
fun EarnHubScreen(
    strings: AppStrings,
    selectedSubTab: Int,
    onSelectSubTab: (Int) -> Unit,
    tasksState: UiState<List<EarnTask>>,
    submissionsState: UiState<List<TaskSubmission>>,
    quizzesState: UiState<List<Quiz>>,
    quizAttemptsState: UiState<List<QuizAttempt>>,
    adRewardsState: UiState<List<AdRewardClaim>>,
    settings: AppSetting,
    canRequestAds: Boolean,
    rewardedAdState: AdLoadState,
    isSubmitting: Boolean,
    onSubmitTaskProof: (EarnTask, String, String?) -> Unit,
    onSubmitQuizAttempt: (Quiz, List<Long>, Long) -> Unit,
    onWatchRewardedAd: () -> Unit,
    onRetryLoadRewardedAd: () -> Unit,
    onNaturalTransitionAd: () -> Unit
) {
    var activeQuiz by remember { mutableStateOf<Quiz?>(null) }

    if (activeQuiz != null) {
        ActiveQuizRunner(
            quiz = activeQuiz!!,
            strings = strings,
            isSubmitting = isSubmitting,
            onClose = { activeQuiz = null },
            onSubmit = { answers, correctCount ->
                onSubmitQuizAttempt(activeQuiz!!, answers, correctCount)
                activeQuiz = null
                onNaturalTransitionAd()
            }
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = selectedSubTab,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Tab(
                selected = selectedSubTab == 0,
                onClick = { onSelectSubTab(0) },
                text = { Text(strings.tasksTab) },
                modifier = Modifier.testTag("earn_tab_tasks")
            )
            Tab(
                selected = selectedSubTab == 1,
                onClick = { onSelectSubTab(1) },
                text = { Text(strings.quizTab) },
                modifier = Modifier.testTag("earn_tab_quiz")
            )
            Tab(
                selected = selectedSubTab == 2,
                onClick = { onSelectSubTab(2) },
                text = { Text(strings.adsTab) },
                modifier = Modifier.testTag("earn_tab_ads")
            )
        }

        when (selectedSubTab) {
            0 -> TasksSubScreen(
                strings = strings,
                tasksState = tasksState,
                submissionsState = submissionsState,
                isSubmitting = isSubmitting,
                onSubmitTaskProof = { task, note, uri ->
                    onSubmitTaskProof(task, note, uri)
                    onNaturalTransitionAd()
                }
            )
            1 -> QuizSubScreen(
                strings = strings,
                quizzesState = quizzesState,
                attemptsState = quizAttemptsState,
                settings = settings,
                onStartQuiz = { activeQuiz = it }
            )
            else -> RewardedAdsSubScreen(
                strings = strings,
                adRewardsState = adRewardsState,
                settings = settings,
                canRequestAds = canRequestAds,
                rewardedAdState = rewardedAdState,
                isSubmitting = isSubmitting,
                onWatchRewardedAd = onWatchRewardedAd,
                onRetryLoad = onRetryLoadRewardedAd
            )
        }
    }
}

@Composable
private fun TasksSubScreen(
    strings: AppStrings,
    tasksState: UiState<List<EarnTask>>,
    submissionsState: UiState<List<TaskSubmission>>,
    isSubmitting: Boolean,
    onSubmitTaskProof: (EarnTask, String, String?) -> Unit
) {
    val ext = LocalEarnKaroColors.current
    val tasks = (tasksState as? UiState.Success)?.data.orEmpty()
    val submissions = (submissionsState as? UiState.Success)?.data.orEmpty()
    var taskToSubmit by remember { mutableStateOf<EarnTask?>(null) }
    var proofNote by remember { mutableStateOf("") }
    var pickedImageUri by remember { mutableStateOf<Uri?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> pickedImageUri = uri }
    )

    if (taskToSubmit != null) {
        AlertDialog(
            onDismissRequest = { taskToSubmit = null },
            title = { Text(taskToSubmit!!.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = taskToSubmit!!.instructions,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = proofNote,
                        onValueChange = { proofNote = it.take(500) },
                        label = { Text("Completion proof details") },
                        minLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("task_proof_note_input")
                    )
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("task_pick_screenshot_button")
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.pickScreenshot)
                    }
                    if (pickedImageUri != null) {
                        AsyncImage(
                            model = pickedImageUri,
                            contentDescription = "Selected proof screenshot",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSubmitTaskProof(taskToSubmit!!, proofNote, pickedImageUri?.toString())
                        proofNote = ""
                        pickedImageUri = null
                        taskToSubmit = null
                    },
                    enabled = !isSubmitting && proofNote.trim().length >= 3,
                    modifier = Modifier.testTag("task_submit_confirm_button")
                ) {
                    Text(strings.submitProof)
                }
            },
            dismissButton = {
                TextButton(onClick = { taskToSubmit = null }) { Text("Cancel") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = strings.completeTasks,
                subtitle = "Points are credited strictly after admin verification.",
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            )
        }

        when (tasksState) {
            is UiState.Loading -> item { CircularProgressIndicator() }
            is UiState.Error -> item {
                EmptyStateCard(
                    icon = Icons.Rounded.TaskAlt,
                    title = "Error loading tasks",
                    message = tasksState.message,
                    modifier = Modifier.widthIn(max = 680.dp)
                )
            }
            is UiState.Success -> {
                if (tasks.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.TaskAlt,
                            title = strings.noTasksTitle,
                            message = strings.noTasksBody,
                            modifier = Modifier.widthIn(max = 680.dp)
                        )
                    }
                } else {
                    val submissionByTaskId = submissions.associateBy { it.taskId }
                    items(tasks, key = { it.id }) { task ->
                        val existingSub = submissionByTaskId[task.id]
                        val subStatus = existingSub?.status
                        val canSubmit = subStatus == null || subStatus == "rejected"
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
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusPill(label = task.category, color = MaterialTheme.colorScheme.primary)
                                    StatusPill(
                                        label = if (task.requiresApproval) "Admin Approval" else "Instant Verify",
                                        color = ext.goldAccent
                                    )
                                }
                                Text(
                                    text = "+${task.rewardPoints} PTS",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = ext.goldAccent
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = task.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = task.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (existingSub != null) {
                                Spacer(Modifier.height(8.dp))
                                val statusColor = when (subStatus) {
                                    "approved" -> ext.success
                                    "rejected" -> ext.danger
                                    else -> ext.warning
                                }
                                val statusText = when (subStatus) {
                                    "approved" -> "Rewarded (+${existingSub.rewardPoints} PTS)"
                                    "rejected" -> "Rejected: ${existingSub.reviewNote?.takeIf { it.isNotBlank() } ?: "Please resubmit proof"}"
                                    else -> "Pending Admin Approval"
                                }
                                StatusPill(label = statusText, color = statusColor)
                            }
                            Spacer(Modifier.height(14.dp))
                            val btnLabel = when (subStatus) {
                                "approved" -> "Already Rewarded"
                                "pending" -> "Awaiting Approval"
                                "rejected" -> "Resubmit Proof"
                                else -> strings.submitProof
                            }
                            EmeraldActionButton(
                                text = btnLabel,
                                enabled = canSubmit && !isSubmitting,
                                onClick = { taskToSubmit = task },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("open_task_${task.id}")
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = strings.mySubmissions,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            )
        }

        if (submissions.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.TaskAlt,
                    title = "No task submissions yet",
                    message = "Submit proof for any verified task above to track its review status.",
                    modifier = Modifier.widthIn(max = 680.dp)
                )
            }
        } else {
            items(submissions, key = { it.id }) { sub ->
                val color = when (sub.status) {
                    "approved" -> ext.success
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
                                text = "${sub.taskTitle} (+${sub.rewardPoints} PTS)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = sub.proofNote,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!sub.reviewNote.isNullOrBlank()) {
                                Text(
                                    text = "Admin Note: ${sub.reviewNote}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = color
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusPill(label = sub.status, color = color)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuizSubScreen(
    strings: AppStrings,
    quizzesState: UiState<List<Quiz>>,
    attemptsState: UiState<List<QuizAttempt>>,
    settings: AppSetting,
    onStartQuiz: (Quiz) -> Unit
) {
    val ext = LocalEarnKaroColors.current
    val quizzes = (quizzesState as? UiState.Success)?.data.orEmpty()
    val attempts = (attemptsState as? UiState.Success)?.data.orEmpty()
    val todaysAttemptsCount = attempts.count { isSameUtcDay(it.createdAt) && it.status != "rejected" }
    val quizLimitReached = todaysAttemptsCount >= settings.dailyQuizLimit

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                contentPadding = 0.dp
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_daily_quiz_art),
                    contentDescription = strings.dailyQuiz,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentScale = ContentScale.Crop
                )
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = strings.dailyQuiz,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Today's attempts: $todaysAttemptsCount/${settings.dailyQuizLimit} • Server validates answers before crediting points.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (quizLimitReached) ext.goldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        when (quizzesState) {
            is UiState.Loading -> item { CircularProgressIndicator() }
            is UiState.Error -> item {
                EmptyStateCard(
                    icon = Icons.Rounded.Quiz,
                    title = "Error loading quizzes",
                    message = quizzesState.message,
                    modifier = Modifier.widthIn(max = 680.dp)
                )
            }
            is UiState.Success -> {
                if (quizzes.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.Quiz,
                            title = strings.noQuizzesTitle,
                            message = strings.noQuizzesBody,
                            modifier = Modifier.widthIn(max = 680.dp)
                        )
                    }
                } else {
                    items(quizzes, key = { it.id }) { quiz ->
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
                                StatusPill(label = quiz.category, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = "+${quiz.rewardPoints} PTS",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = ext.goldAccent
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = quiz.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${quiz.questions.size} questions • ${quiz.timeLimitSeconds}s timer",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(12.dp))
                            EmeraldActionButton(
                                text = if (quizLimitReached) "Daily Limit Reached" else strings.startQuiz,
                                enabled = !quizLimitReached,
                                onClick = { onStartQuiz(quiz) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("start_quiz_${quiz.id}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveQuizRunner(
    quiz: Quiz,
    strings: AppStrings,
    isSubmitting: Boolean,
    onClose: () -> Unit,
    onSubmit: (List<Long>, Long) -> Unit
) {
    BackHandler { onClose() }
    val ext = LocalEarnKaroColors.current
    var remainingSeconds by remember(quiz.id) { mutableIntStateOf(quiz.timeLimitSeconds.toInt()) }
    var currentIndex by remember(quiz.id) { mutableIntStateOf(0) }
    val selected = remember(quiz.id) {
        mutableStateListOf<Long>().apply {
            repeat(quiz.questions.size) { add(-1L) }
        }
    }
    var finished by remember(quiz.id) { mutableStateOf(false) }

    LaunchedEffect(quiz.id, finished) {
        while (remainingSeconds > 0 && !finished) {
            delay(1000L)
            remainingSeconds--
        }
        if (remainingSeconds == 0 && !finished) {
            finished = true
        }
    }

    val questions = quiz.questions
    val correctCount = remember(finished, selected.toList()) {
        questions.indices.count { i -> selected.getOrNull(i) == questions[i].correctIndex }.toLong()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = quiz.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Timer, contentDescription = null, tint = ext.goldAccent)
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "${remainingSeconds}s",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = ext.goldAccent
                )
                IconButton(onClick = onClose, modifier = Modifier.testTag("close_quiz_button")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close quiz")
                }
            }
        }

        if (questions.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Rounded.Quiz,
                title = "Quiz has no questions",
                message = "Please try another quiz."
            )
            return
        }

        if (!finished) {
            val q = questions[currentIndex]
            LinearProgressIndicator(
                progress = { (currentIndex + 1).toFloat() / questions.size.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Text(
                    text = "Question ${currentIndex + 1} of ${questions.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = q.prompt,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(14.dp))
                q.options.forEachIndexed { idx, optionText ->
                    val isChosen = selected[currentIndex] == idx.toLong()
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selected[currentIndex] = idx.toLong() },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isChosen) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        border = if (isChosen) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isChosen,
                                onClick = { selected[currentIndex] = idx.toLong() }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(optionText, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (currentIndex > 0) {
                        OutlinedButton(
                            onClick = { currentIndex-- },
                            modifier = Modifier.weight(1f)
                        ) { Text("Previous") }
                    }
                    EmeraldActionButton(
                        text = if (currentIndex < questions.lastIndex) "Next" else strings.submitQuiz,
                        onClick = {
                            if (currentIndex < questions.lastIndex) currentIndex++ else finished = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quiz_next_or_submit_button")
                    )
                }
            }
        } else {
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Score: $correctCount / ${questions.size}",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Submit your attempt for server-side validation. Points are never credited locally.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                EmeraldActionButton(
                    text = strings.submitQuiz,
                    enabled = !isSubmitting,
                    onClick = {
                        onSubmit(selected.map { if (it < 0L) 0L else it }, correctCount)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quiz_final_submit_button")
                )
            }
        }
    }
}

@Composable
private fun RewardedAdsSubScreen(
    strings: AppStrings,
    adRewardsState: UiState<List<AdRewardClaim>>,
    settings: AppSetting,
    canRequestAds: Boolean,
    rewardedAdState: AdLoadState,
    isSubmitting: Boolean,
    onWatchRewardedAd: () -> Unit,
    onRetryLoad: () -> Unit
) {
    val ext = LocalEarnKaroColors.current
    val claims = (adRewardsState as? UiState.Success)?.data.orEmpty()
    val todaysClaimsCount = claims.count { isSameUtcDay(it.createdAt) && it.status != "rejected" }
    val limitReached = todaysClaimsCount >= settings.dailyAdLimit

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = ext.goldAccent
                        )
                        Text(
                            text = strings.adComplianceTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    StatusPill(
                        label = if (AdMobConfig.isTestMode) "TEST ADS" else "PROD ADS",
                        color = if (AdMobConfig.isTestMode) ext.goldAccent else ext.success
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = strings.adComplianceBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Unit ID: ${AdMobConfig.rewardedUnitId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Today's Claims: $todaysClaimsCount / ${settings.dailyAdLimit} • Reward: ${settings.adRewardPoints} PTS (after SSV)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        val statusText = when {
                            adRewardsState is UiState.Error -> "Error loading ad claims: ${adRewardsState.message}"
                            !canRequestAds -> "Waiting for user ad consent"
                            limitReached -> "Daily rewarded ad limit reached"
                            rewardedAdState is AdLoadState.Loading -> "Loading rewarded video..."
                            rewardedAdState is AdLoadState.Ready -> "Rewarded video ready"
                            rewardedAdState is AdLoadState.Showing -> "Playing rewarded video..."
                            rewardedAdState is AdLoadState.Error -> "Ad unavailable: ${rewardedAdState.message}"
                            else -> "Initializing rewarded ad..."
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (rewardedAdState is AdLoadState.Error || adRewardsState is UiState.Error) ext.danger else ext.goldAccent
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EmeraldActionButton(
                        text = if (rewardedAdState is AdLoadState.Loading) "Loading Ad..." else strings.watchAds,
                        icon = Icons.Rounded.PlayCircle,
                        enabled = canRequestAds &&
                            rewardedAdState is AdLoadState.Ready &&
                            !isSubmitting &&
                            !limitReached,
                        onClick = onWatchRewardedAd,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("watch_rewarded_ad_button")
                    )
                    if (rewardedAdState is AdLoadState.Error || rewardedAdState is AdLoadState.Idle) {
                        OutlinedButton(
                            onClick = onRetryLoad,
                            modifier = Modifier
                                .height(50.dp)
                                .testTag("retry_rewarded_ad_button"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("Retry")
                        }
                    }
                }
            }
        }

        if (claims.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.PlayCircle,
                    title = "No ad SSV claims logged",
                    message = "AdMob rewarded impressions send an SSV callback with a unique nonce to credit verified points.",
                    modifier = Modifier.widthIn(max = 680.dp)
                )
            }
        } else {
            items(claims.take(100), key = { it.id }) { claim ->
                val color = when (claim.status) {
                    "verified" -> ext.success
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
                                text = "Nonce: ${claim.nonce}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Awarded: ${claim.pointsAwarded} PTS",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(label = claim.status, color = color)
                    }
                }
            }
        }
    }
}
