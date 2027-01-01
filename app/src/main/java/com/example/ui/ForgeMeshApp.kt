package com.example.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.AppContainer
import com.example.ui.screens.ChatHubScreen
import com.example.ui.screens.ModulesScreen
import com.example.ui.screens.ProjectHubScreen
import com.example.ui.theme.ForgeMeshTheme
import com.example.ui.viewmodel.AutoRoomViewModel
import com.example.ui.viewmodel.GitHubViewModel
import com.example.ui.viewmodel.MeshViewModel
import com.example.ui.viewmodel.ModulesViewModel

private const val ROUTE_CHAT = "chat"
private const val ROUTE_PROJECT = "project"
private const val ROUTE_SETTINGS = "settings"

private data class NavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val NAV_ITEMS = listOf(
    NavItem(ROUTE_CHAT, "Chat AI", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    NavItem(ROUTE_PROJECT, "Dự án", Icons.Filled.Code, Icons.Outlined.Code),
    NavItem(ROUTE_SETTINGS, "Cài đặt", Icons.Filled.Tune, Icons.Outlined.Tune)
)

@Composable
fun ForgeMeshApp(container: AppContainer) {
    val factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = when (modelClass) {
            MeshViewModel::class.java -> MeshViewModel(container) as T
            AutoRoomViewModel::class.java -> AutoRoomViewModel(container) as T
            GitHubViewModel::class.java -> GitHubViewModel(container) as T
            ModulesViewModel::class.java -> ModulesViewModel(container) as T
            else -> throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
        }
    }

    val meshVm: MeshViewModel = viewModel(factory = factory)
    val autoVm: AutoRoomViewModel = viewModel(factory = factory)
    val gitHubVm: GitHubViewModel = viewModel(factory = factory)
    val modulesVm: ModulesViewModel = viewModel(factory = factory)

    val prefs by modulesVm.prefs.collectAsStateWithLifecycle()

    ForgeMeshTheme(darkTheme = prefs.darkTheme) {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route ?: ROUTE_CHAT

        val navigateToTab: (String) -> Unit = { route ->
            if (currentRoute != route) {
                navController.navigate(route) {
                    popUpTo(ROUTE_CHAT) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            NAV_ITEMS.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag("nav_${item.route}")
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
                    if (useRail) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                            NAV_ITEMS.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToTab(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag("rail_${item.route}")
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_CHAT,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(ROUTE_CHAT) {
                            ChatHubScreen(
                                meshVm = meshVm,
                                autoVm = autoVm,
                                onOpenCodeInProject = { fileName, code ->
                                    gitHubVm.openScratchpad(fileName, code)
                                    navigateToTab(ROUTE_PROJECT)
                                },
                                onOpenSettings = { navigateToTab(ROUTE_SETTINGS) }
                            )
                        }
                        composable(ROUTE_PROJECT) {
                            ProjectHubScreen(
                                viewModel = gitHubVm,
                                onSendFileToChat = { fileName, content ->
                                    meshVm.attachFile(fileName, content)
                                    navigateToTab(ROUTE_CHAT)
                                }
                            )
                        }
                        composable(ROUTE_SETTINGS) {
                            ModulesScreen(
                                viewModel = modulesVm,
                                isFirebaseReady = container.isFirebaseReady()
                            )
                        }
                    }
                }
            }
        }
    }
}
