package dev.leakcode.core.egress

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest

/**
 * Stages the embedded payloads. The Termux APK ships as three asset parts to
 * stay under GitHub's per-file limit; it is reassembled and SHA-256 checked in
 * the app cache, then installed via FileProvider. The lane binary is loaded
 * from assets and checked for its exact expected size.
 */
object AssetStager {
    private val TERMUX_PARTS = listOf(
        "termux/termux.apk.part0",
        "termux/termux.apk.part1",
        "termux/termux.apk.part2",
    )
    const val TERMUX_BYTES = 113_880_067L
    const val TERMUX_SHA256 = "e6265a57eb5ca363808488e3b01955958bed93bc0c8a0d281849b363b11027ec"
    const val LANE_ASSET = "lane/zapp_lane"
    const val LANE_BYTES = 420_120
    const val COMPANION_ASSET = "companion/lane.apk"
    const val COMPANION_PACKAGE = "dev.leakcode.lane"

    @Synchronized
    fun laneBytes(ctx: Context): ByteArray? = runCatching {
        ctx.assets.open(LANE_ASSET).use { it.readBytes() }.takeIf { it.size == LANE_BYTES }
    }.getOrNull()

    /** Stages the embedded companion lane APK after checking its package/version. */
    @Synchronized
    fun stageCompanion(ctx: Context): File {
        val dir = File(ctx.cacheDir, "install").apply { mkdirs() }
        val apk = File(dir, "leakcode-lane.apk")
        if (apk.isFile && validCompanion(ctx, apk)) return apk
        val bytes = ctx.assets.open(COMPANION_ASSET).use { it.readBytes() }
        if (bytes.isEmpty()) throw IllegalStateException("embedded companion lane is empty")
        apk.writeBytes(bytes)
        if (!validCompanion(ctx, apk)) {
            runCatching { apk.delete() }
            throw IllegalStateException("embedded companion lane failed its package check")
        }
        return apk
    }

    private fun validCompanion(ctx: Context, apk: File): Boolean = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ctx.packageManager.getPackageArchiveInfo(
                apk.absolutePath,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)
        }
        if (info == null) {
            false
        } else {
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            info.packageName == COMPANION_PACKAGE && code >= CompanionLane.MIN_VERSION_CODE
        }
    }.getOrDefault(false)

    @Synchronized
    fun stageTermux(ctx: Context): File {
        val dir = File(ctx.cacheDir, "install").apply { mkdirs() }
        val apk = File(dir, "termux.apk")
        val marker = File(dir, "termux.sha256")
        if (apk.isFile && apk.length() == TERMUX_BYTES &&
            marker.isFile && marker.readText().trim() == TERMUX_SHA256
        ) {
            return apk
        }
        val tmp = File(dir, "termux.apk.tmp")
        runCatching { tmp.delete() }
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        tmp.outputStream().use { out ->
            val buffer = ByteArray(256 * 1024)
            for (part in TERMUX_PARTS) {
                ctx.assets.open(part).use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n <= 0) break
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        total += n
                    }
                }
            }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        if (total != TERMUX_BYTES || sha != TERMUX_SHA256) {
            runCatching { tmp.delete() }
            throw IllegalStateException("embedded Termux payload failed integrity check ($total bytes, $sha)")
        }
        if (!tmp.renameTo(apk)) {
            apk.delete()
            if (!tmp.renameTo(apk)) throw IllegalStateException("could not stage Termux installer")
        }
        marker.writeText(sha)
        return apk
    }

    fun canRequestInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ctx.packageManager.canRequestPackageInstalls()

    fun installIntent(ctx: Context, apk: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
