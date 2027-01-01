package com.example.core

import android.content.Context
import com.example.data.ai.AiEngine
import com.example.data.ai.AutoRoomEngine
import com.example.data.ai.MultiAgentOrchestrator
import com.example.data.ai.QuotaPoolManager
import com.example.data.local.AppDatabase
import com.example.data.local.ChatSessionEntity
import com.example.data.local.PreferencesManager
import com.example.data.remote.CustomProviderClient
import com.example.data.remote.GitHubRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AppDatabase = AppDatabase.getInstance(appContext)
    val prefs: PreferencesManager = PreferencesManager(appContext)
    val gitHubRepository: GitHubRepository = GitHubRepository()
    val customProviderClient: CustomProviderClient = CustomProviderClient()
    val quotaPoolManager: QuotaPoolManager = QuotaPoolManager(database.apiKeyPoolDao())

    val aiEngine: AiEngine = AiEngine(
        appContext = appContext,
        customProviderClient = customProviderClient,
        quotaPoolManager = quotaPoolManager
    )

    fun isFirebaseReady(): Boolean = isFirebaseAppReady(appContext)

    val orchestrator: MultiAgentOrchestrator = MultiAgentOrchestrator(
        aiEngine = aiEngine,
        agentDao = database.agentModuleDao(),
        providerDao = database.providerDao(),
        chatDao = database.chatDao(),
        patchDao = database.patchDao(),
        contextFileDao = database.contextFileDao()
    )

    val autoRoomEngine: AutoRoomEngine = AutoRoomEngine(
        aiEngine = aiEngine,
        agentDao = database.agentModuleDao(),
        providerDao = database.providerDao(),
        autoRoomDao = database.autoRoomDao()
    )

    init {
        initScope.launch {
            database.providerDao().insertAllIgnore(AppDatabase.defaultProviders())
            database.agentModuleDao().insertAllIgnore(AppDatabase.defaultAgents())
            val sessions = database.chatDao().observeSessions().first()
            if (sessions.isEmpty()) {
                database.chatDao().upsertSession(
                    ChatSessionEntity(
                        id = DEFAULT_SESSION_ID,
                        title = "Main Workspace"
                    )
                )
            }
        }
    }

    companion object {
        const val DEFAULT_SESSION_ID = "default_workspace_session"
    }
}
