package com.example

import com.example.review.InAppReviewAndShareManager

import androidx.activity.result.contract.ActivityResultContracts
import com.example.update.InAppUpdateController
import com.example.update.InAppUpdateHost

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.annotation.StringRes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.UsageQuotaManager
import com.example.data.ScopeCraftDatabase
import com.example.data.ScopeCraftRepository
import com.example.engagement.InAppSuggestionManager
import com.example.engagement.InAppSuggestionType
import com.example.ui.AppScreen
import com.example.ui.ScopeCraftViewModel
import com.example.ui.components.AppStoreActions
import com.example.ui.components.EngagementPromptDialog
import com.example.ui.components.MilestoneCelebrationDialog
import com.example.ui.components.ScopeCraftSplashOverlay
import com.example.ui.components.SupportDonationDialog
import com.example.ui.components.TopBarSupportAction
import com.example.ui.screens.CaptureHubScreen
import com.example.ui.screens.PriceBookSettingsScreen
import com.example.ui.screens.SanityCheckEditorScreen
import com.example.ui.screens.SendAndCloseScreen
import com.example.ui.screens.UpgradeToProScreen
import com.example.ui.theme.ScopeCraftTheme
import com.example.util.configureAppCheck
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var inAppReviewAndShareManager: InAppReviewAndShareManager

    private lateinit var inAppUpdateController: InAppUpdateController

    private val inAppUpdateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        inAppUpdateController.handleActivityResult(result.resultCode)
    }

    private lateinit var viewModel: ScopeCraftViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        inAppReviewAndShareManager = InAppReviewAndShareManager(this).also {
            it.recordAppLaunch()
        }
        inAppUpdateController = InAppUpdateController(this).also {
            it.attach(inAppUpdateLauncher)
        }
        inAppUpdateController.checkForUpdates(manual = false, autoLaunchFlow = true)
        // STEP 1: Mandatory App Check setup with launch intent before UI, ViewModels, or Firebase ops
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val database = ScopeCraftDatabase.getInstance(applicationContext)
        val repository = ScopeCraftRepository(
            dao = database.scopeCraftDao(),
            jobWalkthroughDao = database.jobWalkthroughDao()
        )
        val quotaManager = UsageQuotaManager(applicationContext)
        val suggestionManager = InAppSuggestionManager(applicationContext)
        viewModel = ViewModelProvider(
            this,
            ScopeCraftViewModel.Factory(applicationContext, repository, quotaManager, suggestionManager)
        )[ScopeCraftViewModel::class.java]

        setContent {
            InAppUpdateHost(controller = inAppUpdateController) {

            val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !isDarkTheme
                    controller.isAppearanceLightNavigationBars = !isDarkTheme
                }
            }
            ScopeCraftTheme(darkTheme = isDarkTheme) {
                ScopeCraftAppShell(
                    hostActivity = this@MainActivity,
                    viewModel = viewModel,
                    isDarkTheme = isDarkTheme
                )
            }
        
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::inAppUpdateController.isInitialized) inAppUpdateController.resumeStalledUpdateIfNeeded()
        if (::viewModel.isInitialized) {
            viewModel.refreshBillingOnResume()
        }
    }

    override fun onStart() {
        super.onStart()
        if (::inAppUpdateController.isInitialized) inAppUpdateController.onStart()
    }

    override fun onStop() {
        if (::inAppUpdateController.isInitialized) inAppUpdateController.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        if (::inAppUpdateController.isInitialized) inAppUpdateController.onDestroy()
        super.onDestroy()
    }
}

private data class NavDestination(
    val screen: AppScreen,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScopeCraftAppShell(
    hostActivity: Activity,
    viewModel: ScopeCraftViewModel,
    isDarkTheme: Boolean
) {
    val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
    val draft by viewModel.captureDraft.collectAsStateWithLifecycle()
    val activeQuote by viewModel.activeQuote.collectAsStateWithLifecycle()
    val allQuotes by viewModel.allQuotes.collectAsStateWithLifecycle()
    val priceBook by viewModel.priceBook.collectAsStateWithLifecycle()
    val profile by viewModel.contractorProfile.collectAsStateWithLifecycle()
    val quotaState by viewModel.quotaState.collectAsStateWithLifecycle()
    val billingState by viewModel.billingState.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBannerMessage.collectAsStateWithLifecycle()
    val activeAutoPrompt by viewModel.activeAutoPrompt.collectAsStateWithLifecycle()
    val suggestionState by viewModel.suggestionState.collectAsStateWithLifecycle()
    val activeMilestone by viewModel.activeMilestone.collectAsStateWithLifecycle()
    val showDonationDialog by viewModel.showDonationDialog.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var showSplash by remember { mutableStateOf(true) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(statusBanner) {
        statusBanner?.let { uiText ->
            snackbarHostState.showSnackbar(uiText.resolve(context))
            viewModel.clearBannerMessage()
        }
    }

    // BackHandler returns secondary screens to Capture Hub (or previous screen from Upgrade)
    BackHandler(enabled = currentScreen != AppScreen.CAPTURE_HUB) {
        if (currentScreen == AppScreen.UPGRADE_TO_PRO) {
            viewModel.navigateBackFromUpgrade()
        } else {
            viewModel.navigateTo(AppScreen.CAPTURE_HUB)
        }
    }

    val destinations = remember {
        listOf(
            NavDestination(
                screen = AppScreen.CAPTURE_HUB,
                labelRes = R.string.nav_capture_hub,
                selectedIcon = Icons.Filled.Videocam,
                unselectedIcon = Icons.Outlined.Videocam,
                testTag = "nav_capture_hub"
            ),
            NavDestination(
                screen = AppScreen.SANITY_CHECK_EDITOR,
                labelRes = R.string.nav_sanity_check,
                selectedIcon = Icons.Filled.EditNote,
                unselectedIcon = Icons.Outlined.EditNote,
                testTag = "nav_draft_editor"
            ),
            NavDestination(
                screen = AppScreen.SEND_AND_CLOSE,
                labelRes = R.string.nav_send_close,
                selectedIcon = Icons.Filled.Description,
                unselectedIcon = Icons.Outlined.Description,
                testTag = "nav_send_pdf"
            ),
            NavDestination(
                screen = AppScreen.PRICE_BOOK_SETTINGS,
                labelRes = R.string.nav_price_book,
                selectedIcon = Icons.Filled.Inventory2,
                unselectedIcon = Icons.Outlined.Inventory2,
                testTag = "nav_price_book"
            )
        )
    }

    if (activeAutoPrompt != null && !showSplash && !showDonationDialog && currentScreen != AppScreen.UPGRADE_TO_PRO) {
        val promptType = activeAutoPrompt!!
        EngagementPromptDialog(
            promptType = promptType,
            onAccept = {
                viewModel.onAutoPromptAccepted(promptType)
                when (promptType) {
                    InAppSuggestionType.UPDATE, InAppSuggestionType.RATE -> AppStoreActions.openPlayStore(context)
                    InAppSuggestionType.SHARE -> AppStoreActions.shareApp(context)
                    InAppSuggestionType.PRO_UPGRADE -> viewModel.openProUpgradeDialog()
                    InAppSuggestionType.DONATE -> viewModel.openDonationDialog("auto_prompt")
                }
            },
            onLater = { viewModel.onAutoPromptDismissed(promptType) },
            onNeverAsk = { viewModel.onAutoPromptNeverAsk(promptType) }
        )
    }

    if (activeMilestone != null && activeAutoPrompt == null && !showSplash && !showDonationDialog && currentScreen != AppScreen.UPGRADE_TO_PRO) {
        MilestoneCelebrationDialog(
            milestoneCount = activeMilestone!!,
            onSupportClick = { viewModel.openDonationDialog("milestone_${activeMilestone}") },
            onDismiss = { viewModel.dismissActiveMilestone() }
        )
    }

    if (showDonationDialog) {
        SupportDonationDialog(
            hostActivity = hostActivity,
            billingState = billingState,
            isActiveSupporter = suggestionState.isActiveSupporter,
            onGooglePlayTip = { activity, tier ->
                viewModel.launchDonationTip(activity ?: hostActivity, tier)
            },
            onShowMessage = { msg ->
                coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onDismiss = { viewModel.dismissDonationDialog() }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        navigationIcon = {
                            if (currentScreen == AppScreen.UPGRADE_TO_PRO) {
                                IconButton(
                                    onClick = { viewModel.navigateBackFromUpgrade() },
                                    modifier = Modifier.testTag("upgrade_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.cd_navigate_back)
                                    )
                                }
                            }
                        },
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_scopecraft_emblem_1795782090331),
                                    contentDescription = stringResource(R.string.cd_app_icon),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Text(
                                        text = stringResource(
                                            when (currentScreen) {
                                                AppScreen.CAPTURE_HUB -> R.string.nav_capture_hub
                                                AppScreen.SANITY_CHECK_EDITOR -> R.string.nav_sanity_check
                                                AppScreen.SEND_AND_CLOSE -> R.string.nav_send_close
                                                AppScreen.PRICE_BOOK_SETTINGS -> R.string.nav_price_book
                                                AppScreen.UPGRADE_TO_PRO -> R.string.nav_upgrade_pro
                                            }
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        },
                        actions = {
                            TopBarSupportAction(
                                isActiveSupporter = suggestionState.isActiveSupporter,
                                onClick = { viewModel.openDonationDialog("top_bar") }
                            )
                            IconButton(
                                onClick = { viewModel.toggleTheme() },
                                modifier = Modifier.testTag("toggle_daylight_theme_button")
                            ) {
                                AnimatedContent(
                                    targetState = isDarkTheme,
                                    transitionSpec = {
                                        (fadeIn(tween(180)) + scaleIn(initialScale = 0.78f, animationSpec = tween(180))) togetherWith
                                            (fadeOut(tween(140)) + scaleOut(targetScale = 0.78f, animationSpec = tween(140)))
                                    },
                                    label = "theme_icon_transition"
                                ) { dark ->
                                    Icon(
                                        imageVector = if (dark) Icons.Default.LightMode else Icons.Default.DarkMode,
                                        contentDescription = stringResource(
                                            if (dark) R.string.cd_theme_light else R.string.cd_theme_dark
                                        ),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    )
                },
                bottomBar = {
                    if (!useNavigationRail && currentScreen != AppScreen.UPGRADE_TO_PRO) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            destinations.forEach { dest ->
                                val selected = currentScreen == dest.screen
                                val destLabel = stringResource(dest.labelRes)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.navigateTo(dest.screen) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = destLabel
                                        )
                                    },
                                    label = { Text(destLabel, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag(dest.testTag)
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
                        .imePadding()
                ) {
                    if (useNavigationRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            destinations.forEach { dest ->
                                val selected = currentScreen == dest.screen
                                val destLabel = stringResource(dest.labelRes)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.navigateTo(dest.screen) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = destLabel
                                        )
                                    },
                                    label = { Text(destLabel) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    AnimatedContent(
                        targetState = currentScreen,
                        transitionSpec = {
                            if (targetState == AppScreen.UPGRADE_TO_PRO) {
                                (slideInVertically(tween(260)) { it / 12 } + fadeIn(tween(240))) togetherWith
                                    fadeOut(tween(160))
                            } else if (initialState == AppScreen.UPGRADE_TO_PRO) {
                                fadeIn(tween(220)) togetherWith
                                    (slideOutVertically(tween(220)) { it / 12 } + fadeOut(tween(180)))
                            } else {
                                val forward = targetState.ordinal >= initialState.ordinal
                                val dir = if (forward) 1 else -1
                                (slideInHorizontally(tween(240)) { dir * (it / 16) } + fadeIn(tween(220))) togetherWith
                                    (slideOutHorizontally(tween(180)) { -dir * (it / 16) } + fadeOut(tween(160)))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        label = "screen_transition"
                    ) { screen ->
                        when (screen) {
                            AppScreen.CAPTURE_HUB -> CaptureHubScreen(
                                draft = draft,
                                profile = profile,
                                quota = quotaState,
                                allQuotes = allQuotes,
                                aiState = aiState,
                                viewModel = viewModel
                            )
                            AppScreen.SANITY_CHECK_EDITOR -> SanityCheckEditorScreen(
                                quote = activeQuote,
                                priceBook = priceBook,
                                viewModel = viewModel
                            )
                            AppScreen.SEND_AND_CLOSE -> SendAndCloseScreen(
                                quote = activeQuote,
                                profile = profile,
                                viewModel = viewModel,
                                onShowSnackbar = { msg ->
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(msg)
                                    }
                                }
                            )
                            AppScreen.PRICE_BOOK_SETTINGS -> PriceBookSettingsScreen(
                                profile = profile,
                                quota = quotaState,
                                priceBook = priceBook,
                                viewModel = viewModel
                            )
                            AppScreen.UPGRADE_TO_PRO -> UpgradeToProScreen(
                                hostActivity = hostActivity,
                                quota = quotaState,
                                billingState = billingState,
                                totalSavedQuotes = allQuotes.size,
                                onSubscribePro = { activity -> viewModel.launchProSubscriptionPurchase(activity ?: hostActivity) },
                                onPurchaseCreditPack = { activity -> viewModel.launchCreditPackPurchase(activity ?: hostActivity) },
                                onRestorePurchases = { viewModel.restorePurchases() },
                                onManageSubscription = { viewModel.openPlaySubscriptionsManagement(context) },
                                onClaimGraceCredits = { viewModel.claimGraceCredits() },
                                onToggleEcoLite = { viewModel.toggleEcoLiteMode() },
                                onContinueOfflineFree = {
                                    viewModel.generateOfflineDeterministicEstimate(queueForLaterSync = false)
                                },
                                onOpenByokSettings = { viewModel.navigateTo(AppScreen.PRICE_BOOK_SETTINGS) },
                                onBack = { viewModel.navigateBackFromUpgrade() },
                                modifier = Modifier.navigationBarsPadding()
                            )
                        }
                    }
                }
            }
        }

        // Animated Blueprint Launch Splash Overlay
        AnimatedVisibility(
            visible = showSplash,
            enter = fadeIn(),
            exit = fadeOut(animationSpec = tween(360))
        ) {
            ScopeCraftSplashOverlay(onFinished = {
                showSplash = false
                viewModel.setSplashVisible(false)
            })
        }
    }
}
