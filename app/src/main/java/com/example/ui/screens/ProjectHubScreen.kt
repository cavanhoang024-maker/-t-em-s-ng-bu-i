package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.viewmodel.GitHubViewModel

@Composable
fun ProjectHubScreen(
    viewModel: GitHubViewModel,
    onSendFileToChat: (fileName: String, content: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Mã nguồn, 1 = GitHub

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp
        ) {
            SecondaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Mã nguồn") },
                    modifier = Modifier.testTag("project_tab_code")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("GitHub (PR / APK)") },
                    modifier = Modifier.testTag("project_tab_github")
                )
            }
        }

        if (selectedTab == 0) {
            CodeScreen(
                viewModel = viewModel,
                onSendFileToMesh = onSendFileToChat,
                modifier = Modifier.weight(1f)
            )
        } else {
            CiCdScreen(
                viewModel = viewModel,
                onNavigateToCode = { selectedTab = 0 },
                modifier = Modifier.weight(1f)
            )
        }
    }
}
