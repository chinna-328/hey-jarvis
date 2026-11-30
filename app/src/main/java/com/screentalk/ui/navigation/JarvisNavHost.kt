package com.screentalk.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.screentalk.ui.automation.AutomationScreen
import com.screentalk.ui.chat.ChatScreen
import com.screentalk.ui.chat.ChatViewModel
import com.screentalk.ui.drawer.DrawerActions
import com.screentalk.ui.home.HomeScreen
import com.screentalk.ui.settings.SettingsPage
import com.screentalk.ui.settings.SettingsPageScreen
import com.screentalk.ui.settings.SettingsScreen

@Composable
fun JarvisNavHost(nav: NavHostController) {
    // Opening a chat replaces the current one, so Back from a chat leaves the app (like ChatGPT).
    val openChat = { id: String? ->
        nav.navigate(Routes.chat(id)) {
            popUpTo(0) { inclusive = true }
            launchSingleTop = true
        }
    }
    val openPage = { page: SettingsPage ->
        if (page == SettingsPage.AUTOMATION) nav.navigate(Routes.AUTOMATION) else nav.navigate(Routes.settingsPage(page))
    }
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(navController = nav, startDestination = Routes.CHAT_PATTERN) {
        composable(
            Routes.CHAT_PATTERN,
            arguments = listOf(
                navArgument(ChatViewModel.ARG_CHAT_ID) {
                    type = NavType.StringType
                    nullable = true
                }
            )
        ) {
            ChatScreen(
                DrawerActions(
                    onNewChat = { openChat(null) },
                    onOpenChat = { openChat(it) },
                    onSeeAll = { nav.navigate(Routes.CHATS) },
                    onAutomation = { nav.navigate(Routes.AUTOMATION) },
                    onMemory = { openPage(SettingsPage.MEMORY) },
                    onProfile = { nav.navigate(Routes.SETTINGS) }
                )
            )
        }
        composable(Routes.CHATS) { HomeScreen(onOpenChat = { openChat(it) }, onBack = back) }
        composable(Routes.SETTINGS) { SettingsScreen(onBack = back, onOpen = openPage) }
        composable(
            Routes.SETTINGS_PAGE_PATTERN,
            arguments = listOf(
                navArgument(Routes.SETTINGS_PAGE_ARG) {
                    type = NavType.StringType
                }
            )
        ) { entry ->
            val page = SettingsPage.fromRoute(entry.arguments?.getString(Routes.SETTINGS_PAGE_ARG)) ?: SettingsPage.ACCOUNT
            SettingsPageScreen(page, onBack = back)
        }
        composable(Routes.AUTOMATION) { AutomationScreen(onBack = back) }
    }
}
