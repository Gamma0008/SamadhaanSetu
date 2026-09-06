package com.samadhaansetu

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.samadhaansetu.ui.components.ERPBottomNav
import com.samadhaansetu.ui.components.ERPTopBar
import com.samadhaansetu.ui.components.OfflineBanner
import com.samadhaansetu.ui.screens.*
import com.samadhaansetu.ui.theme.SamadhaanSetuTheme
import com.samadhaansetu.viewmodel.MainViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            SamadhaanSetuTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val navController = rememberNavController()
                val snackbarHostState = remember { SnackbarHostState() }
                var currentRoute by remember { mutableStateOf("home") }

                // Observe Toast Messages
                LaunchedEffect(uiState.toastMessage) {
                    uiState.toastMessage?.let { msg ->
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                        viewModel.clearToast()
                    }
                }

                Scaffold(
                    topBar = {
                        Column {
                            ERPTopBar(
                                currentLang = uiState.currentLang,
                                onLangChange = { lang -> viewModel.setLanguage(lang) }
                            )
                            OfflineBanner(
                                unsyncedCount = uiState.unsyncedCount,
                                onSyncNow = { viewModel.forceSyncNow() }
                            )
                        }
                    },
                    bottomBar = {
                        ERPBottomNav(
                            currentRoute = currentRoute,
                            onNavigate = { route ->
                                currentRoute = route
                                navController.navigate(route) {
                                    popUpTo("home") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    },
                    snackbarHost = { SnackbarHost(snackbarHostState) }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = "home",
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        // S1: Home Nearby
                        composable("home") {
                            HomeScreen(
                                challenges = uiState.nearbyChallenges,
                                currentLang = uiState.currentLang,
                                onSelectChallenge = { item ->
                                    viewModel.selectChallenge(item)
                                    navController.navigate("detail")
                                }
                            )
                        }

                        // S2: Report Problem
                        composable("report") {
                            ReportScreen(
                                onSubmit = { title, category, desc, mediaPath ->
                                    viewModel.submitReportOffline(title, category, desc, mediaPath)
                                    currentRoute = "my"
                                    navController.navigate("my")
                                }
                            )
                        }

                        // S3: Proof Upload
                        composable("proof") {
                            UploadProofScreen(
                                challenge = uiState.selectedChallenge,
                                onUploadSuccess = { msg ->
                                    viewModel.showToast(msg)
                                    currentRoute = "detail"
                                    navController.navigate("detail")
                                }
                            )
                        }

                        // S4: Detail & Quorum
                        composable("detail") {
                            DetailScreen(
                                challenge = uiState.selectedChallenge,
                                auditList = uiState.challengeAudit,
                                currentLang = uiState.currentLang,
                                onBack = { navController.popBackStack() },
                                onVerify = { id -> viewModel.castVerification(id) },
                                onConfirmRelease = { id, n -> viewModel.confirmMilestone(id, n) }
                            )
                        }

                        // S5: Marketplace
                        composable("market") {
                            MarketplaceScreen(
                                challenges = uiState.allChallenges.ifEmpty { uiState.nearbyChallenges },
                                currentLang = uiState.currentLang,
                                onFilterChange = { dist, st -> viewModel.loadAllChallenges(status = st, district = dist) },
                                onSelectChallenge = { item ->
                                    viewModel.selectChallenge(item)
                                    navController.navigate("detail")
                                }
                            )
                        }

                        // S6: My Reports & Audit
                        composable("my") {
                            MyReportsScreen(
                                pendingList = uiState.pendingList,
                                globalAuditList = uiState.globalAudit,
                                onRetrySync = { _ -> viewModel.forceSyncNow() }
                            )
                        }
                    }
                }
            }
        }
    }
}
