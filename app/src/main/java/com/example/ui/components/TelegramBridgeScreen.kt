package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.ProjectQuotaRegistry
import com.example.data.model.BridgeActionResult
import com.example.data.model.DEFAULT_HEAVY_RUNTIMES
import com.example.data.model.DEFAULT_KAISER_SYSTEM_PROMPT
import com.example.data.model.GeminiProjectEntry
import com.example.data.model.LocalBotStatus
import com.example.data.model.ProviderPreset
import com.example.data.model.ReasoningEffort
import com.example.data.model.TelegramBridgeConfig
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalEmerald
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TelegramBridgeScreen(
    bridgeConfig: TelegramBridgeConfig,
    localBotStatus: LocalBotStatus,
    isBusy: Boolean,
    actionResult: BridgeActionResult?,
    activeProject: GeminiProjectEntry?,
    customKeyCount: Int,
    toolCount: Int,
    enabledSkillsCount: Int,
    subagentsCount: Int,
    reasoningEffort: ReasoningEffort,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    autoFailover503: Boolean = true,
    fallbackModel503: String = ProviderPreset.GEMINI.defaultFallbackModel,
    onFallback503Change: (enabled: Boolean, model: String) -> Unit = { _, _ -> },
    onOpenDrawer: () -> Unit,
    onOpenQuotaDashboard: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenLab: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenRepoInstaller: () -> Unit = {},
    onSaveConfig: (TelegramBridgeConfig) -> Unit,
    onVerifyBotToken: (TelegramBridgeConfig) -> Unit,
    onStartLocalBot: (TelegramBridgeConfig, Boolean) -> Unit,
    onStopLocalBot: () -> Unit,
    onClearLocalBotLogs: () -> Unit,
    onCheckRenderHealth: (TelegramBridgeConfig) -> Unit,
    onRegisterWebhook: (TelegramBridgeConfig) -> Unit,
    onCheckSkillManifest: (TelegramBridgeConfig) -> Unit,
    onDispatchHeavyRuntime: (TelegramBridgeConfig, String, String) -> Unit,
    onExportStarterTemplates: (TelegramBridgeConfig) -> Unit,
    onOpenLabFiles: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var draft by remember(bridgeConfig) { mutableStateOf(bridgeConfig) }
    var showSecrets by remember { mutableStateOf(false) }
    var showCloudAdvanced by remember { mutableStateOf(false) }
    var selectedRuntime by remember(bridgeConfig.defaultHeavyRuntime) {
        mutableStateOf(
            bridgeConfig.defaultHeavyRuntime.takeIf { it in DEFAULT_HEAVY_RUNTIMES }
                ?: DEFAULT_HEAVY_RUNTIMES.first()
        )
    }
    var testPayload by remember { mutableStateOf("""{"task":"ping"}""") }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onStartLocalBot(draft, granted)
    }

    val startBotClick: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPerm) {
                onStartLocalBot(draft, true)
            } else {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            onStartLocalBot(draft, true)
        }
    }

    val statusColor = when {
        localBotStatus.isRunning -> SignalEmerald
        !localBotStatus.lastError.isNullOrBlank() -> SignalCoral
        draft.hasBotToken -> SignalAmber
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val quotaColor = when {
        activeProject?.isExhausted() == true -> SignalCoral
        activeProject?.isNearLimit() == true -> SignalAmber
        else -> SignalEmerald
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Primary Home Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onOpenDrawer,
                modifier = Modifier.testTag("open_drawer_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Menu,
                    contentDescription = "Mở menu điều hướng",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = Color.Black,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_kaiser_logo),
                    contentDescription = "Kaiser-Hub Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp)),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Kaiser-Hub",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "100% Direct API · $toolCount tools · $subagentsCount agents",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusPill(
                label = if (localBotStatus.isRunning) "online" else "offline",
                color = statusColor,
            )
            Spacer(Modifier.width(12.dp))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Royal Obsidian & Neon Violet Hero Card matching the Kaiser-Hub logo
            item {
                val primaryGlow = MaterialTheme.colorScheme.primary
                val goldAccent = MaterialTheme.colorScheme.tertiary
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, primaryGlow.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        primaryGlow.copy(alpha = 0.30f),
                                        MaterialTheme.colorScheme.surfaceContainer,
                                        MaterialTheme.colorScheme.background,
                                    ),
                                    radius = 700f,
                                )
                            )
                            .padding(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.Black,
                                border = BorderStroke(1.5.dp, primaryGlow.copy(alpha = 0.8f)),
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_kaiser_logo),
                                    contentDescription = "Kaiser-Hub emblem",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(RoundedCornerShape(14.dp)),
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "KAISER-HUB",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (activeProject != null) {
                                        "API đang dùng: ${activeProject.label}"
                                    } else {
                                        "Chưa chọn API key — nhấn Nhập Key để bắt đầu"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (activeProject != null) MaterialTheme.colorScheme.onSurfaceVariant else goldAccent,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusPill(label = "100% API", color = primaryGlow)
                                    StatusPill(
                                        label = if (autoFailover503) "Vòng 503 ON" else "Vòng 503 OFF",
                                        color = if (autoFailover503) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick Status Strip (Quota 500 keys, Runtime Tools/Skills, Local Chat)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickMetricCard(
                        icon = Icons.Outlined.Dashboard,
                        label = "API Keys",
                        value = "$customKeyCount/${ProjectQuotaRegistry.MAX_PROJECTS}",
                        accent = quotaColor,
                        onClick = onOpenQuotaDashboard,
                        testTag = "hub_quick_quota",
                        modifier = Modifier.weight(1f),
                    )
                    QuickMetricCard(
                        icon = Icons.Outlined.Science,
                        label = "Runtime",
                        value = "$toolCount tools",
                        accent = MaterialTheme.colorScheme.primary,
                        onClick = onOpenLab,
                        testTag = "hub_quick_lab",
                        modifier = Modifier.weight(1f),
                    )
                    QuickMetricCard(
                        icon = Icons.Outlined.ChatBubbleOutline,
                        label = "Chat",
                        value = "Mở",
                        accent = MaterialTheme.colorScheme.tertiary,
                        onClick = onOpenChat,
                        testTag = "hub_quick_chat",
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Secondary compact strip for active project & skills
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(1.4f)
                            .heightIn(min = 48.dp)
                            .clickable(onClick = onOpenQuotaDashboard)
                            .testTag("hub_active_project_card"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(quotaColor)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Project đang dùng (đổi thủ công)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = activeProject?.label ?: "Built-in Gemini",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(0.9f)
                            .heightIn(min = 48.dp)
                            .clickable(onClick = onOpenSkills)
                            .testTag("hub_skills_card"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Extension,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Column {
                                Text(
                                    text = "Skills",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "$enabledSkillsCount bật",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            // Quick action: Install Tool Repo from GitHub
            item {
                OutlinedButton(
                    onClick = onOpenRepoInstaller,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("hub_install_repo_button"),
                ) {
                    Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Cài Repo Công Cụ từ GitHub (Skill / Manifest / Workflow)",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Primary On-Device Bot Status & Toggle Card
            item {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        if (localBotStatus.isRunning) SignalEmerald.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(statusColor)
                                )
                                Text(
                                    text = localBotStatus.botUsername.ifBlank { draft.botUsername }
                                        .takeIf { it.isNotBlank() }?.let { "@$it" } ?: "Telegram Bot trên máy",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            StatusPill(
                                label = if (localBotStatus.isRunning) "running" else "stopped",
                                color = statusColor,
                            )
                        }

                        Text(
                            text = "${localBotStatus.statusText} • ${localBotStatus.messagesHandled} tin đã xử lý • Foreground Service",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        if (!localBotStatus.lastError.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SignalCoral.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, SignalCoral.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = localBotStatus.lastError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SignalCoral,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }

                        if (localBotStatus.isRunning) {
                            Button(
                                onClick = onStopLocalBot,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SignalCoral,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("local_bot_toggle_button"),
                            ) {
                                Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Dừng Bot trên máy",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                )
                            }
                        } else {
                            Button(
                                onClick = startBotClick,
                                enabled = draft.hasBotToken,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("local_bot_toggle_button"),
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Bật Bot trên máy (Chạy nền)",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                )
                            }
                        }

                        Text(
                            text = "Bot tiếp tục chạy nền khi thoát app nhờ Foreground Service (START_STICKY). Lưu ý: nếu Android Force-Stop, hết pin hoặc OEM tắt tiến trình mạnh tay, bot sẽ dừng — muốn chạy 24/7 độc lập máy cần server ngoài ở mục Nâng cao.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Real-time live actions executed by Kaiser (never simulated)
            if (localBotStatus.activeSteps.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("live_actions_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "Đang thực thi thực tế (real-time)",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            localBotStatus.activeSteps.forEach { step ->
                                Text(
                                    text = step,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            // Global Reasoning Effort Selector
            item {
                BridgeCard(
                    title = "Mức suy luận chung (Telegram & Chat)",
                    subtitle = reasoningEffort.description,
                    badge = reasoningEffort.id,
                    badgeColor = MaterialTheme.colorScheme.primary,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ReasoningEffort.entries.forEach { level ->
                            FilterChip(
                                selected = reasoningEffort == level,
                                onClick = { onReasoningEffortChange(level) },
                                shape = RoundedCornerShape(8.dp),
                                leadingIcon = if (reasoningEffort == level) {
                                    { Icon(Icons.Outlined.Psychology, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                label = {
                                    Text(
                                        text = level.label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("reasoning_chip_${level.id}"),
                            )
                        }
                    }
                }
            }

            // 503/504 Same-Project Model Fallback Card
            item {
                BridgeCard(
                    title = "Dự phòng model khi lỗi 503/504",
                    subtitle = "Chỉ đổi model trong cùng 1 project khi quá tải — không xoay vòng API key khi 429.",
                    badge = if (autoFailover503 && fallbackModel503.isNotBlank()) "on" else "off",
                    badgeColor = if (autoFailover503 && fallbackModel503.isNotBlank()) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val ringPreview = if (autoFailover503) {
                                val previewChain = com.example.data.model.HarnessConfig(
                                    geminiFallbackModel = fallbackModel503,
                                    autoFailover = true,
                                ).activeFallbackChain
                                (listOf(ProviderPreset.GEMINI.defaultModel) + previewChain).joinToString(" → ") {
                                    it.removePrefix("gemini-4-").removePrefix("gemini-")
                                }
                            } else {
                                "Chỉ dùng ${ProviderPreset.GEMINI.defaultModel}"
                            }
                            Text(
                                text = "Vòng 503: $ringPreview",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Switch(
                            checked = autoFailover503,
                            onCheckedChange = { onFallback503Change(it, fallbackModel503) },
                            modifier = Modifier.testTag("hub_fallback_503_switch"),
                        )
                    }
                    if (autoFailover503) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ProviderPreset.GEMINI.quickFallbackModels.forEach { m ->
                                FilterChip(
                                    selected = fallbackModel503 == m,
                                    onClick = { onFallback503Change(true, m) },
                                    shape = RoundedCornerShape(8.dp),
                                    label = {
                                        Text(
                                            text = m,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        )
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("hub_fallback_chip_$m"),
                                )
                            }
                        }
                    }
                }
            }

            // Live action feedback banner
            if (actionResult != null) {
                item {
                    val color = if (actionResult.success) SignalEmerald else SignalCoral
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = color.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (actionResult.success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = color,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${actionResult.title} ${if (actionResult.statusCode > 0) "(HTTP ${actionResult.statusCode})" else ""}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = color,
                                )
                                Text(
                                    text = actionResult.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = color,
                                )
                            }
                        }
                    }
                }
            }

            // On-Device Bot Configuration Card
            item {
                BridgeCard(
                    title = "Cấu hình Bot & Auto-Runtime",
                    subtitle = "Dán Bot Token từ @BotFather, không cần chọn chế độ chuyên biệt.",
                    badge = if (draft.hasBotToken) "ready" else "needed",
                    badgeColor = if (draft.hasBotToken) SignalEmerald else SignalAmber,
                ) {
                    OutlinedTextField(
                        value = draft.telegramBotToken,
                        onValueChange = { draft = draft.copy(telegramBotToken = it) },
                        label = { Text("Telegram Bot Token (@BotFather)") },
                        visualTransformation = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showSecrets = !showSecrets }) {
                                Icon(
                                    imageVector = if (showSecrets) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = stringResource(R.string.cd_toggle_key_visibility),
                                )
                            }
                        },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bridge_bot_token_input"),
                    )

                    OutlinedTextField(
                        value = draft.allowedChatId,
                        onValueChange = { draft = draft.copy(allowedChatId = it) },
                        label = { Text("Whitelist Chat ID (phân cách dấu phẩy)") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("local_bot_chat_id_input"),
                    )

                    if (localBotStatus.lastChatId.isNotBlank() && draft.allowedChatId.isBlank()) {
                        OutlinedButton(
                            onClick = {
                                val updated = draft.copy(allowedChatId = localBotStatus.lastChatId)
                                draft = updated
                                onSaveConfig(updated)
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Khóa bot cho riêng Chat ID ${localBotStatus.lastChatId}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Tự động dùng $toolCount Runtime Tools & Skills", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Mọi yêu cầu (trừ chào hỏi ngắn) tự mở toàn bộ tool, memory, subagent và xuất workflow CI/CD.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = draft.localBotUseRuntime,
                            onCheckedChange = { draft = draft.copy(localBotUseRuntime = it) },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column {
                                Text("Cảnh báo quota (đổi key thủ công)", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Thông báo khi project đang dùng ≥80% hoặc chạm 100%/429. Không tự xoay vòng key.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = draft.notifyOnQuotaAlert,
                            onCheckedChange = { draft = draft.copy(notifyOnQuotaAlert = it) },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onVerifyBotToken(draft) },
                            enabled = !isBusy && draft.hasBotToken,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("local_bot_verify_button"),
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Kiểm tra Bot", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                        }
                        Button(
                            onClick = { onSaveConfig(draft) },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("bridge_save_config_button"),
                        ) {
                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Lưu", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                        }
                    }
                }
            }

            // System Prompt Editor Card
            item {
                BridgeCard(
                    title = "System Prompt (áp dụng mọi lượt AI)",
                    subtitle = "Chỉ dẫn vai trò kỹ thuật cho cả Telegram Bot và Chat trên máy.",
                    badge = "active",
                    badgeColor = MaterialTheme.colorScheme.primary,
                ) {
                    OutlinedTextField(
                        value = draft.systemPrompt,
                        onValueChange = { draft = draft.copy(systemPrompt = it) },
                        label = { Text("System Prompt tùy chỉnh") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        minLines = 4,
                        maxLines = 10,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("system_prompt_input"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { draft = draft.copy(systemPrompt = DEFAULT_KAISER_SYSTEM_PROMPT) },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("system_prompt_reset_button"),
                        ) {
                            Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Mặc định", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                        }
                        Button(
                            onClick = { onSaveConfig(draft) },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("system_prompt_save_button"),
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Lưu Prompt", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                        }
                    }
                    Text(
                        text = "Lưu ý: Build APK, thư viện NDK .so (arm64-v8a / armeabi-v7a), Python CI và FFmpeg được xuất thành workflow GitHub Actions thật để chạy trên ubuntu-latest thay vì giả lập trình biên dịch trên điện thoại.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Live Terminal Activity Log
            item {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "activity log",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (localBotStatus.recentLogs.isNotEmpty()) {
                                TextButton(onClick = onClearLocalBotLogs) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Xóa log", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily))
                                }
                            }
                        }

                        if (localBotStatus.recentLogs.isEmpty()) {
                            Text(
                                text = "Chưa có tin nhắn nào. Bật bot rồi nhắn /start hoặc /install <github-url> từ Telegram.",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                localBotStatus.recentLogs.forEach { log ->
                                    val modeColor = when {
                                        log.isError -> SignalCoral
                                        log.mode == "runtime" -> MaterialTheme.colorScheme.primary
                                        log.mode == "slash" -> SignalAmber
                                        else -> SignalEmerald
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = fmt.format(Date(log.timestampMs)),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 10.sp,
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = log.mode,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                color = modeColor,
                                            )
                                            Text(
                                                text = "#${log.chatId} · ${log.preview}",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 11.sp,
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (log.latencyMs > 0) {
                                                Text(
                                                    text = "${log.latencyMs}ms",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontSize = 10.sp,
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Collapsible Optional Cloud Mode (Render Free + GitHub Actions)
            item {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { showCloudAdvanced = !showCloudAdvanced }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Nâng cao: Render Free & GitHub Actions",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Chạy bot 24/7 bằng server ngoài và dispatch build APK / NDK .so / Python.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = if (showCloudAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        AnimatedVisibility(visible = showCloudAdvanced) {
                            Column(
                                modifier = Modifier.padding(top = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                OutlinedTextField(
                                    value = draft.renderBaseUrl,
                                    onValueChange = { draft = draft.copy(renderBaseUrl = it) },
                                    label = { Text("Render Base URL (https://...)") },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("bridge_render_url_input"),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedTextField(
                                        value = draft.webhookSecret,
                                        onValueChange = { draft = draft.copy(webhookSecret = it) },
                                        label = { Text("Webhook Secret") },
                                        visualTransformation = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation(),
                                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedTextField(
                                        value = draft.cronSecret,
                                        onValueChange = { draft = draft.copy(cronSecret = it) },
                                        label = { Text("Cron Secret") },
                                        visualTransformation = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation(),
                                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { onCheckRenderHealth(draft) },
                                        enabled = !isBusy,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Outlined.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Test /health", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                                    }
                                    Button(
                                        onClick = { onRegisterWebhook(draft) },
                                        enabled = !isBusy,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Set Webhook", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                                    }
                                }
                                OutlinedTextField(
                                    value = draft.skillManifestUrl,
                                    onValueChange = { draft = draft.copy(skillManifestUrl = it) },
                                    label = { Text("Skill Manifest URL (/tmp)") },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedButton(
                                    onClick = { onCheckSkillManifest(draft) },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Outlined.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Kiểm tra Manifest", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                                }
                                OutlinedTextField(
                                    value = draft.githubRepo,
                                    onValueChange = { draft = draft.copy(githubRepo = it) },
                                    label = { Text("GitHub Repo (owner/repo)") },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedTextField(
                                        value = draft.githubWorkflow,
                                        onValueChange = { draft = draft.copy(githubWorkflow = it) },
                                        label = { Text("Workflow") },
                                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        singleLine = true,
                                        modifier = Modifier.weight(1.4f),
                                    )
                                    OutlinedTextField(
                                        value = draft.githubBranch,
                                        onValueChange = { draft = draft.copy(githubBranch = it) },
                                        label = { Text("Branch") },
                                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        singleLine = true,
                                        modifier = Modifier.weight(0.9f),
                                    )
                                }
                                OutlinedTextField(
                                    value = draft.githubDispatchToken,
                                    onValueChange = { draft = draft.copy(githubDispatchToken = it) },
                                    label = { Text("GitHub Token (Actions: write)") },
                                    visualTransformation = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation(),
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    DEFAULT_HEAVY_RUNTIMES.forEach { rt ->
                                        FilterChip(
                                            selected = selectedRuntime == rt,
                                            onClick = {
                                                selectedRuntime = rt
                                                draft = draft.copy(defaultHeavyRuntime = rt)
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            label = {
                                                Text(rt, style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            ),
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = testPayload,
                                    onValueChange = { testPayload = it },
                                    label = { Text("Payload test (JSON ngắn)") },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Button(
                                    onClick = { onDispatchHeavyRuntime(draft, selectedRuntime, testPayload) },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Trigger Heavy Job ($selectedRuntime)", style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily))
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { onExportStarterTemplates(draft) },
                                        enabled = !isBusy,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Xuất file mẫu", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                                    }
                                    OutlinedButton(
                                        onClick = onOpenLabFiles,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Lab Files", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Security note
            item {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Bot Token lưu cục bộ trong DataStore. Toàn bộ Gemini API Key (tối đa 500) được mã hóa bằng Android Keystore và chỉ chuyển đổi thủ công.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun QuickMetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BridgeCard(
    title: String,
    subtitle: String,
    badge: String,
    badgeColor: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(label = badge, color = badgeColor)
            }
            content()
        }
    }
}
