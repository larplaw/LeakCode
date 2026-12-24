package dev.leakcode.core.shizuku

import android.content.Context

/**
 * Applies [ProtectCommands] through Shizuku. Each command is run separately so
 * one missing Transsion package never blocks the Termux/LeakCode whitelists.
 */
object Protect {
    data class Step(val command: String, val ok: Boolean, val output: String)
    data class Report(val steps: List<Step>, val reason: String = "") {
        val ok: Boolean get() = steps.isNotEmpty() && steps.any { it.ok }
        val summary: String
            get() {
                if (steps.isEmpty()) return reason.ifBlank { "No commands ran" }
                val good = steps.count { it.ok }
                val failed = steps.filterNot { it.ok }
                val base = "$good/${steps.size} steps applied"
                if (failed.isEmpty()) return base
                return base + " (failed: " + failed.joinToString("; ") { it.command } + ")"
            }
    }

    suspend fun apply(ctx: Context, strong: Boolean = true): Report {
        if (!ShizukuShell.granted()) {
            return Report(emptyList(), ShizukuShell.describe(ctx))
        }
        val steps = mutableListOf<Step>()
        for (command in ProtectCommands.commands(ctx.packageName, strong)) {
            val result = ShizukuShell.exec(ctx, command, timeoutMs = 25_000L)
            val ok = result.code == 0
            steps += Step(command, ok, result.text.trim().take(200))
        }
        return Report(steps)
    }
}
