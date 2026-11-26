package com.example

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.EarnKaroRepository
import com.example.data.UserAppPreferences
import com.example.data.UserPreferencesRepository
import com.example.data.signOutUser
import com.example.model.UiState
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.EarnHubScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ReferScreen
import com.example.ui.screens.WalletStoreScreen
import com.example.ui.theme.EarnKaroTheme
import com.example.ui.viewmodel.EarnKaroViewModel
import com.example.util.localizedStrings
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as EarnKaroApplication
        app.consentManager.gatherConsent(this) {
            app.interstitialAdManager.loadAd()
            app.rewardedAdManager.loadAd()
            app.appOpenAdManager.loadAd()
        }

        setContent {
            AppContent()
        }
    }
}

private enum class MainTab(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", Icons.Rounded.Home, Icons.Outlined.Home),
    EARN("earn", Icons.Rounded.Bolt, Icons.Outlined.Bolt),
    REFER("refer", Icons.Rounded.GroupAdd, Icons.Outlined.GroupAdd),
    STORE("store", Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    PROFILE("profile", Icons.Rounded.Person, Icons.Outlined.Person)
}

@Composable
fun AppContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefsRepo = remember(context) { UserPreferencesRepository(context.applicationContext) }
    val prefs by prefsRepo.preferencesFlow.collectAsStateWithLifecycle(initialValue = UserAppPreferences())

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    EarnKaroTheme(themeMode = prefs.themeMode) {
        val user = currentUser
        if (user == null) {
            AuthScreen(
                language = prefs.language,
                onLanguageChange = { newLang ->
                    scope.launch { prefsRepo.setLanguage(newLang) }
                },
                onAuthSuccess = { currentUser = Firebase.auth.currentUser }
            )
        } else {
            val uid = user.uid
            key(uid) {
                EarnKaroAuthenticatedShell(
                    currentUserId = uid,
                    userEmail = user.email ?: "",
                    prefs = prefs
                )
            }
        }
    }
}

@Composable
private fun EarnKaroAuthenticatedShell(
    currentUserId: String,
    userEmail: String,
    prefs: UserAppPreferences
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val app = context.applicationContext as EarnKaroApplication
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val canRequestAds by app.consentManager.canRequestAds.collectAsStateWithLifecycle()
    val isPrivacyOptionsRequired by app.consentManager.isPrivacyOptionsRequired.collectAsStateWithLifecycle()
    val rewardedAdState by app.rewardedAdManager.state.collectAsStateWithLifecycle()

    LaunchedEffect(canRequestAds) {
        if (canRequestAds) {
            app.interstitialAdManager.loadAd()
            app.rewardedAdManager.loadAd()
            app.appOpenAdManager.loadAd()
        }
    }

    val viewModel: EarnKaroViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val appContext = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = appContext.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                EarnKaroViewModel(
                    repository = EarnKaroRepository(db),
                    prefsRepository = UserPreferencesRepository(appContext.applicationContext),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val profileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val walletState by viewModel.wallet.collectAsStateWithLifecycle()
    val transactionsState by viewModel.transactions.collectAsStateWithLifecycle()
    val tasksState by viewModel.tasks.collectAsStateWithLifecycle()
    val submissionsState by viewModel.taskSubmissions.collectAsStateWithLifecycle()
    val quizzesState by viewModel.quizzes.collectAsStateWithLifecycle()
    val quizAttemptsState by viewModel.quizAttempts.collectAsStateWithLifecycle()
    val adRewardsState by viewModel.adRewards.collectAsStateWithLifecycle()
    val referralsState by viewModel.referrals.collectAsStateWithLifecycle()
    val giftCardsState by viewModel.giftCards.collectAsStateWithLifecycle()
    val redemptionsState by viewModel.redemptions.collectAsStateWithLifecycle()
    val notificationsState by viewModel.notifications.collectAsStateWithLifecycle()
    val settings by viewModel.appSettings.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
    val adminTasks by viewModel.adminTasks.collectAsStateWithLifecycle()
    val adminSubmissions by viewModel.adminSubmissions.collectAsStateWithLifecycle()
    val adminRedemptions by viewModel.adminRedemptions.collectAsStateWithLifecycle()
    val adminGiftCards by viewModel.adminGiftCards.collectAsStateWithLifecycle()
    val adminGiftCardCodes by viewModel.adminGiftCardCodes.collectAsStateWithLifecycle()

    val strings = localizedStrings(prefs.language)
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var earnSubTabIndex by remember { mutableIntStateOf(0) }
    val tabs = MainTab.entries

    fun tabLabel(tab: MainTab): String = when (tab) {
        MainTab.HOME -> strings.navHome
        MainTab.EARN -> strings.navEarn
        MainTab.REFER -> strings.navRefer
        MainTab.STORE -> strings.navStore
        MainTab.PROFILE -> strings.navProfile
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEachIndexed { index, tab ->
                            NavigationBarItem(
                                selected = selectedTabIndex == index,
                                onClick = { selectedTabIndex = index },
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTabIndex == index) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEachIndexed { index, tab ->
                            NavigationRailItem(
                                selected = selectedTabIndex == index,
                                onClick = { selectedTabIndex = index },
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTabIndex == index) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    val pendingSubs = (submissionsState as? UiState.Success)?.data?.count { it.status == "pending" } ?: 0
                    val pendingAds = (adRewardsState as? UiState.Success)?.data?.count { it.status == "pending_ssv" } ?: 0

                    when (tabs[selectedTabIndex]) {
                        MainTab.HOME -> HomeDashboardScreen(
                            strings = strings,
                            profileState = profileState,
                            walletState = walletState,
                            transactionsState = transactionsState,
                            notificationsState = notificationsState,
                            pendingSubmissionsCount = pendingSubs,
                            pendingAdClaimsCount = pendingAds,
                            canRequestAds = canRequestAds,
                            onNavigateEarnTab = { sub ->
                                earnSubTabIndex = sub
                                selectedTabIndex = 1
                            },
                            onNavigateRefer = { selectedTabIndex = 2 },
                            onNavigateStore = { selectedTabIndex = 3 },
                            onNavigateProfile = { selectedTabIndex = 4 }
                        )

                        MainTab.EARN -> EarnHubScreen(
                            strings = strings,
                            selectedSubTab = earnSubTabIndex,
                            onSelectSubTab = { earnSubTabIndex = it },
                            tasksState = tasksState,
                            submissionsState = submissionsState,
                            quizzesState = quizzesState,
                            quizAttemptsState = quizAttemptsState,
                            adRewardsState = adRewardsState,
                            settings = settings,
                            canRequestAds = canRequestAds,
                            rewardedAdState = rewardedAdState,
                            isSubmitting = isSubmitting,
                            onSubmitTaskProof = viewModel::submitTaskProof,
                            onSubmitQuizAttempt = viewModel::submitQuizAttempt,
                            onWatchRewardedAd = {
                                val hostActivity = activity ?: return@EarnHubScreen
                                app.rewardedAdManager.showRewardedAd(
                                    activity = hostActivity,
                                    userId = currentUserId,
                                    onRewardEarned = { adUnitId, nonce ->
                                        viewModel.logAdRewardClaim(adUnitId, nonce)
                                    },
                                    onAdClosedWithoutReward = {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Watch the full video to earn points.")
                                        }
                                    },
                                    onError = { err ->
                                        scope.launch { snackbarHostState.showSnackbar(err) }
                                    }
                                )
                            },
                            onRetryLoadRewardedAd = { app.rewardedAdManager.loadAd() },
                            onNaturalTransitionAd = {
                                activity?.let { app.interstitialAdManager.maybeShowAtNaturalTransition(it) }
                            }
                        )

                        MainTab.REFER -> ReferScreen(
                            strings = strings,
                            profileState = profileState,
                            referralsState = referralsState,
                            settings = settings,
                            isSubmitting = isSubmitting,
                            onApplyReferralCode = viewModel::applyReferralCode,
                            onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )

                        MainTab.STORE -> WalletStoreScreen(
                            strings = strings,
                            userEmail = userEmail,
                            walletState = walletState,
                            giftCardsState = giftCardsState,
                            redemptionsState = redemptionsState,
                            transactionsState = transactionsState,
                            canRequestAds = canRequestAds,
                            isSubmitting = isSubmitting,
                            onRequestRedemption = viewModel::requestRedemption,
                            onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )

                        MainTab.PROFILE -> ProfileScreen(
                            strings = strings,
                            profileState = profileState,
                            notificationsState = notificationsState,
                            themeMode = prefs.themeMode,
                            language = prefs.language,
                            isAdmin = isAdmin,
                            isPrivacyOptionsRequired = isPrivacyOptionsRequired,
                            adminTasks = adminTasks,
                            adminSubmissions = adminSubmissions,
                            adminRedemptions = adminRedemptions,
                            adminGiftCards = adminGiftCards,
                            adminGiftCardCodes = adminGiftCardCodes,
                            appSettings = settings,
                            onThemeAndLanguageChange = { lang, mode ->
                                viewModel.setThemeAndLanguage(lang, mode)
                            },
                            onManagePrivacyConsent = {
                                activity?.let {
                                    app.consentManager.showPrivacyOptionsForm(it) { err ->
                                        if (err != null) {
                                            scope.launch { snackbarHostState.showSnackbar(err) }
                                        }
                                    }
                                }
                            },
                            onMarkNotificationRead = viewModel::markNotificationRead,
                            onRequestAccountDeletion = viewModel::requestAccountDeletion,
                            onSignOut = {
                                signOutUser(
                                    credentialManager = credentialManager,
                                    scope = scope
                                )
                            },
                            onAdminCreateTask = viewModel::adminCreateTask,
                            onAdminToggleTaskActive = viewModel::adminToggleTaskActive,
                            onAdminCreateGiftCard = viewModel::adminCreateGiftCard,
                            onAdminUpdateGiftCard = viewModel::adminUpdateGiftCard,
                            onAdminAddGiftCardCodes = viewModel::adminAddGiftCardCodes,
                            onAdminUpdateGiftCardCode = viewModel::adminUpdateGiftCardCode,
                            onAdminDeleteGiftCardCode = viewModel::adminDeleteGiftCardCode,
                            onAdminDeleteGiftCard = viewModel::adminDeleteGiftCard,
                            onAdminReviewSubmission = viewModel::adminReviewSubmission,
                            onAdminUpdateRedemption = viewModel::adminUpdateRedemption,
                            onAdminUpdateAdSettings = viewModel::adminUpdateAdSettings
                        )
                    }
                }
            }
        }
    }
}
