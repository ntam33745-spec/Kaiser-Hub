package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.ui.theme.AmenTheme
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalEmerald
import com.example.ui.viewmodel.DshViewModel
import kotlinx.coroutines.launch

private enum class DshRoute(val route: String) {
    Agent("agent"),
    Skills("skills"),
    Lab("lab"),
    Memory("memory"),
    Quota("quota"),
    Telegram("telegram"),
    Settings("settings"),
}

@Composable
fun DshApp(viewModel: DshViewModel) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val activeProjectId by viewModel.activeProjectId.collectAsStateWithLifecycle()
    val lastQuotaRefreshAtMs by viewModel.lastQuotaRefreshAtMs.collectAsStateWithLifecycle()
    val isRefreshingQuotas by viewModel.isRefreshingQuotas.collectAsStateWithLifecycle()
    val bridgeConfig by viewModel.telegramBridgeConfig.collectAsStateWithLifecycle()
    val localBotStatus by viewModel.localBotStatus.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val activeSessionId by viewModel.activeSessionId.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    val subagents by viewModel.subagents.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val schedules by viewModel.schedules.collectAsStateWithLifecycle()
    val scheduleLogs by viewModel.scheduleLogs.collectAsStateWithLifecycle()
    val streamingStatus by viewModel.streamingStatus.collectAsStateWithLifecycle()
    val workspaceFiles by viewModel.workspaceFiles.collectAsStateWithLifecycle()
    val openedFile by viewModel.openedFile.collectAsStateWithLifecycle()
    val toolOutput by viewModel.toolOutput.collectAsStateWithLifecycle()
    val isToolRunning by viewModel.isToolRunning.collectAsStateWithLifecycle()
    val isTestingConnection by viewModel.isTestingConnection.collectAsStateWithLifecycle()
    val connectionResult by viewModel.connectionTestResult.collectAsStateWithLifecycle()
    val isBridgeBusy by viewModel.isBridgeBusy.collectAsStateWithLifecycle()
    val bridgeActionResult by viewModel.bridgeActionResult.collectAsStateWithLifecycle()
    val runningScheduleId by viewModel.runningScheduleId.collectAsStateWithLifecycle()
    val isInstallingRepo by viewModel.isInstallingRepo.collectAsStateWithLifecycle()
    val repoInstallResult by viewModel.repoInstallResult.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val showQuickRepoSheet = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMessage) {
        val msg = toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    val activeSession = sessions.firstOrNull { it.id == activeSessionId }
    val activeProject = projects.firstOrNull { it.id == activeProjectId } ?: projects.firstOrNull()
    val pinnedSkills = remember(activeSession?.activeSkillSlugsJson) {
        viewModel.parseSlugSet(activeSession?.activeSkillSlugsJson ?: "[]")
    }

    val customKeyCount = remember(projects) { projects.count { !it.isBuiltIn } }

    AmenTheme(themeMode = config.themeMode) {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route ?: DshRoute.Telegram.route
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()

        val navigateTo: (String) -> Unit = { route ->
            if (route == DshRoute.Telegram.route) {
                navController.popBackStack(navController.graph.findStartDestination().id, inclusive = false)
            } else {
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
            scope.launch { drawerState.close() }
        }

        val backToHome: () -> Unit = {
            if (!navController.popBackStack()) {
                navController.navigate(DshRoute.Telegram.route) {
                    launchSingleTop = true
                }
            }
        }

        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = currentRoute == DshRoute.Telegram.route || currentRoute == DshRoute.Agent.route,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = MaterialTheme.colorScheme.surface,
                    drawerTonalElevation = 0.dp,
                    modifier = Modifier.width(304.dp),
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                        ) {
                            // Kaiser-Hub Royal brand header with uploaded logo
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.Black,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.ic_kaiser_logo),
                                        contentDescription = stringResource(R.string.cd_agent_avatar),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp)),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.6.sp,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "100% direct gemini api",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            Spacer(Modifier.height(12.dp))

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.createNewSession()
                                        navigateTo(DshRoute.Agent.route)
                                    }
                                    .testTag("drawer_new_chat"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "New session",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }

                            Spacer(Modifier.height(16.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "sessions",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        letterSpacing = 0.8.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${sessions.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                )
                            }

                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                items(sessions, key = { it.id }) { session ->
                                    val selected = session.id == activeSession?.id && currentRoute == DshRoute.Agent.route
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh
                                        else Color.Transparent,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                viewModel.selectSession(session.id)
                                                navigateTo(DshRoute.Agent.route)
                                            },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(end = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(3.dp)
                                                    .height(28.dp)
                                                    .background(
                                                        if (selected) MaterialTheme.colorScheme.primary
                                                        else Color.Transparent
                                                    )
                                            )
                                            Spacer(Modifier.width(9.dp))
                                            Text(
                                                text = if (selected) ">" else "·",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                ),
                                                color = if (selected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = session.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontFamily = if (selected) JetBrainsMonoFontFamily else MaterialTheme.typography.bodyMedium.fontFamily,
                                                    fontSize = 13.sp,
                                                ),
                                                color = if (selected) MaterialTheme.colorScheme.onSurface
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            IconButton(
                                                onClick = { viewModel.deleteSession(session.id) },
                                                modifier = Modifier.testTag("delete_session_${session.id}"),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = stringResource(R.string.cd_delete_item),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.height(10.dp))

                            Text(
                                text = "runtime",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    letterSpacing = 0.8.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                            DrawerToolRow(
                                icon = Icons.Outlined.CloudSync,
                                label = "Telegram Bot Hub",
                                badge = when {
                                    localBotStatus.isRunning -> "on"
                                    bridgeConfig.hasBotToken -> "ready"
                                    else -> "off"
                                },
                                badgeColor = when {
                                    localBotStatus.isRunning -> SignalEmerald
                                    bridgeConfig.hasBotToken -> SignalAmber
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                onClick = { navigateTo(DshRoute.Telegram.route) },
                                testTag = "nav_telegram",
                            )
                            DrawerToolRow(
                                icon = Icons.Outlined.ChatBubbleOutline,
                                label = "Chat trên máy",
                                badge = "${sessions.size}",
                                onClick = { navigateTo(DshRoute.Agent.route) },
                                testTag = "nav_agent_chat",
                            )
                            DrawerToolRow(
                                icon = Icons.Outlined.Extension,
                                label = "Skills Registry",
                                badge = "${skills.count { it.isEnabled }} on",
                                onClick = { navigateTo(DshRoute.Skills.route) },
                                testTag = "nav_skills",
                            )
                            DrawerToolRow(
                                icon = Icons.Outlined.Science,
                                label = "Runtime Lab",
                                badge = "${viewModel.toolDescriptors.size} tools",
                                onClick = { navigateTo(DshRoute.Lab.route) },
                                testTag = "nav_lab",
                            )
                            DrawerToolRow(
                                icon = Icons.Outlined.Memory,
                                label = "Memory Vault",
                                badge = "${memories.size}",
                                onClick = { navigateTo(DshRoute.Memory.route) },
                                testTag = "nav_memory",
                            )
                            DrawerToolRow(
                                icon = Icons.Outlined.Dashboard,
                                label = "Quota Dashboard",
                                badge = "$customKeyCount/${com.example.data.local.ProjectQuotaRegistry.MAX_PROJECTS}",
                                badgeColor = when {
                                    activeProject?.isExhausted() == true -> com.example.ui.theme.SignalCoral
                                    activeProject?.isNearLimit() == true -> SignalAmber
                                    else -> SignalEmerald
                                },
                                onClick = { navigateTo(DshRoute.Quota.route) },
                                testTag = "nav_quota",
                            )
                            DrawerToolRow(
                                icon = Icons.Outlined.Settings,
                                label = "Gemini & Runtime",
                                badge = "ready",
                                badgeColor = SignalEmerald,
                                onClick = { navigateTo(DshRoute.Settings.route) },
                                testTag = "nav_settings",
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                    }
                }
            },
        ) {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = MaterialTheme.colorScheme.background,
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = DshRoute.Telegram.route,
                    ) {
                        composable(DshRoute.Telegram.route) {
                            TelegramBridgeScreen(
                                bridgeConfig = bridgeConfig,
                                localBotStatus = localBotStatus,
                                isBusy = isBridgeBusy,
                                actionResult = bridgeActionResult,
                                activeProject = activeProject,
                                customKeyCount = customKeyCount,
                                toolCount = viewModel.toolDescriptors.size,
                                enabledSkillsCount = skills.count { it.isEnabled },
                                subagentsCount = subagents.size,
                                reasoningEffort = config.reasoningEffort,
                                onReasoningEffortChange = viewModel::setReasoningEffort,
                                autoFailover503 = config.autoFailover,
                                fallbackModel503 = config.geminiFallbackModel,
                                onFallback503Change = viewModel::setFallback503Config,
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onOpenQuotaDashboard = { navigateTo(DshRoute.Quota.route) },
                                onOpenChat = { navigateTo(DshRoute.Agent.route) },
                                onOpenLab = { navigateTo(DshRoute.Lab.route) },
                                onOpenSkills = { navigateTo(DshRoute.Skills.route) },
                                onOpenRepoInstaller = {
                                    viewModel.clearRepoInstallResult()
                                    showQuickRepoSheet.value = true
                                },
                                onSaveConfig = viewModel::saveTelegramBridgeConfig,
                                onVerifyBotToken = viewModel::verifyLocalBotToken,
                                onStartLocalBot = viewModel::startLocalBot,
                                onStopLocalBot = viewModel::stopLocalBot,
                                onClearLocalBotLogs = viewModel::clearLocalBotLogs,
                                onCheckRenderHealth = viewModel::checkRenderHealth,
                                onRegisterWebhook = viewModel::registerTelegramWebhook,
                                onCheckSkillManifest = viewModel::checkSkillManifest,
                                onDispatchHeavyRuntime = viewModel::dispatchHeavyRuntime,
                                onExportStarterTemplates = viewModel::exportBridgeStarterTemplates,
                                onOpenLabFiles = { navigateTo(DshRoute.Lab.route) },
                            )
                        }
                        composable(DshRoute.Agent.route) {
                            AgentChatScreen(
                                config = config,
                                activeProject = activeProject,
                                activeSession = activeSession,
                                messages = messages,
                                skills = skills,
                                subagents = subagents,
                                streamingStatus = streamingStatus,
                                pinnedSkills = pinnedSkills,
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onSendMessage = viewModel::sendMessage,
                                onStopGeneration = viewModel::stopGeneration,
                                onCreateSession = { viewModel.createNewSession() },
                                onSelectSubagent = viewModel::setSessionSubagent,
                                onTogglePinnedSkill = viewModel::toggleSessionPinnedSkill,
                                onSwitchModel = viewModel::switchModel,
                                onOpenSkills = { navigateTo(DshRoute.Skills.route) },
                                onOpenLab = { navigateTo(DshRoute.Lab.route) },
                                onOpenMemory = { navigateTo(DshRoute.Memory.route) },
                                onOpenQuotaDashboard = { navigateTo(DshRoute.Quota.route) },
                                onOpenTelegram = { navigateTo(DshRoute.Telegram.route) },
                                onOpenSettings = { navigateTo(DshRoute.Settings.route) },
                                onCopyToast = viewModel::showToast,
                            )
                        }
                        composable(DshRoute.Skills.route) {
                            SecondaryScreenShell(title = "Quay lại Bot Hub", onBack = backToHome) {
                                SkillsScreen(
                                    skills = skills,
                                    onToggleSkill = viewModel::toggleSkill,
                                    onSaveSkill = viewModel::saveSkill,
                                    onDeleteSkill = viewModel::deleteSkill,
                                    isInstallingRepo = isInstallingRepo,
                                    repoInstallResult = repoInstallResult,
                                    onInstallToolRepo = viewModel::installToolRepo,
                                    onClearRepoInstallResult = viewModel::clearRepoInstallResult,
                                )
                            }
                        }
                        composable(DshRoute.Lab.route) {
                            SecondaryScreenShell(title = "Quay lại Bot Hub", onBack = backToHome) {
                                LabScreen(
                                    subagents = subagents,
                                    files = workspaceFiles,
                                    openedFile = openedFile,
                                    toolDescriptors = viewModel.toolDescriptors,
                                    toolOutput = toolOutput,
                                    isToolRunning = isToolRunning,
                                    schedules = schedules,
                                    scheduleLogs = scheduleLogs,
                                    runningScheduleId = runningScheduleId,
                                    onSaveSubagent = viewModel::saveSubagent,
                                    onDeleteSubagent = viewModel::deleteSubagent,
                                    onRefreshFiles = viewModel::refreshWorkspaceFiles,
                                    onOpenFile = viewModel::openWorkspaceFile,
                                    onCloseFile = viewModel::closeOpenedFile,
                                    onSaveFile = viewModel::saveWorkspaceFile,
                                    onDeleteFile = viewModel::deleteWorkspaceFile,
                                    onRunTool = viewModel::runSandboxTool,
                                    onSaveSchedule = viewModel::saveSchedule,
                                    onDeleteSchedule = viewModel::deleteSchedule,
                                    onRunScheduleNow = viewModel::runScheduleNow,
                                )
                            }
                        }
                        composable(DshRoute.Memory.route) {
                            SecondaryScreenShell(title = "Quay lại Bot Hub", onBack = backToHome) {
                                MemoryScreen(
                                    memories = memories,
                                    onSaveMemory = viewModel::saveMemory,
                                    onTogglePin = viewModel::toggleMemoryPin,
                                    onDeleteMemory = viewModel::deleteMemory,
                                )
                            }
                        }
                        composable(DshRoute.Quota.route) {
                            SecondaryScreenShell(title = "Quay lại Bot Hub", onBack = backToHome) {
                                ProjectQuotaDashboardScreen(
                                    projects = projects,
                                    activeProjectId = activeProjectId,
                                    lastRefreshAtMs = lastQuotaRefreshAtMs,
                                    isRefreshing = isRefreshingQuotas,
                                    onRefreshAll = viewModel::refreshAllProjectQuotas,
                                    onUseProject = viewModel::switchActiveProjectManually,
                                    onToggleEnabled = viewModel::toggleProjectEnabled,
                                    onAddProject = viewModel::addProject,
                                    onQuickAddKey = viewModel::addApiKeyQuick,
                                    onBulkImportProjects = viewModel::bulkAddProjects,
                                    onUpdateProject = viewModel::updateProject,
                                    onRemoveProject = viewModel::removeProject,
                                    onExportPythonMonitor = viewModel::exportPythonQuotaMonitorTemplate,
                                )
                            }
                        }
                        composable(DshRoute.Settings.route) {
                            SecondaryScreenShell(title = "Quay lại Bot Hub", onBack = backToHome) {
                                SettingsScreen(
                                    config = config,
                                    isTestingConnection = isTestingConnection,
                                    connectionResult = connectionResult,
                                    onSaveConfig = viewModel::saveConfig,
                                    onTestConnection = viewModel::testConnection,
                                    onThemeModeChange = viewModel::setThemeMode,
                                    onClearAllData = viewModel::clearAllData,
                                )
                            }
                        }
                    }
                }
            }
            if (showQuickRepoSheet.value) {
                InstallToolRepoSheet(
                    isInstalling = isInstallingRepo,
                    result = repoInstallResult,
                    onDismiss = { showQuickRepoSheet.value = false },
                    onInstall = viewModel::installToolRepo,
                )
            }
        }
    }
}

@Composable
private fun DrawerToolRow(
    icon: ImageVector,
    label: String,
    badge: String,
    onClick: () -> Unit,
    testTag: String,
    badgeColor: Color? = null,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.5.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            StatusPill(
                label = badge,
                color = badgeColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SecondaryScreenShell(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("back_to_chat_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_navigate_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
    }
}
