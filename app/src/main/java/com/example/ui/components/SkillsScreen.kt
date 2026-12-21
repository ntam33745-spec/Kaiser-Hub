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
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import com.example.R
import com.example.data.local.SkillEntity
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalEmerald

private val SKILL_CATEGORIES = listOf("All", "GitHub", "Core", "Coding", "Research", "Automation", "Data", "Writing")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillsScreen(
    skills: List<SkillEntity>,
    onToggleSkill: (String, Boolean) -> Unit,
    onSaveSkill: (SkillEntity) -> Unit,
    onDeleteSkill: (String) -> Unit,
    isInstallingRepo: Boolean = false,
    repoInstallResult: Pair<Boolean, String>? = null,
    onInstallToolRepo: (repoUrl: String, customName: String, customNotes: String) -> Unit = { _, _, _ -> },
    onClearRepoInstallResult: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var editingSkill by remember { mutableStateOf<SkillEntity?>(null) }
    var isCreating by remember { mutableStateOf(false) }
    var showInstallRepoSheet by remember { mutableStateOf(false) }

    val filtered = remember(skills, searchQuery, selectedCategory) {
        skills.filter { sk ->
            val catOk = selectedCategory == "All" || sk.category.equals(selectedCategory, ignoreCase = true)
            val q = searchQuery.trim().lowercase()
            val qOk = q.isEmpty() ||
                sk.name.lowercase().contains(q) ||
                sk.slug.lowercase().contains(q) ||
                sk.description.lowercase().contains(q) ||
                sk.triggerKeywords.lowercase().contains(q)
            catOk && qOk
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SectionHeader(
                        title = "Runtime Skills & Tool Repos",
                        subtitle = "${skills.count { it.isEnabled }} / ${skills.size} skills đang hoạt động (${skills.count { it.category.equals("GitHub", true) }} repo GitHub)",
                        trailing = {
                            OutlinedButton(
                                onClick = {
                                    onClearRepoInstallResult()
                                    showInstallRepoSheet = true
                                },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("install_repo_button"),
                            ) {
                                Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "Cài Repo",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                )
                            }
                        },
                    )
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Tìm skill, slug hoặc từ khóa kích hoạt...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("skills_search_input"),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SKILL_CATEGORIES.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat) },
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(filtered, key = { it.slug }) { skill ->
                    val sourceRepoUrl = remember(skill.systemPrompt) {
                        Regex("Source:\\s*(https://github\\.com/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)")
                            .find(skill.systemPrompt)?.groupValues?.getOrNull(1)
                    }
                    SkillCard(
                        skill = skill,
                        onToggle = { enabled -> onToggleSkill(skill.slug, enabled) },
                        onEdit = {
                            isCreating = false
                            editingSkill = skill
                        },
                        onRefreshRepo = if (sourceRepoUrl != null) {
                            { onInstallToolRepo(sourceRepoUrl, skill.name, "") }
                        } else null,
                        onDelete = if (!skill.isBuiltIn) {
                            { onDeleteSkill(skill.slug) }
                        } else null,
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = {
                isCreating = true
                editingSkill = SkillEntity(
                    slug = "custom-${System.currentTimeMillis() % 10000}",
                    name = "",
                    description = "",
                    category = "Automation",
                    triggerKeywords = "",
                    systemPrompt = "",
                    boundTools = "memory_search,workspace_write_file",
                    isEnabled = true,
                    isBuiltIn = false,
                )
            },
            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
            text = { Text("Creator Mode") },
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("create_skill_fab"),
        )
    }

    val draftTarget = editingSkill
    if (draftTarget != null) {
        SkillEditorSheet(
            initial = draftTarget,
            isNew = isCreating,
            onDismiss = { editingSkill = null },
            onSave = { updated ->
                onSaveSkill(updated)
                editingSkill = null
            },
        )
    }

    if (showInstallRepoSheet) {
        InstallToolRepoSheet(
            isInstalling = isInstallingRepo,
            result = repoInstallResult,
            onDismiss = { showInstallRepoSheet = false },
            onInstall = { url, name, notes ->
                onInstallToolRepo(url, name, notes)
            },
        )
    }
}

@Composable
private fun SkillCard(
    skill: SkillEntity,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onRefreshRepo: (() -> Unit)? = null,
    onDelete: (() -> Unit)?,
) {
    val toolCount = skill.boundTools.split(",").count { it.isNotBlank() }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (skill.isEnabled) MaterialTheme.colorScheme.secondary.copy(alpha = 0.38f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEdit() },
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (skill.isEnabled) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Extension,
                            contentDescription = null,
                            tint = if (skill.isEnabled) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = skill.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${skill.slug} • ${skill.category}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                Switch(
                    checked = skill.isEnabled,
                    onCheckedChange = onToggle,
                )
            }

            Text(
                text = skill.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusPill(
                        label = "$toolCount tools",
                        color = MaterialTheme.colorScheme.primary,
                    )
                    StatusPill(
                        label = when {
                            skill.category.equals("GitHub", true) -> "GitHub"
                            skill.isBuiltIn -> "Built-in"
                            else -> "Custom"
                        },
                        color = when {
                            skill.category.equals("GitHub", true) -> MaterialTheme.colorScheme.primary
                            skill.isBuiltIn -> SignalEmerald
                            else -> MaterialTheme.colorScheme.tertiary
                        },
                    )
                }
                Row {
                    if (onRefreshRepo != null) {
                        IconButton(onClick = onRefreshRepo) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Cập nhật lại repo từ GitHub",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = stringResource(R.string.cd_edit_item),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (onDelete != null) {
                        IconButton(onClick = onDelete) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkillEditorSheet(
    initial: SkillEntity,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (SkillEntity) -> Unit,
) {
    var slug by remember { mutableStateOf(initial.slug) }
    var name by remember { mutableStateOf(initial.name) }
    var description by remember { mutableStateOf(initial.description) }
    var category by remember { mutableStateOf(initial.category) }
    var keywords by remember { mutableStateOf(initial.triggerKeywords) }
    var systemPrompt by remember { mutableStateOf(initial.systemPrompt) }
    var boundTools by remember { mutableStateOf(initial.boundTools) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            SectionHeader(
                title = if (isNew) "Creator Mode • New Skill" else "Chỉnh sửa Skill",
                subtitle = "Hướng dẫn được tải động khi Agent gọi skill_load hoặc khi bạn ghim vào phiên chat.",
            )
            OutlinedTextField(
                value = slug,
                onValueChange = { if (isNew) slug = it.lowercase().replace(Regex("[^a-z0-9-]"), "-") },
                enabled = isNew,
                label = { Text("Slug ID (vd: seo-auditor)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Tên Skill") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Mô tả ngắn") },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SKILL_CATEGORIES.drop(1).forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat) },
                    )
                }
            }
            OutlinedTextField(
                value = keywords,
                onValueChange = { keywords = it },
                label = { Text("Từ khóa kích hoạt (cách nhau dấu phẩy)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = boundTools,
                onValueChange = { boundTools = it },
                label = { Text("Bound Tools (vd: http_fetch,memory_store)") },
                leadingIcon = { Icon(Icons.Outlined.Build, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = systemPrompt,
                onValueChange = { systemPrompt = it },
                label = { Text("System Prompt / Quy trình thực thi") },
                minLines = 5,
                maxLines = 10,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Hủy")
                }
                Button(
                    onClick = {
                        onSave(
                            initial.copy(
                                slug = slug.ifBlank { "custom-skill" },
                                name = name.ifBlank { slug },
                                description = description.ifBlank { "Custom DSH Runtime Skill" },
                                category = category,
                                triggerKeywords = keywords,
                                boundTools = boundTools,
                                systemPrompt = systemPrompt.ifBlank { "Follow user instructions carefully using local runtime tools." },
                            )
                        )
                    },
                    enabled = name.isNotBlank() && slug.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Lưu Skill")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InstallToolRepoSheet(
    isInstalling: Boolean,
    result: Pair<Boolean, String>?,
    onDismiss: () -> Unit,
    onInstall: (repoUrl: String, customName: String, customNotes: String) -> Unit,
) {
    var repoUrl by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }
    var customNotes by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            SectionHeader(
                title = "Cài Repo Công Cụ (GitHub)",
                subtitle = "Tự lấy metadata, SKILL.md / README.md, manifest JSON và workflow YAML vào app.",
            )
            OutlinedTextField(
                value = repoUrl,
                onValueChange = { repoUrl = it },
                label = { Text("Link GitHub hoặc owner/repo") },
                placeholder = { Text("https://github.com/owner/repo") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("repo_url_input"),
            )
            OutlinedTextField(
                value = customName,
                onValueChange = { customName = it },
                label = { Text("Tên hiển thị tùy chọn") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("repo_name_input"),
            )
            OutlinedTextField(
                value = customNotes,
                onValueChange = { customNotes = it },
                label = { Text("Chỉ dẫn tùy biến thêm (tùy chọn)") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("repo_notes_input"),
            )

            if (result != null) {
                val color = if (result.first) SignalEmerald else SignalCoral
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = color.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = result.second,
                        style = MaterialTheme.typography.bodySmall,
                        color = color,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            Text(
                text = "Lưu ý bảo mật Android: Skill hướng dẫn, manifest JSON và GitHub Actions YAML được kích hoạt ngay để Telegram Bot & Chat dùng được. Mã thực thi (.py, .js, .sh, .so...) trong repo chỉ lưu tham chiếu — không nạp động trực tiếp trên điện thoại mà chạy qua GitHub Actions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text("Đóng")
                }
                Button(
                    onClick = { onInstall(repoUrl, customName, customNotes) },
                    enabled = !isInstalling && repoUrl.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("repo_install_confirm_button"),
                ) {
                    if (isInstalling) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("Đang cài...")
                    } else {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Cài Repo")
                    }
                }
            }
        }
    }
}
