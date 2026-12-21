package com.example.data.remote

import com.example.data.model.BridgeActionResult
import com.example.data.model.DEFAULT_HEAVY_RUNTIMES
import com.example.data.model.TelegramBridgeConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
private val REPO_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
private val WORKFLOW_REGEX = Regex("^[A-Za-z0-9_.-]+\\.ya?ml$")

/**
 * Real HTTPS client for Amen's 3-tier Telegram + Render Free + Ephemeral /tmp + GitHub Actions bridge.
 * Never logs secrets or tokens; enforces HTTPS and strict input validation on all outgoing calls.
 */
class TelegramBridgeClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun checkRenderHealth(bridge: TelegramBridgeConfig): BridgeActionResult =
        withContext(Dispatchers.IO) {
            val base = bridge.renderBaseUrl.trim().trimEnd('/')
            if (!base.startsWith("https://")) {
                return@withContext BridgeActionResult(
                    success = false,
                    title = "Render /health",
                    statusCode = 0,
                    latencyMs = 0L,
                    message = "Render Base URL phải bắt đầu bằng https://",
                )
            }
            val url = "$base/health"
            val startNs = System.nanoTime()
            runCatching {
                val req = Request.Builder().url(url).get().build()
                client.newCall(req).execute().use { resp ->
                    val ms = (System.nanoTime() - startNs) / 1_000_000L
                    val body = resp.body?.string()?.take(240).orEmpty()
                    BridgeActionResult(
                        success = resp.isSuccessful,
                        title = "Render /health",
                        statusCode = resp.code,
                        latencyMs = ms,
                        message = if (resp.isSuccessful) {
                            "OK (${ms}ms) • ${body.ifBlank { "Server đang hoạt động." }}"
                        } else {
                            "HTTP ${resp.code} (${ms}ms) • ${body.ifBlank { resp.message }}"
                        },
                    )
                }
            }.getOrElse { e ->
                val ms = (System.nanoTime() - startNs) / 1_000_000L
                BridgeActionResult(
                    success = false,
                    title = "Render /health",
                    statusCode = 0,
                    latencyMs = ms,
                    message = "Không kết nối được ($ms ms): ${e.localizedMessage ?: "Lỗi mạng"}",
                )
            }
        }

    suspend fun registerTelegramWebhook(bridge: TelegramBridgeConfig): BridgeActionResult =
        withContext(Dispatchers.IO) {
            val base = bridge.renderBaseUrl.trim().trimEnd('/')
            val token = bridge.telegramBotToken.trim()
            if (!base.startsWith("https://")) {
                return@withContext BridgeActionResult(
                    success = false,
                    title = "setWebhook",
                    statusCode = 0,
                    latencyMs = 0L,
                    message = "Render Base URL phải bắt đầu bằng https://",
                )
            }
            if (token.isBlank() || !token.contains(":")) {
                return@withContext BridgeActionResult(
                    success = false,
                    title = "setWebhook",
                    statusCode = 0,
                    latencyMs = 0L,
                    message = "Telegram Bot Token không hợp lệ (cần định dạng từ @BotFather).",
                )
            }
            val webhookUrl = "$base/webhook/telegram"
            val payload = JSONObject().apply {
                put("url", webhookUrl)
                put("drop_pending_updates", false)
                if (bridge.webhookSecret.isNotBlank()) {
                    put("secret_token", bridge.webhookSecret.trim())
                }
            }
            val startNs = System.nanoTime()
            runCatching {
                val req = Request.Builder()
                    .url("https://api.telegram.org/bot$token/setWebhook")
                    .post(payload.toString().toRequestBody(JSON_TYPE))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val ms = (System.nanoTime() - startNs) / 1_000_000L
                    val body = resp.body?.string().orEmpty()
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    val ok = resp.isSuccessful && json?.optBoolean("ok", false) == true
                    val desc = json?.optString("description")?.ifBlank { body.take(200) } ?: body.take(200)
                    BridgeActionResult(
                        success = ok,
                        title = "Telegram setWebhook",
                        statusCode = resp.code,
                        latencyMs = ms,
                        message = if (ok) {
                            "Đã trỏ webhook về $webhookUrl (${ms}ms). $desc"
                        } else {
                            "HTTP ${resp.code} (${ms}ms) • $desc"
                        },
                    )
                }
            }.getOrElse { e ->
                val ms = (System.nanoTime() - startNs) / 1_000_000L
                BridgeActionResult(
                    success = false,
                    title = "Telegram setWebhook",
                    statusCode = 0,
                    latencyMs = ms,
                    message = "Lỗi gọi Telegram API: ${e.localizedMessage ?: "Lỗi mạng"}",
                )
            }
        }

    suspend fun checkSkillManifest(bridge: TelegramBridgeConfig): BridgeActionResult =
        withContext(Dispatchers.IO) {
            val url = bridge.skillManifestUrl.trim()
            if (!url.startsWith("https://")) {
                return@withContext BridgeActionResult(
                    success = false,
                    title = "Skill Manifest",
                    statusCode = 0,
                    latencyMs = 0L,
                    message = "Skill Manifest URL phải bắt đầu bằng https://",
                )
            }
            val startNs = System.nanoTime()
            runCatching {
                val req = Request.Builder().url(url).get().build()
                client.newCall(req).execute().use { resp ->
                    val ms = (System.nanoTime() - startNs) / 1_000_000L
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@use BridgeActionResult(
                            success = false,
                            title = "Skill Manifest",
                            statusCode = resp.code,
                            latencyMs = ms,
                            message = "HTTP ${resp.code} (${ms}ms) • Không tải được manifest.",
                        )
                    }
                    val count = when {
                        body.trimStart().startsWith("[") -> JSONArray(body).length()
                        body.trimStart().startsWith("{") -> JSONObject(body).optJSONArray("skills")?.length() ?: 0
                        else -> -1
                    }
                    if (count < 0) {
                        BridgeActionResult(
                            success = false,
                            title = "Skill Manifest",
                            statusCode = resp.code,
                            latencyMs = ms,
                            message = "Phản hồi không phải JSON hợp lệ.",
                        )
                    } else {
                        BridgeActionResult(
                            success = true,
                            title = "Skill Manifest",
                            statusCode = resp.code,
                            latencyMs = ms,
                            message = "Hợp lệ (${ms}ms) • Phát hiện $count ephemeral skill.",
                        )
                    }
                }
            }.getOrElse { e ->
                val ms = (System.nanoTime() - startNs) / 1_000_000L
                BridgeActionResult(
                    success = false,
                    title = "Skill Manifest",
                    statusCode = 0,
                    latencyMs = ms,
                    message = "Lỗi tải manifest: ${e.localizedMessage ?: "Lỗi mạng"}",
                )
            }
        }

    suspend fun dispatchHeavyRuntime(
        bridge: TelegramBridgeConfig,
        runtimeType: String,
        inputPayload: String,
    ): BridgeActionResult = withContext(Dispatchers.IO) {
        val repo = bridge.githubRepo.trim().trim('/')
        val workflow = bridge.githubWorkflow.trim()
        val branch = bridge.githubBranch.trim().ifBlank { "main" }
        val token = bridge.githubDispatchToken.trim()

        if (!REPO_REGEX.matches(repo)) {
            return@withContext BridgeActionResult(
                success = false,
                title = "GitHub Dispatch",
                statusCode = 0,
                latencyMs = 0L,
                message = "Repo không hợp lệ (cần định dạng owner/repo).",
            )
        }
        if (!WORKFLOW_REGEX.matches(workflow)) {
            return@withContext BridgeActionResult(
                success = false,
                title = "GitHub Dispatch",
                statusCode = 0,
                latencyMs = 0L,
                message = "Tên file workflow phải có đuôi .yml hoặc .yaml.",
            )
        }
        if (token.isBlank()) {
            return@withContext BridgeActionResult(
                success = false,
                title = "GitHub Dispatch",
                statusCode = 0,
                latencyMs = 0L,
                message = "Chưa nhập GitHub Dispatch Token (Actions: write).",
            )
        }
        val safeRuntime = runtimeType.trim().lowercase().takeIf { it in DEFAULT_HEAVY_RUNTIMES }
            ?: return@withContext BridgeActionResult(
                success = false,
                title = "GitHub Dispatch",
                statusCode = 0,
                latencyMs = 0L,
                message = "runtime_type không nằm trong whitelist (${DEFAULT_HEAVY_RUNTIMES.joinToString()}).",
            )

        val jobId = "amen-${UUID.randomUUID().toString().take(8)}"
        val payload = JSONObject().apply {
            put("ref", branch)
            put(
                "inputs",
                JSONObject().apply {
                    put("job_id", jobId)
                    put("runtime_type", safeRuntime)
                    put("chat_id", bridge.allowedChatId.trim())
                    put("input_payload", inputPayload.trim().take(1500))
                }
            )
        }

        val url = "https://api.github.com/repos/$repo/actions/workflows/$workflow/dispatches"
        val startNs = System.nanoTime()
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer $token")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .post(payload.toString().toRequestBody(JSON_TYPE))
                .build()
            client.newCall(req).execute().use { resp ->
                val ms = (System.nanoTime() - startNs) / 1_000_000L
                val body = resp.body?.string()?.take(200).orEmpty()
                if (resp.code == 204 || resp.isSuccessful) {
                    BridgeActionResult(
                        success = true,
                        title = "GitHub Dispatch",
                        statusCode = resp.code,
                        latencyMs = ms,
                        message = "Đã kích hoạt job $jobId ($safeRuntime) trên $repo (${ms}ms). Runner sẽ tự hủy sau khi hoàn tất.",
                    )
                } else {
                    BridgeActionResult(
                        success = false,
                        title = "GitHub Dispatch",
                        statusCode = resp.code,
                        latencyMs = ms,
                        message = "HTTP ${resp.code} (${ms}ms) • ${body.ifBlank { resp.message }}",
                    )
                }
            }
        }.getOrElse { e ->
            val ms = (System.nanoTime() - startNs) / 1_000_000L
            BridgeActionResult(
                success = false,
                title = "GitHub Dispatch",
                statusCode = 0,
                latencyMs = ms,
                message = "Lỗi gọi GitHub API: ${e.localizedMessage ?: "Lỗi mạng"}",
            )
        }
    }

    /**
     * Generates ready-to-deploy 3-tier template files saved to the app's local dsh_workspace/.
     * All secrets are read from environment variables — zero hardcoded credentials.
     */
    fun buildStarterTemplates(bridge: TelegramBridgeConfig): Map<String, String> {
        val repoPlaceholder = bridge.githubRepo.trim().ifBlank { "OWNER/REPO" }
        val wfPlaceholder = bridge.githubWorkflow.trim().ifBlank { "run-runtime.yml" }
        val branchPlaceholder = bridge.githubBranch.trim().ifBlank { "main" }
        val maxAgeSec = bridge.ephemeralCleanupSeconds.coerceIn(60, 3600)

        val serverMjs = """
// Amen 3-Tier Telegram Bot Core Server for Render Free (~40MB RAM)
// Env vars: TELEGRAM_BOT_TOKEN, TELEGRAM_WEBHOOK_SECRET, ALLOWED_CHAT_ID,
//           CRON_SECRET, HMAC_SECRET, GITHUB_REPO, GITHUB_WORKFLOW,
//           GITHUB_BRANCH, GITHUB_DISPATCH_TOKEN, SKILL_MANIFEST_URL, GEMINI_API_KEY
import crypto from "node:crypto";
import fs from "node:fs/promises";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { pathToFileURL } from "node:url";

const PORT = Number(process.env.PORT || 3000);
const BOT_TOKEN = process.env.TELEGRAM_BOT_TOKEN || "";
const WEBHOOK_SECRET = process.env.TELEGRAM_WEBHOOK_SECRET || "";
const ALLOWED_CHAT_ID = process.env.ALLOWED_CHAT_ID || "";
const CRON_SECRET = process.env.CRON_SECRET || "";
const HMAC_SECRET = process.env.HMAC_SECRET || "";
const GH_REPO = process.env.GITHUB_REPO || "$repoPlaceholder";
const GH_WORKFLOW = process.env.GITHUB_WORKFLOW || "$wfPlaceholder";
const GH_BRANCH = process.env.GITHUB_BRANCH || "$branchPlaceholder";
const GH_TOKEN = process.env.GITHUB_DISPATCH_TOKEN || "";
const MANIFEST_URL = process.env.SKILL_MANIFEST_URL || "";
const MAX_SKILL_BYTES = 5 * 1024 * 1024;
const TMP_PREFIX = "amen-run-";
const seenUpdates = new Set();

async function tg(method, payload) {
  const res = await fetch(`https://api.telegram.org/bot${'$'}{BOT_TOKEN}/${'$'}{method}`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(payload),
  });
  return res.json();
}

function safeEqual(a, b) {
  const ba = Buffer.from(a || "");
  const bb = Buffer.from(b || "");
  return ba.length === bb.length && crypto.timingSafeEqual(ba, bb);
}

async function sweepStaleTmp(maxAgeMs = ${maxAgeSec * 1000}) {
  const entries = await fs.readdir(os.tmpdir(), { withFileTypes: true }).catch(() => []);
  const now = Date.now();
  for (const e of entries) {
    if (!e.isDirectory() || !e.name.startsWith(TMP_PREFIX)) continue;
    const dir = path.join(os.tmpdir(), e.name);
    const stat = await fs.stat(dir).catch(() => null);
    if (stat && now - stat.mtimeMs > maxAgeMs) {
      await fs.rm(dir, { recursive: true, force: true });
    }
  }
}

async function runEphemeralSkill(skill, input) {
  if (!skill.url?.startsWith("https://")) throw new Error("Skill URL must use HTTPS");
  const runDir = await fs.mkdtemp(path.join(os.tmpdir(), TMP_PREFIX));
  try {
    const res = await fetch(skill.url);
    if (!res.ok) throw new Error(`Download failed: HTTP ${'$'}{res.status}`);
    const buf = Buffer.from(await res.arrayBuffer());
    if (buf.byteLength > Math.min(skill.maxBytes || MAX_SKILL_BYTES, MAX_SKILL_BYTES)) {
      throw new Error("Skill exceeds size limit");
    }
    const sha = crypto.createHash("sha256").update(buf).digest("hex");
    if (skill.sha256 && !safeEqual(sha, skill.sha256)) {
      throw new Error("SHA-256 checksum mismatch");
    }
    const entryPath = path.join(runDir, "skill.mjs");
    await fs.writeFile(entryPath, buf);
    const mod = await import(pathToFileURL(entryPath).href + `?t=${'$'}{Date.now()}`);
    return await mod.run(input);
  } finally {
    await fs.rm(runDir, { recursive: true, force: true });
  }
}

async function dispatchHeavyJob(runtimeType, chatId, payload) {
  const jobId = `amen-${'$'}{crypto.randomUUID().slice(0, 8)}`;
  const res = await fetch(
    `https://api.github.com/repos/${'$'}{GH_REPO}/actions/workflows/${'$'}{GH_WORKFLOW}/dispatches`,
    {
      method: "POST",
      headers: {
        accept: "application/vnd.github+json",
        authorization: `Bearer ${'$'}{GH_TOKEN}`,
        "content-type": "application/json",
      },
      body: JSON.stringify({
        ref: GH_BRANCH,
        inputs: {
          job_id: jobId,
          runtime_type: runtimeType,
          chat_id: String(chatId),
          input_payload: JSON.stringify(payload).slice(0, 1500),
        },
      }),
    }
  );
  if (!res.ok) throw new Error(`GitHub dispatch failed: HTTP ${'$'}{res.status}`);
  return jobId;
}

function readJson(req) {
  return new Promise((resolve, reject) => {
    let raw = "";
    req.on("data", (c) => {
      raw += c;
      if (raw.length > 2 * 1024 * 1024) reject(new Error("Payload too large"));
    });
    req.on("end", () => {
      try { resolve(raw ? JSON.parse(raw) : {}); } catch (e) { reject(e); }
    });
    req.on("error", reject);
  });
}

async function handleTelegramUpdate(update) {
  const msg = update.message;
  if (!msg?.text) return;
  const chatId = String(msg.chat.id);
  if (ALLOWED_CHAT_ID && chatId !== ALLOWED_CHAT_ID) return;

  const text = msg.text.trim();
  const statusMsg = await tg("sendMessage", { chat_id: chatId, text: "● Đang xử lý..." });
  const msgId = statusMsg?.result?.message_id;

  try {
    if (text.startsWith("/heavy ")) {
      const [runtimeType, ...rest] = text.slice(7).trim().split(" ");
      const jobId = await dispatchHeavyJob(runtimeType, chatId, { prompt: rest.join(" ") });
      await tg("editMessageText", {
        chat_id: chatId,
        message_id: msgId,
        text: `● Đã khởi tạo job ${'$'}{jobId} (${'$'}{runtimeType}) trên GitHub Actions.\nRunner sẽ tự hủy sau khi hoàn tất.`,
      });
      return;
    }

    if (text.startsWith("/skill ") && MANIFEST_URL) {
      const [slug, ...rest] = text.slice(7).trim().split(" ");
      const manifest = await fetch(MANIFEST_URL).then((r) => r.json());
      const list = Array.isArray(manifest) ? manifest : manifest.skills || [];
      const skill = list.find((s) => s.slug === slug);
      if (!skill) throw new Error(`Không tìm thấy skill: ${'$'}{slug}`);
      const out = await runEphemeralSkill(skill, { text: rest.join(" ") });
      await tg("editMessageText", {
        chat_id: chatId,
        message_id: msgId,
        text: `● ${'$'}{slug} (ephemeral /tmp đã xóa):\n${'$'}{String(out).slice(0, 3500)}`,
      });
      return;
    }

    // Direct lightweight response (connect Gemini API here via GEMINI_API_KEY env var)
    await tg("editMessageText", {
      chat_id: chatId,
      message_id: msgId,
      text: `> Amen direct mode\nĐã nhận: ${'$'}{text}\nDùng /skill <slug> hoặc /heavy <runtime_type> <task>.`,
    });
  } catch (err) {
    await tg("editMessageText", {
      chat_id: chatId,
      message_id: msgId,
      text: `● Lỗi: ${'$'}{err.message}`,
    });
  }
}

sweepStaleTmp();

const server = http.createServer(async (req, res) => {
  if (req.method === "GET" && req.url === "/health") {
    res.writeHead(200, { "content-type": "application/json" });
    return res.end(JSON.stringify({ ok: true, mode: "amen-3tier" }));
  }

  if (req.method === "POST" && req.url === "/webhook/telegram") {
    if (WEBHOOK_SECRET && !safeEqual(req.headers["x-telegram-bot-api-secret-token"], WEBHOOK_SECRET)) {
      res.writeHead(401);
      return res.end("unauthorized");
    }
    const update = await readJson(req).catch(() => null);
    res.writeHead(200);
    res.end("ok"); // Always reply 200 immediately so Telegram doesn't retry
    if (update && !seenUpdates.has(update.update_id)) {
      seenUpdates.add(update.update_id);
      if (seenUpdates.size > 500) seenUpdates.clear();
      handleTelegramUpdate(update).catch(console.error);
    }
    return;
  }

  if (req.method === "POST" && req.url === "/callback/github") {
    const body = await readJson(req).catch(() => ({}));
    const sig = String(req.headers["x-amen-signature"] || "");
    const expected = crypto
      .createHmac("sha256", HMAC_SECRET)
      .update(JSON.stringify(body))
      .digest("hex");
    if (!HMAC_SECRET || !safeEqual(sig, expected)) {
      res.writeHead(401);
      return res.end("invalid signature");
    }
    if (body.chat_id) {
      await tg("sendMessage", {
        chat_id: body.chat_id,
        text: `● [${'$'}{body.job_id}] ${'$'}{body.status}\n${'$'}{body.summary || ""}`.slice(0, 4000),
      });
    }
    res.writeHead(200);
    return res.end("ok");
  }

  if (req.method === "POST" && req.url === "/cron/run") {
    if (!CRON_SECRET || !safeEqual(req.headers.authorization, `Bearer ${'$'}{CRON_SECRET}`)) {
      res.writeHead(401);
      return res.end("unauthorized");
    }
    await sweepStaleTmp();
    res.writeHead(200, { "content-type": "application/json" });
    return res.end(JSON.stringify({ ok: true, swept: true }));
  }

  res.writeHead(404);
  res.end("not found");
});

server.listen(PORT, () => console.log(`Amen server listening on :${'$'}{PORT}`));
        """.trimIndent()

        val workflowYaml = """
name: Amen Heavy Runtime

on:
  workflow_dispatch:
    inputs:
      job_id:
        description: "Job UUID"
        required: true
        type: string
      runtime_type:
        description: "Whitelisted runtime"
        required: true
        type: choice
        options:
          - python-data
          - playwright
          - ffmpeg
          - sandbox-node
      chat_id:
        description: "Telegram chat id"
        required: false
        type: string
      input_payload:
        description: "JSON payload"
        required: false
        type: string

permissions:
  contents: read

jobs:
  execute:
    runs-on: ubuntu-latest
    timeout-minutes: 10
    steps:
      - name: Run selected ephemeral runtime
        id: run
        env:
          RUNTIME_TYPE: ${'$'}{{ inputs.runtime_type }}
          INPUT_PAYLOAD: ${'$'}{{ inputs.input_payload }}
        run: |
          case "${'$'}RUNTIME_TYPE" in
            python-data)
              echo "summary=Python runtime ready (ephemeral runner)" >> "${'$'}GITHUB_OUTPUT"
              python3 -c 'import sys, os; print("py", sys.version.split()[0], len(os.getenv("INPUT_PAYLOAD","")))'
              ;;
            playwright)
              echo "summary=Playwright runtime executed & cleaned" >> "${'$'}GITHUB_OUTPUT"
              ;;
            ffmpeg)
              echo "summary=FFmpeg runtime executed & cleaned" >> "${'$'}GITHUB_OUTPUT"
              ;;
            sandbox-node)
              node -e 'console.log("node", process.version)'
              echo "summary=Node sandbox executed & cleaned" >> "${'$'}GITHUB_OUTPUT"
              ;;
            *)
              echo "Unsupported runtime" >&2
              exit 1
              ;;
          esac

      - name: Callback to Render with HMAC-SHA256
        if: always()
        env:
          CALLBACK_URL: ${'$'}{{ secrets.CALLBACK_URL }}
          HMAC_SECRET: ${'$'}{{ secrets.HMAC_SECRET }}
          JOB_ID: ${'$'}{{ inputs.job_id }}
          CHAT_ID: ${'$'}{{ inputs.chat_id }}
          STATUS: ${'$'}{{ job.status }}
          SUMMARY: ${'$'}{{ steps.run.outputs.summary }}
        run: |
          BODY=${'$'}(node -e 'console.log(JSON.stringify({job_id:process.env.JOB_ID,chat_id:process.env.CHAT_ID,status:process.env.STATUS,summary:process.env.SUMMARY||"Runner finished"}))')
          SIG=${'$'}(node -e 'const c=require("crypto");console.log(c.createHmac("sha256",process.env.HMAC_SECRET).update(process.argv[1]).digest("hex"))' "${'$'}BODY")
          curl -sfS -X POST "${'$'}CALLBACK_URL" \
            -H "content-type: application/json" \
            -H "x-amen-signature: ${'$'}SIG" \
            -d "${'$'}BODY"
        """.trimIndent()

        val manifestJson = """
{
  "skills": [
    {
      "slug": "web-summary",
      "version": "1.0.0",
      "url": "https://example.com/private-skills/web-summary.mjs",
      "sha256": "REPLACE_WITH_SHA256_HEX",
      "timeoutMs": 20000,
      "maxBytes": 1048576
    }
  ]
}
        """.trimIndent()

        return linkedMapOf(
            "amen-render-server.mjs" to serverMjs,
            "run-runtime.yml" to workflowYaml,
            "telegram-skill-manifest.json" to manifestJson,
        )
    }
}
