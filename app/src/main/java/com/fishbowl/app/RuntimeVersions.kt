package com.fishbowl.app

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.termux.shared.termux.TermuxConstants
import java.io.File
import java.util.concurrent.Executors

/**
 * The versions of what is installed, read from the unpacked files themselves. One that cannot be
 * read is "Unknown"; none is assumed. Screens drawn with Compose follow [current] by themselves.
 */
object RuntimeVersions {
    const val UNKNOWN = "Unknown"

    data class Versions(val jellyfin: String = UNKNOWN, val dotnet: String = UNKNOWN, val ffmpeg: String = UNKNOWN) {
        val complete get() = jellyfin != UNKNOWN && dotnet != UNKNOWN && ffmpeg != UNKNOWN
    }

    @JvmStatic
    var current by mutableStateOf(Versions())
        private set

    private val reader = Executors.newSingleThreadExecutor()
    private var readFrom = ""

    /**
     * Reads again if the installed files have changed, off the main thread. [changed] then runs on
     * the main thread, and only if a version differs from before.
     */
    @JvmStatic
    @JvmOverloads
    fun refresh(changed: Runnable? = null) {
        reader.execute {
            val prefix = TermuxConstants.TERMUX_PREFIX_DIR
            val deps = File(prefix, "lib/jellyfin/jellyfin.deps.json")
            val shared = File(prefix, "lib/dotnet/shared/Microsoft.NETCore.App")
            val program = File(prefix, "opt/jellyfin/bin/ffmpeg")
            val stamp = "${deps.lastModified()} ${shared.list()?.sorted()} ${program.exists()} " +
                File(prefix, "opt/jellyfin/lib").lastModified()
            if (stamp == readFrom && current.complete) return@execute
            val read = Versions(
                jellyfin = parseJellyfin(runCatching { deps.readText() }.getOrNull()) ?: UNKNOWN,
                dotnet = parseDotnet(shared.list()) ?: UNKNOWN,
                ffmpeg = parseFfmpeg(runCatching { TranscodingDiagnostics.getFFmpegVersion() }.getOrNull()) ?: UNKNOWN,
            )
            readFrom = stamp
            if (read != current) {
                current = read
                changed?.let { Handler(Looper.getMainLooper()).post(it) }
            }
        }
    }

    /**
     * The server's own assemblies carry its version in the dependency list; the program entry
     * itself says 1.0.0.
     */
    @JvmStatic
    fun parseJellyfin(deps: String?): String? =
        deps?.let { Regex("\"Jellyfin\\.Common/(\\d+(?:\\.\\d+)+)\"").find(it)?.groupValues?.get(1) }

    /** The newest version folder of the installed .NET runtime. */
    @JvmStatic
    fun parseDotnet(folders: Array<String>?): String? {
        val version = Regex("\\d+(\\.\\d+)+.*")
        val order = Comparator<String> { a, b ->
            val x = a.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val y = b.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            (0 until maxOf(x.size, y.size)).map { (x.getOrElse(it) { 0 }).compareTo(y.getOrElse(it) { 0 }) }
                .firstOrNull { it != 0 } ?: 0
        }
        return folders?.filter { version.matches(it) }?.maxWithOrNull(order)
    }

    /** From the first line of `ffmpeg -version`, without the "-Jellyfin" of its build. */
    @JvmStatic
    fun parseFfmpeg(output: String?): String? =
        output?.let { Regex("(?m)^ffmpeg version n?(\\d+(?:\\.\\d+)*)").find(it)?.groupValues?.get(1) }
}
