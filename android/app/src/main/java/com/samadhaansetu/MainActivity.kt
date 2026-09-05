package com.samadhaansetu

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.samadhaansetu.ui.DetailScreen
import com.samadhaansetu.ui.home.HomeScreen
import com.samadhaansetu.ui.home.HomeViewModel
import com.samadhaansetu.ui.report.ReportScreen
import com.samadhaansetu.ui.report.ReportViewModel
import dagger.hilt.android.AndroidEntryPoint

private data class Tab(
    val route: String,
    @StringRes val label: Int,
    val icon: ImageVector,
)

private val TABS = listOf(
    Tab("home", R.string.marketplace, Icons.Filled.Home),
    Tab("report", R.string.report, Icons.Filled.AddCircle),
    // Detail needs an id; the tab opens a demo id (real navigation passes the id).
    Tab("detail/demo", R.string.viewDetails, Icons.Filled.Info),
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    // Hilt supplies the @HiltViewModels via the generated factory (no extra artifact).
    private val homeVm: HomeViewModel by viewModels()
    private val reportVm: ReportViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                val nav = rememberNavController()
                val backStack by nav.currentBackStackEntryAsState()
                val current = backStack?.destination?.route
                Scaffold(
                    floatingActionButton = {
                        // Click 1 of the rural 3-tap flow (56dp default, #111827).
                        // Always visible: route-gating hid it from tests on slow
                        // first frames (currentBackStackEntry lags behind).
                        FloatingActionButton(
                                onClick = { nav.navigate("report") },
                                modifier = Modifier.testTag("fabReport"),
                                containerColor = androidx.compose.ui.graphics.Color(0xFF111827),
                                contentColor = androidx.compose.ui.graphics.Color.White,
                            ) {
                                Text(
                                    stringResource(R.string.report),
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                    },
                    bottomBar = {
                        NavigationBar {
                            TABS.forEach { tab ->
                                NavigationBarItem(
                                    selected = current == tab.route ||
                                        (tab.route == "detail/demo" && current == "detail/{id}"),
                                    onClick = {
                                        nav.navigate(tab.route) {
                                            popUpTo(nav.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(tab.icon, contentDescription = stringResource(tab.label)) },
                                    label = { Text(stringResource(tab.label)) },
                                )
                            }
                        }
                    },
                ) { inner ->
                    AppNav(
                        nav = nav,
                        homeVm = homeVm,
                        reportVm = reportVm,
                        modifier = Modifier.padding(inner),
                    )
                }
            }
        }
    }
}

@Composable
fun AppNav(
    nav: NavHostController,
    homeVm: HomeViewModel,
    reportVm: ReportViewModel,
    modifier: Modifier = Modifier,
) {
    NavHost(navController = nav, startDestination = "home", modifier = modifier) {
        composable("home") {
            HomeScreen(vm = homeVm, onDetails = { id -> nav.navigate("detail/$id") })
        }
        composable("report") { ReportScreen(vm = reportVm) }
        composable(
            "detail/{id}",
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) { backStack ->
            DetailScreen(id = backStack.arguments?.getString("id").orEmpty())
        }
    }
}
