package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.GeminiProjectEntry
import com.example.data.model.ProjectHealthStatus
import com.example.data.model.ProjectTier
import com.example.data.model.QuotaErrorCategory
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalEmerald
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectQuotaDashboardScreen(
    projects: List<GeminiProjectEntry>,
    activeProjectId: String,
    lastRefreshAtMs: Long?,
    isRefreshing: Boolean,
    onRefreshAll: () -> Unit,
    onUseProject: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onAddProject: (label: String, apiKey: String, tier: ProjectTier, rpm: Int?, rpd: Int?, tpm: Int?) -> Unit,
    onQuickAddKey: (apiKey: String) -> Unit = {},
    onBulkImportProjects: (rawList: String, tier: ProjectTier, rpm: Int?, rpd: Int?, tpm: Int?) -> Unit = { _, _, _, _, _ -> },
    onUpdateProject: (id: String, label: String, tier: ProjectTier, enabled: Boolean, rpm: Int?, rpd: Int?, tpm: Int?, newKey: String?) -> Unit,
    onRemoveProject: (String) -> Unit,
    onExportPythonMonitor: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showBulkDialog by remember { mutableStateOf(false) }
    var editingProject by remember { mutableStateOf<GeminiProjectEntry?>(null) }
    var deletingProject by remember { mutableStateOf<GeminiProjectEntry?>(null) }

    // Auto-refresh every 60 seconds strictly while dashboard is open
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            onRefreshAll()
        }
    }

    // 1-second local clock tick for live cooldown countdowns & reset timers
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val activeProject = projects.firstOrNull { it.id == activeProjectId } ?: projects.firstOrNull()
    val customKeyCount = projects.count { !it.isBuiltIn }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefreshAll,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("quota_dashboard_screen"),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionHeader(
                    title = "Quota Dashboard",
                    subtitle = "Manual switcher ($customKeyCount/500 keys) — no auto-failover, no rotation, alerts on limit.",
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = onRefreshAll,
                                enabled = !isRefreshing,
                                modifier = Modifier.testTag("refresh_quota_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh project quotas",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            OutlinedButton(
                                onClick = { showBulkDialog = true },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("bulk_import_projects_button"),
                            ) {
                                Text(
                                    text = "Bulk",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                )
                            }
                            Button(
                                onClick = { showAddDialog = true },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("add_project_button"),
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Nhập Key",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                )
                            }
                        }
                    },
                )
            }

            // Refresh timestamp bar
            item {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "last refresh: ${lastRefreshAtMs?.let { formatTime(it) } ?: "never"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        StatusPill(label = "$customKeyCount/500 keys", color = SignalEmerald)
                    }
                }
            }

            // Active project exhausted / near-limit banners
            if (activeProject != null && activeProject.isExhausted(nowMs)) {
                item {
                    QuotaAlertBanner(
                        text = "Active project exhausted — switch to another project",
                        accent = SignalCoral,
                        isError = true,
                        modifier = Modifier.testTag("quota_exhausted_banner"),
                    )
                }
            } else if (activeProject != null && activeProject.isNearLimit(nowMs)) {
                item {
                    QuotaAlertBanner(
                        text = "Active project near quota limit — consider switching.",
                        accent = SignalAmber,
                        isError = false,
                        modifier = Modifier.testTag("quota_warning_banner"),
                    )
                }
            }

            // Honest Gemini REST header note
            item {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "generativelanguage.googleapis.com does not return x-ratelimit-* quota headers. Kaiser-Hub tracks local usageMetadata (RPM/TPM/RPD) per API key and parses QuotaFailure/RetryInfo on 429 errors.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (projects.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp),
                            )
                            Text(
                                text = "Chưa có Gemini API key nào",
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Kaiser-Hub chạy 100% bằng API key trực tiếp. Nhấn \"Nhập Key\" để dán key và bắt đầu sử dụng ngay.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = { showAddDialog = true },
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Nhập Gemini API Key")
                            }
                        }
                    }
                }
            }

            // Project cards
            items(projects, key = { it.id }) { project ->
                ProjectQuotaCard(
                    project = project,
                    isActive = project.id == activeProjectId,
                    nowMs = nowMs,
                    onUseProject = { onUseProject(project.id) },
                    onToggleEnabled = { enabled -> onToggleEnabled(project.id, enabled) },
                    onEdit = { editingProject = project },
                    onDelete = { deletingProject = project },
                )
            }

            // Compliant Python monitoring automation card (read-only monitoring & manual alerts, no auto-rotation)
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
                        Text(
                            text = "Tự động hoá Python (giám sát & cảnh báo)",
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Android không nhúng trình thông dịch Python tự đổi key giữa nhiều project. Bạn có thể xuất script giám sát thật để chạy trên PC hoặc GitHub Actions: kiểm tra API key, bắt mã 429/401/403 và bắn cảnh báo Telegram để đổi thủ công.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onExportPythonMonitor,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("export_python_monitor_button"),
                        ) {
                            Text(
                                text = "Xuất gemini_project_monitor.py vào Lab Files",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            )
                        }
                    }
                }
            }

            // Security footer
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Security,
                        contentDescription = null,
                        tint = SignalEmerald,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "API keys are encrypted individually with AndroidKeyStore (AES-256-GCM) and never stored in plaintext or displayed again after saving. Only the last 4 characters are shown.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        QuickAddKeyDialog(
            onDismiss = { showAddDialog = false },
            onSaveKey = { apiKey ->
                onQuickAddKey(apiKey)
                showAddDialog = false
            },
        )
    }

    if (showBulkDialog) {
        BulkImportProjectsDialog(
            currentCount = customKeyCount,
            onDismiss = { showBulkDialog = false },
            onImport = { rawList, tier, rpm, rpd, tpm ->
                onBulkImportProjects(rawList, tier, rpm, rpd, tpm)
                showBulkDialog = false
            },
        )
    }

    editingProject?.let { target ->
        ProjectEditorDialog(
            title = "Edit Project",
            initial = target,
            onDismiss = { editingProject = null },
            onSave = { label, apiKey, tier, rpm, rpd, tpm ->
                onUpdateProject(
                    target.id,
                    label,
                    tier,
                    target.enabled,
                    rpm,
                    rpd,
                    tpm,
                    apiKey.takeIf { it.isNotBlank() },
                )
                editingProject = null
            },
        )
    }

    deletingProject?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingProject = null },
            title = { Text("Remove project?") },
            text = {
                Text("Xóa \"${target.label}\" và xóa API key đã mã hóa trong AndroidKeyStore khỏi thiết bị?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveProject(target.id)
                        deletingProject = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { deletingProject = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun QuotaAlertBanner(
    text: String,
    accent: Color,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = accent,
            )
        }
    }
}

@Composable
private fun ProjectQuotaCard(
    project: GeminiProjectEntry,
    isActive: Boolean,
    nowMs: Long,
    onUseProject: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val status = project.healthStatus(nowMs)
    val statusColor = when (status) {
        ProjectHealthStatus.HEALTHY -> SignalEmerald
        ProjectHealthStatus.NEAR_LIMIT -> SignalAmber
        ProjectHealthStatus.EXHAUSTED -> SignalCoral
        ProjectHealthStatus.ERROR -> SignalCoral
        ProjectHealthStatus.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val borderColor = when {
        isActive -> MaterialTheme.colorScheme.primary
        status == ProjectHealthStatus.EXHAUSTED -> SignalCoral.copy(alpha = 0.5f)
        status == ProjectHealthStatus.NEAR_LIMIT -> SignalAmber.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val cooldownSec = project.remainingCooldownSeconds(nowMs)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isActive) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("project_card_${project.id}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header row: label, badges, enabled toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = project.label,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusPill(label = status.badge, color = statusColor)
                        StatusPill(label = project.tier.label, color = MaterialTheme.colorScheme.primary)
                        if (isActive) {
                            StatusPill(label = "Currently active", color = SignalEmerald)
                        }
                    }
                }
                Switch(
                    checked = project.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("toggle_project_${project.id}"),
                )
            }

            // Key reference + created date
            Text(
                text = "key: ${project.maskedKeyLast4}  •  created: ${formatDate(project.createdAtMs)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Quota bars
            QuotaMeterRow(
                label = "RPM",
                used = project.rpmUsed,
                limit = project.rpmLimit,
                resetNote = "resets ${formatTime(project.nextMinuteResetAtMs)}",
            )
            QuotaMeterRow(
                label = "RPD",
                used = project.rpdUsed,
                limit = project.rpdLimit,
                resetNote = "resets ${formatUtcClock(project.nextUtcMidnightResetAtMs)} UTC",
            )
            QuotaMeterRow(
                label = "TPM",
                used = project.tpmUsed,
                limit = project.tpmLimit,
                resetNote = "rolling 60s",
            )

            // Header source disclosure
            Text(
                text = "headers: ${project.headerRateLimitInfo}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            )

            // Error & cooldown display
            if (project.lastErrorCategory != QuotaErrorCategory.NONE || cooldownSec > 0L) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SignalCoral.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, SignalCoral.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val headerText = buildString {
                            project.lastErrorCode?.let { append("HTTP $it · ") }
                            append(project.lastErrorLabel.ifBlank { "error" })
                            if (cooldownSec > 0L) append(" · cooldown ${formatCountdown(cooldownSec)}")
                        }
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = SignalCoral,
                        )
                        if (project.lastErrorDetail.isNotBlank()) {
                            Text(
                                text = project.lastErrorDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Manual controls row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isActive) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = SignalEmerald,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Currently active",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = SignalEmerald,
                        )
                    }
                } else {
                    Button(
                        onClick = onUseProject,
                        enabled = project.enabled,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("use_project_${project.id}"),
                    ) {
                        Text(
                            text = "Use this project",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        )
                    }
                }

                Row {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("edit_project_${project.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = stringResource(R.string.cd_edit_item),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (!project.isBuiltIn) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("delete_project_${project.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete_item),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuotaMeterRow(
    label: String,
    used: Int,
    limit: Int?,
    resetNote: String,
) {
    val ratio = limit?.takeIf { it > 0 }?.let { (used.toFloat() / it.toFloat()).coerceIn(0f, 1f) }
    val barColor = when {
        ratio == null -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        ratio >= 1f -> SignalCoral
        ratio > 0.8f -> SignalAmber
        else -> SignalEmerald
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$label: $used / ${limit?.toString() ?: "unknown"}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.5.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = resetNote,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LinearProgressIndicator(
            progress = { ratio ?: 0f },
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp)),
        )
    }
}

@Composable
private fun QuickAddKeyDialog(
    onDismiss: () -> Unit,
    onSaveKey: (apiKey: String) -> Unit,
) {
    var apiKey by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    val trimmed = apiKey.trim()
    val canSave = trimmed.length >= 16

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Nhập Gemini API Key",
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Chỉ cần dán API key — không cần nhập tên project, RPM, RPD hay TPM. App sẽ tự kiểm tra key, tự gắn nhãn project (nếu Google trả header, hoặc theo 4 ký tự cuối), mã hóa bằng AndroidKeyStore và dùng ngay.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Gemini API Key") },
                    placeholder = { Text("AIza...") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = stringResource(R.string.cd_toggle_key_visibility),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_api_key_input"),
                )
                Text(
                    text = "Lưu ý: API Gemini công khai không trả Project ID gốc từ API key, nên app sẽ tự đặt tên dạng Gemini ••••xxxx để dễ phân biệt.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                onClick = { onSaveKey(trimmed) },
                modifier = Modifier.testTag("quick_api_key_save_button"),
            ) { Text("Lưu & dùng ngay") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy") }
        },
    )
}

@Composable
private fun ProjectEditorDialog(
    title: String,
    initial: GeminiProjectEntry?,
    onDismiss: () -> Unit,
    onSave: (label: String, apiKey: String, tier: ProjectTier, rpm: Int?, rpd: Int?, tpm: Int?) -> Unit,
) {
    var label by remember(initial) { mutableStateOf(initial?.label.orEmpty()) }
    var apiKey by remember(initial) { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var showAdvanced by remember(initial) {
        mutableStateOf(initial?.rpmLimit != null || initial?.rpdLimit != null || initial?.tpmLimit != null)
    }
    var tier by remember(initial) { mutableStateOf(initial?.tier ?: ProjectTier.FREE_TIER) }
    var rpmText by remember(initial) { mutableStateOf(initial?.rpmLimit?.toString().orEmpty()) }
    var rpdText by remember(initial) { mutableStateOf(initial?.rpdLimit?.toString().orEmpty()) }
    var tpmText by remember(initial) { mutableStateOf(initial?.tpmLimit?.toString().orEmpty()) }

    val isAdding = initial == null
    val isBuiltIn = initial?.isBuiltIn == true
    val canSave = label.isNotBlank() && (isBuiltIn || !isAdding || apiKey.isNotBlank())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Tên hiển thị") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!isBuiltIn) {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(if (isAdding) "Gemini API Key" else "Đổi API Key (tùy chọn)") },
                        placeholder = {
                            if (!isAdding && initial != null) {
                                Text("Đang lưu: ${initial.maskedKeyLast4}")
                            }
                        },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = stringResource(R.string.cd_toggle_key_visibility),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButton(
                    onClick = { showAdvanced = !showAdvanced },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (showAdvanced) "Ẩn giới hạn nâng cao (RPM/RPD/TPM)" else "Tùy chọn nâng cao (Tier / RPM / RPD / TPM)",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    )
                }
                if (showAdvanced) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProjectTier.entries.forEach { t ->
                            FilterChip(
                                selected = tier == t,
                                onClick = { tier = t },
                                label = {
                                    Text(t.label, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily))
                                },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = rpmText,
                            onValueChange = { rpmText = it.filter(Char::isDigit) },
                            label = { Text("RPM") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = rpdText,
                            onValueChange = { rpdText = it.filter(Char::isDigit) },
                            label = { Text("RPD") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = tpmText,
                            onValueChange = { tpmText = it.filter(Char::isDigit) },
                            label = { Text("TPM") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                onClick = {
                    onSave(
                        label,
                        apiKey,
                        tier,
                        rpmText.toIntOrNull(),
                        rpdText.toIntOrNull(),
                        tpmText.toIntOrNull(),
                    )
                },
            ) { Text("Lưu") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy") }
        },
    )
}

@Composable
private fun BulkImportProjectsDialog(
    currentCount: Int,
    onDismiss: () -> Unit,
    onImport: (rawList: String, tier: ProjectTier, rpm: Int?, rpd: Int?, tpm: Int?) -> Unit,
) {
    var rawText by remember { mutableStateOf("") }
    val remaining = (500 - currentCount).coerceAtLeast(0)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nhập hàng loạt API key ($currentCount/500)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Chỉ cần dán danh sách API key, mỗi dòng 1 key (còn trống $remaining slot) — không cần nhập RPM/RPD/TPM. Có thể dùng dạng AIza... hoặc Ten|AIza... Tất cả được mã hóa bằng AndroidKeyStore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("Danh sách Gemini API key") },
                    placeholder = { Text("AIzaSy...\nAIzaSy...") },
                    minLines = 5,
                    maxLines = 10,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bulk_keys_input"),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = rawText.isNotBlank() && remaining > 0,
                onClick = {
                    onImport(
                        rawText,
                        ProjectTier.FREE_TIER,
                        null,
                        null,
                        null,
                    )
                },
                modifier = Modifier.testTag("bulk_import_confirm_button"),
            ) { Text("Nhập & Mã hóa") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy") }
        },
    )
}

private fun formatTime(epochMs: Long): String {
    val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    return sdf.format(Date(epochMs))
}

private fun formatUtcClock(epochMs: Long): String {
    val sdf = SimpleDateFormat("HH:mm", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    return sdf.format(Date(epochMs))
}

private fun formatDate(epochMs: Long): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    return sdf.format(Date(epochMs))
}

private fun formatCountdown(totalSeconds: Long): String {
    val h = totalSeconds / 3600L
    val m = (totalSeconds % 3600L) / 60L
    val s = totalSeconds % 60L
    return when {
        h > 0L -> "%dh %02dm %02ds".format(h, m, s)
        m > 0L -> "%dm %02ds".format(m, s)
        else -> "${s}s"
    }
}
