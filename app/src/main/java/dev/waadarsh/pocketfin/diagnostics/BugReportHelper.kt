package dev.waadarsh.pocketfin.diagnostics

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.pm.PackageInfoCompat
import dev.waadarsh.pocketfin.services.ApiKeyRedactor
import dev.waadarsh.pocketfin.ui.ButtonKind
import dev.waadarsh.pocketfin.ui.PocketfinDialog
import dev.waadarsh.pocketfin.ui.Tone
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Automates runtime device specification detection, issue prefilling,
 * and user-guided GitHub bug reporting for Pocketfin.
 */
object BugReportHelper {

    const val GITHUB_REPO_URL = "https://github.com/waadarsh/Pocketfin"
    const val GITHUB_NEW_ISSUE_URL = "https://github.com/waadarsh/Pocketfin/issues/new"
    const val MAX_SAFE_URL_LENGTH = 1800

    data class DeviceInfo(
        val manufacturer: String,
        val model: String,
        val androidVersion: String,
        val apiLevel: Int,
        val versionName: String,
        val versionCode: Long,
        val architecture: String
    )

    @Suppress("DEPRECATION")
    @JvmStatic
    fun collectDeviceInfo(context: Context?): DeviceInfo {
        val manufacturer = Build.MANUFACTURER?.takeIf { it.isNotBlank() } ?: "unknown"
        val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "unknown"
        val androidVersion = Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: "unknown"
        val apiLevel = Build.VERSION.SDK_INT

        val architecture = when {
            Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.isNotEmpty() && !Build.SUPPORTED_ABIS[0].isNullOrBlank() -> {
                Build.SUPPORTED_ABIS[0]
            }
            !Build.CPU_ABI.isNullOrBlank() -> Build.CPU_ABI
            else -> "unknown"
        }

        var versionName = "unknown"
        var versionCode: Long = -1

        if (context != null) {
            try {
                val pi: PackageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                versionName = pi.versionName?.takeIf { it.isNotBlank() } ?: "unknown"
                versionCode = PackageInfoCompat.getLongVersionCode(pi)
            } catch (_: Throwable) {
                versionName = dev.waadarsh.pocketfin.BuildConfig.VERSION_NAME
                versionCode = dev.waadarsh.pocketfin.BuildConfig.VERSION_CODE.toLong()
            }
        } else {
            versionName = dev.waadarsh.pocketfin.BuildConfig.VERSION_NAME
            versionCode = dev.waadarsh.pocketfin.BuildConfig.VERSION_CODE.toLong()
        }

        return DeviceInfo(
            manufacturer = manufacturer,
            model = model,
            androidVersion = androidVersion,
            apiLevel = apiLevel,
            versionName = versionName,
            versionCode = versionCode,
            architecture = architecture
        )
    }

    @JvmStatic
    fun formatDeviceInfoMarkdown(info: DeviceInfo): String {
        return buildString {
            append("## Device Information\n")
            append("- Manufacturer: ").append(info.manufacturer).append("\n")
            append("- Model: ").append(info.model).append("\n")
            append("- Android Version: ").append(info.androidVersion).append("\n")
            append("- API Level: ").append(info.apiLevel).append("\n")
            append("- Pocketfin Version: ").append(info.versionName).append("\n")
            append("- Version Code: ").append(info.versionCode).append("\n")
            append("- Architecture: ").append(info.architecture)
        }
    }

    @JvmStatic
    fun buildBugReportMarkdown(
        context: Context?,
        problemDescription: String? = null,
        logExcerpt: String? = null
    ): String {
        val info = collectDeviceInfo(context)
        val devSection = formatDeviceInfoMarkdown(info)

        val problem = if (!problemDescription.isNullOrBlank()) {
            problemDescription.trim()
        } else {
            "Describe what went wrong."
        }

        val logs = if (!logExcerpt.isNullOrBlank()) {
            "```text\n${ApiKeyRedactor.redact(logExcerpt.trim())}\n```"
        } else {
            "Attach if available."
        }

        return buildString {
            append("## Problem\n")
            append(problem).append("\n\n")
            append("## Steps to Reproduce\n")
            append("1.\n2.\n3.\n\n")
            append("## Expected vs Actual Behavior\n")
            append("What did you expect, and what happened?\n\n")
            append(devSection).append("\n\n")
            append("## Logs / Screenshots\n")
            append(logs).append("\n\n")
            append("## Additional Information\n")
            append("Anything else?")
        }
    }

    private fun urlEncode(value: String): String {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name())
    }

    private fun buildUrlWithParams(baseUrl: String, params: Map<String, String>): String {
        val sb = StringBuilder(baseUrl)
        var first = true
        for ((k, v) in params) {
            if (first) {
                sb.append("?")
                first = false
            } else {
                sb.append("&")
            }
            sb.append(urlEncode(k)).append("=").append(urlEncode(v))
        }
        return sb.toString()
    }

    @JvmStatic
    fun buildGitHubIssueUrl(
        context: Context?,
        title: String? = null,
        logExcerpt: String? = null
    ): String {
        val issueTitle = if (!title.isNullOrBlank()) {
            if (title.startsWith("[BUG]")) title.trim() else "[BUG] ${title.trim()}"
        } else {
            "[BUG] "
        }

        val fullReport = buildBugReportMarkdown(context, null, logExcerpt)

        // URL length safeguard: if full report exceeds safe browser GET parameter size,
        // use a concise reference pointing to clipboard
        val bodyForUrl = if (fullReport.length > 800 && !logExcerpt.isNullOrBlank()) {
            buildBugReportMarkdown(
                context,
                null,
                "[Full diagnostic log attached to system clipboard - paste here]"
            )
        } else {
            fullReport
        }

        val params = linkedMapOf(
            "template" to "bug_report.md",
            "labels" to "bug",
            "title" to issueTitle,
            "body" to bodyForUrl
        )

        val fullUrl = buildUrlWithParams(GITHUB_NEW_ISSUE_URL, params)

        return if (fullUrl.length > MAX_SAFE_URL_LENGTH) {
            val minimalBody = buildBugReportMarkdown(context, null, null)
            val minParams = linkedMapOf(
                "template" to "bug_report.md",
                "labels" to "bug",
                "title" to issueTitle,
                "body" to minimalBody
            )
            buildUrlWithParams(GITHUB_NEW_ISSUE_URL, minParams)
        } else {
            fullUrl
        }
    }

    @JvmStatic
    fun copyReportToClipboard(context: Context, reportText: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("pocketfin_bug_report", reportText))
            Toast.makeText(context, "Bug report copied to clipboard", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Shows what was detected, then copies the report or opens a pre-filled GitHub issue.
     * The clipboard is not touched until the user asks for one of those.
     */
    @JvmStatic
    fun openBugReportFlow(
        activity: Activity,
        customTitle: String? = null,
        logExcerpt: String? = null
    ) {
        val info = collectDeviceInfo(activity)
        val fullReport = buildBugReportMarkdown(activity, null, logExcerpt)
        val targetUrl = buildGitHubIssueUrl(activity, customTitle, logExcerpt)
        val isLongLog = !logExcerpt.isNullOrBlank() &&
            (fullReport.length > 800 || targetUrl.length > MAX_SAFE_URL_LENGTH)

        val dialog = PocketfinDialog(activity)
            .title("Report a bug")
            .subtitle("These details help to find the problem. No accounts, passwords or phone identifiers are collected.")
        dialog.specs(
            arrayOf(
                "Phone", "${info.manufacturer} ${info.model}",
                "Android", "${info.androidVersion} (API ${info.apiLevel})",
                "Pocketfin", "${info.versionName} (${info.versionCode})",
                "Processor", info.architecture,
            ),
        )
        dialog.text(
            if (isLongLog) {
                "The log is too long for the GitHub link. Opening GitHub copies the full report, so paste it there."
            } else {
                "Open GitHub to start an issue with these details filled in, or copy the report."
            },
            if (isLongLog) Tone.WARNING else Tone.MUTED,
        )
        dialog.action("Copy report") { copyReportToClipboard(activity, fullReport) }
        dialog.actionPair(
            "Cancel", ButtonKind.RED, { dialog.dismiss() },
            "Open GitHub", ButtonKind.PRIMARY,
            {
                dialog.dismiss()
                // Copied too, so that a long log can be pasted into the issue
                copyReportToClipboard(activity, fullReport)
                try {
                    activity.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } catch (t: Throwable) {
                    showFallbackErrorDialog(activity, fullReport)
                }
            },
        )
        dialog.show()
    }

    private fun showFallbackErrorDialog(activity: Activity, fullReport: String) {
        val dialog = PocketfinDialog(activity).title("No web browser found")
        dialog.text("The report is on your clipboard. Paste it into a new issue at $GITHUB_REPO_URL/issues")
        dialog.action("Copy again") { copyReportToClipboard(activity, fullReport) }
        dialog.button("Close")
        dialog.show()
    }
}
