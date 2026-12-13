package com.example.stationops

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.stationops.data.util.UploadRecoveryManager
import com.example.stationops.ui.Routes
import com.example.stationops.ui.dashboard.DashboardScreen
import com.example.stationops.ui.dashboard.DashboardViewModel
import com.example.stationops.ui.groups.GroupDetailScreen
import com.example.stationops.ui.groups.GroupViewModel
import com.example.stationops.ui.login.LoginScreen
import com.example.stationops.ui.login.LoginViewModel
import com.example.stationops.ui.station_detail.StationDetailScreen
import com.example.stationops.ui.station_detail.StationDetailViewModel
import com.example.stationops.ui.theme.StationOpsTheme

/**
 * Upload Recovery Trigger Site:
 * Scans and re-enqueues orphaned pending uploads on:
 * 1. App launch (process creation).
 * 2. Whenever Firebase auth state transitions from signed-out to signed-in.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        // Initialize session-wide orphaned upload recovery manager
        UploadRecoveryManager.init(applicationContext)

        enableEdgeToEdge()
        setContent {
            StationOpsTheme {
                val navController = rememberNavController()

                // Shared-axis style transitions: new screens slide in from the right, going
                // back slides them out. Short durations keep navigation feeling snappy.
                val duration = 280
                NavHost(
                    navController = navController,
                    startDestination = Routes.LOGIN,
                    enterTransition = {
                        slideIntoContainer(
                            AnimatedContentTransitionScope.SlideDirection.Start,
                            tween(duration)
                        ) { it / 4 } + fadeIn(tween(duration))
                    },
                    exitTransition = { fadeOut(tween(duration / 2)) },
                    popEnterTransition = { fadeIn(tween(duration)) },
                    popExitTransition = {
                        slideOutOfContainer(
                            AnimatedContentTransitionScope.SlideDirection.End,
                            tween(duration)
                        ) { it / 4 } + fadeOut(tween(duration / 2))
                    }
                ) {

                    composable(Routes.LOGIN) {
                        val vm = viewModel<LoginViewModel>()
                        LoginScreen(viewModel = vm) { role ->
                            navController.navigate(Routes.dashboard(role)) {
                                popUpTo(Routes.LOGIN) { inclusive = true }
                            }
                        }
                    }

                    composable(Routes.DASHBOARD) { backStackEntry ->
                        val role = backStackEntry.arguments?.getString("role") ?: "employee"
                        val isAdmin = (role == "admin")
                        val vm = viewModel<DashboardViewModel>()

                        DashboardScreen(
                            viewModel = vm,
                            isAdmin = isAdmin,
                            onStationClick = { stationId, stationName ->
                                navController.navigate(Routes.details(stationId, role, stationName))
                            },
                            onGroupClick = { groupId, groupName ->
                                navController.navigate(Routes.groupDetail(groupId, groupName))
                            },
                            onLogout = {
                                navController.navigate(Routes.LOGIN) {
                                    popUpTo(0)
                                }
                            }
                        )
                    }

                    composable(Routes.GROUP_DETAIL) { backStackEntry ->
                        val groupId = backStackEntry.arguments?.getString("groupId") ?: ""
                        val groupName = backStackEntry.arguments?.getString("groupName") ?: "Group"
                        val vm = viewModel<GroupViewModel>()

                        GroupDetailScreen(
                            viewModel = vm,
                            groupId = groupId,
                            groupName = groupName,
                            onStationClick = { stationId, stationName ->
                                navController.navigate(Routes.details(stationId, "admin", stationName))
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.DETAILS) { backStackEntry ->
                        val stationId = backStackEntry.arguments?.getString("stationId") ?: ""
                        val role = backStackEntry.arguments?.getString("role") ?: "employee"
                        val stationName = backStackEntry.arguments?.getString("stationName") ?: "Station"
                        val vm = viewModel<StationDetailViewModel>()

                        StationDetailScreen(
                            viewModel = vm,
                            stationId = stationId,
                            isAdmin = (role == "admin"),
                            stationName = stationName,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
