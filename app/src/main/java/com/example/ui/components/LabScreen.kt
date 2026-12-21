package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ScheduleEntity
import com.example.data.local.ScheduleLogEntity
import com.example.data.local.SubagentEntity
import com.example.data.model.RuntimeToolDescriptor
import com.example.data.model.SandboxFile
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalEmerald
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LabScreen(
    subagents: List<SubagentEntity>,
    files: List<SandboxFile>,
    openedFile: Pair<String, String>?,
    toolDescriptors: List<RuntimeToolDescriptor>,
    toolOutput: Pair<String, String>?,
    isToolRunning: Boolean,
    schedules: List<ScheduleEntity>,
    scheduleLogs: List<ScheduleLogEntity>,
    runningScheduleId: Long?,
    onSaveSubagent: (SubagentEntity) -> Unit,
    onDeleteSubagent: (String) -> Unit,
    onRefreshFiles: () -> Unit,
    onOpenFile: (String) -> Unit,
    onCloseFile: () -> Unit,
    onSaveFile: (String, String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onRunTool: (String, String) -> Unit,
    onSaveSchedule: (ScheduleEntity) -> Unit,
    onDeleteSchedule: (Long) -> Unit,
    onRunScheduleNow: (ScheduleEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Agents", "Files", "Tools", "Jobs")

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionHeader(
                    title = "Runtime Lab",
                    subtitle = "Subagents • Sandbox Workspace • ${toolDescriptors.size} Live Tools • Scheduled Jobs",
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    tabs.forEachIndexed { idx, label ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = tabs.size),
                            onClick = { selectedTab = idx },
                            selected = selectedTab == idx,
                            modifier = Modifier.testTag("lab_tab_${label.lowercase()}"),
                        ) {
                            Text(label, maxLines = 1)
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        when (selectedTab) {
            0 -> SubagentsTab(
                subagents = subagents,
                onSave = onSaveSubagent,
                onDelete = onDeleteSubagent,
            )
            1 -> WorkspaceFilesTab(
                files = files,
                openedFile = openedFile,
                onRefresh = onRefreshFiles,
                onOpen = onOpenFile,
                onClose = onCloseFile,
                onSave = onSaveFile,
                onDelete = onDeleteFile,
            )
            2 -> ToolSandboxTab(
                descriptors = toolDescriptors,
                output = toolOutput,
                isRunning = isToolRunning,
                onRun = onRunTool,
            )
            3 -> SchedulesTab(
                schedules = schedules,
                logs = scheduleLogs,
                subagents = subagents,
                runningScheduleId = runningScheduleId,
                onSave = onSaveSchedule,
                onDelete = onDeleteSchedule,
                onRunNow = onRunScheduleNow,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubagentsTab(
    subagents: List<SubagentEntity>,
    onSave: (SubagentEntity) -> Unit,
    onDelete: (String) -> Unit,
) {
    var editing by remember { mutableStateOf<SubagentEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Agent Teams (${subagents.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
                OutlinedButton(
                    onClick = {
                        editing = SubagentEntity(
                            id = "agent_${System.currentTimeMillis() % 10000}",
                            name = "",
                            roleTitle = "Custom Specialist",
                            description = "",
                            systemPrompt = "",
                            preferredTools = "memory_search,workspace_write_file",
                            isBuiltIn = false,
                            colorKey = "cyan",
                        )
                    },
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Thêm")
                }
            }
        }
        items(subagents, key = { it.id }) { sub ->
            val accent = when (sub.colorKey) {
                "cyan" -> MaterialTheme.colorScheme.secondary
                "violet" -> MaterialTheme.colorScheme.tertiary
                "amber" -> SignalAmber
                "emerald" -> SignalEmerald
                else -> MaterialTheme.colorScheme.primary
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { editing = sub },
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = accent.copy(alpha = 0.16f),
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.SmartToy, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sub.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${sub.id} • ${sub.roleTitle}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = accent,
                            )
                        }
                        IconButton(onClick = { editing = sub }) {
                            Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.cd_edit_item), modifier = Modifier.size(18.dp))
                        }
                        if (!sub.isBuiltIn) {
                            IconButton(onClick = { onDelete(sub.id) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.cd_delete_item), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Text(sub.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "Tools: ${sub.preferredTools}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    val draft = editing
    if (draft != null) {
        var name by remember(draft.id) { mutableStateOf(draft.name) }
        var role by remember(draft.id) { mutableStateOf(draft.roleTitle) }
        var desc by remember(draft.id) { mutableStateOf(draft.description) }
        var prompt by remember(draft.id) { mutableStateOf(draft.systemPrompt) }
        var tools by remember(draft.id) { mutableStateOf(draft.preferredTools) }
        ModalBottomSheet(
            onDismissRequest = { editing = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SectionHeader(title = "Subagent Config (${draft.id})")
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = role, onValueChange = { role = it }, label = { Text("Vai trò") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Mô tả") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = tools, onValueChange = { tools = it }, label = { Text("Preferred Tools") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = prompt, onValueChange = { prompt = it }, label = { Text("System Prompt") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = {
                        onSave(draft.copy(name = name.ifBlank { draft.id }, roleTitle = role, description = desc, systemPrompt = prompt, preferredTools = tools))
                        editing = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Lưu Subagent")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkspaceFilesTab(
    files: List<SandboxFile>,
    openedFile: Pair<String, String>?,
    onRefresh: () -> Unit,
    onOpen: (String) -> Unit,
    onClose: () -> Unit,
    onSave: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var creatingFile by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("dsh_workspace/", style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                    Text("Sandbox riêng của app (không cần quyền bộ nhớ)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Refresh files")
                }
                Button(onClick = { creatingFile = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("File mới")
                }
            }
        }
        items(files, key = { it.name }) { file ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(file.name) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(file.name, style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${formatBytes(file.sizeBytes)} • ${formatTime(file.lastModified)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onDelete(file.name) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.cd_delete_item), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    if (creatingFile) {
        var name by remember { mutableStateOf("note.md") }
        var body by remember { mutableStateOf("# Ghi chú mới\n") }
        ModalBottomSheet(onDismissRequest = { creatingFile = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SectionHeader(title = "Tạo file trong dsh_workspace/")
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên file") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Nội dung") }, minLines = 6, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = {
                        onSave(name, body)
                        creatingFile = false
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Lưu file")
                }
            }
        }
    }

    if (openedFile != null) {
        var editedContent by remember(openedFile.first) { mutableStateOf(openedFile.second) }
        ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SectionHeader(title = openedFile.first, subtitle = "Sửa trực tiếp và lưu lại trên thiết bị")
                OutlinedTextField(
                    value = editedContent,
                    onValueChange = { editedContent = it },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    minLines = 8,
                    maxLines = 16,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) { Text("Đóng") }
                    Button(
                        onClick = {
                            onSave(openedFile.first, editedContent)
                            onClose()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Lưu thay đổi") }
                }
            }
        }
    }
}

@Composable
private fun ToolSandboxTab(
    descriptors: List<RuntimeToolDescriptor>,
    output: Pair<String, String>?,
    isRunning: Boolean,
    onRun: (String, String) -> Unit,
) {
    var selectedTool by remember { mutableStateOf(descriptors.first()) }
    var argsJson by remember(selectedTool.name) { mutableStateOf(selectedTool.sampleArgsJson) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Chọn Runtime Tool để chạy thử trực tiếp trên máy",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            descriptors.forEach { tool ->
                FilterChip(
                    selected = selectedTool.name == tool.name,
                    onClick = { selectedTool = tool },
                    label = { Text(tool.name, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Column {
                        Text(selectedTool.name, style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                        Text(selectedTool.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                }
                Text(selectedTool.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = argsJson,
                    onValueChange = { argsJson = it },
                    label = { Text("Arguments JSON") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tool_args_input"),
                )
                Button(
                    onClick = { onRun(selectedTool.name, argsJson) },
                    enabled = !isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("run_sandbox_tool_button"),
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("Đang thực thi...")
                    } else {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Execute Tool")
                    }
                }
            }
        }

        if (output != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(label = "OUTPUT • ${output.first}", color = SignalEmerald)
                CodeBlockText(code = output.second)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SchedulesTab(
    schedules: List<ScheduleEntity>,
    logs: List<ScheduleLogEntity>,
    subagents: List<SubagentEntity>,
    runningScheduleId: Long?,
    onSave: (ScheduleEntity) -> Unit,
    onDelete: (Long) -> Unit,
    onRunNow: (ScheduleEntity) -> Unit,
) {
    var showCreate by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tác vụ tự động (${schedules.size})", style = MaterialTheme.typography.titleMedium)
                    Text("Nhấn Run Now để chạy trực tiếp trong app", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = { showCreate = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tạo Job")
                }
            }
        }

        if (schedules.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(34.dp))
                        Text("Chưa có tác vụ nào", style = MaterialTheme.typography.titleSmall)
                        Text("Tạo job tự động (hoặc yêu cầu Agent dùng tool schedule_create) để lưu báo cáo định kỳ.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        items(schedules, key = { it.id }) { sch ->
            val isRunning = runningScheduleId == sch.id
            val statusColor = when (sch.lastStatus) {
                "Success" -> SignalEmerald
                "Error" -> SignalCoral
                "Running" -> SignalAmber
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sch.name, style = MaterialTheme.typography.titleSmall)
                            Text("${sch.intervalLabel} • ${sch.subagentId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                        StatusPill(label = sch.lastStatus, color = statusColor)
                    }
                    Text(sch.prompt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = { onRunNow(sch) },
                            enabled = runningScheduleId == null,
                        ) {
                            if (isRunning) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            } else {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (isRunning) "Đang chạy..." else "Run Now")
                        }
                        IconButton(onClick = { onDelete(sch.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.cd_delete_item), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        if (logs.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Text("Lịch sử thực thi (${logs.size})", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(logs.take(10), key = { it.id }) { log ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StatusPill(
                                label = "${log.status} • ${log.latencyMs}ms",
                                color = if (log.status == "Success") SignalEmerald else SignalCoral,
                            )
                            Text(formatTime(log.executedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(log.outputPreview, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var prompt by remember { mutableStateOf("/files") }
        var interval by remember { mutableStateOf("Manual") }
        var subagentId by remember { mutableStateOf(subagents.firstOrNull()?.id ?: "automation") }
        ModalBottomSheet(onDismissRequest = { showCreate = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SectionHeader(title = "Tạo Scheduled Routine mới")
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên tác vụ") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = prompt, onValueChange = { prompt = it }, label = { Text("Prompt hoặc lệnh local (/files, /skills...)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Manual", "Hourly", "Daily", "Weekly").forEach { iv ->
                        FilterChip(selected = interval == iv, onClick = { interval = iv }, label = { Text(iv) })
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    subagents.forEach { s ->
                        FilterChip(selected = subagentId == s.id, onClick = { subagentId = s.id }, label = { Text(s.name) })
                    }
                }
                Button(
                    onClick = {
                        onSave(ScheduleEntity(name = name.ifBlank { "Routine" }, prompt = prompt, intervalLabel = interval, subagentId = subagentId))
                        showCreate = false
                    },
                    enabled = name.isNotBlank() && prompt.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Lưu tác vụ")
                }
            }
        }
    }
}

private fun formatTime(epochMs: Long): String {
    return SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(epochMs))
}
