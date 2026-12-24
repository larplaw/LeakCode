package dev.leakcode.core.shizuku

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShizukuSupportTest {

    @Test fun `shizuku output parser reads code and text on the first line`() {
        assertEquals(ShizukuShell.ExecResult(0, "ok\n"), ShizukuShell.parse("0\nok\n"))
        assertEquals(ShizukuShell.ExecResult(127, "not found"), ShizukuShell.parse("127\nnot found"))
        assertEquals(ShizukuShell.ExecResult(-1, ""), ShizukuShell.parse("-1"))
        assertEquals(ShizukuShell.ExecResult(-1, "oops\n"), ShizukuShell.parse("\noops\n"))
        assertEquals(ShizukuShell.ExecResult(-1, ""), ShizukuShell.parse("bogus"))
        assertEquals(ShizukuShell.ExecResult(-1, ""), ShizukuShell.parse(null))
        assertEquals(ShizukuShell.ExecResult(-1, ""), ShizukuShell.parse(""))
    }

    @Test fun `protect commands match zappcode and include app package`() {
        val strong = ProtectCommands.commands("dev.leakcode", strong = true)
        assertEquals(
            listOf(
                "pm disable-user --user 0 com.transsion.usf",
                "pm disable-user --user 0 com.transsion.performance.rms",
                "cmd deviceidle whitelist +dev.leakcode",
                "cmd deviceidle whitelist +com.termux",
                "am set-standby-bucket dev.leakcode active",
                "am set-standby-bucket com.termux active",
                "appops set dev.leakcode RUN_ANY_IN_BACKGROUND allow",
                "appops set com.termux RUN_ANY_IN_BACKGROUND allow",
            ),
            strong,
        )
        val normal = ProtectCommands.commands("dev.leakcode", strong = false)
        assertFalse(normal.any { it.contains("com.transsion.performance.rms") })
        assertTrue(normal.any { it.contains("com.transsion.usf") })
        assertEquals(strong.size - 1, normal.size)
    }

    @Test fun `protect report summary counts successes and failures`() {
        val allOk = Protect.Report(
            listOf(
                Protect.Step("one", true, ""),
                Protect.Step("two", true, ""),
            ),
        )
        assertTrue(allOk.ok)
        assertEquals("2/2 steps applied", allOk.summary)

        val partial = Protect.Report(
            listOf(
                Protect.Step("one", true, ""),
                Protect.Step("pm disable-user --user 0 com.transsion.usf", false, "denied"),
            ),
        )
        assertTrue(partial.ok)
        assertEquals(
            "1/2 steps applied (failed: pm disable-user --user 0 com.transsion.usf)",
            partial.summary,
        )

        val none = Protect.Report(emptyList(), "Shizuku is not installed.")
        assertFalse(none.ok)
        assertEquals("Shizuku is not installed.", none.summary)
        assertEquals("No commands ran", Protect.Report(emptyList()).summary)
        assertFalse(Protect.Report(listOf(Protect.Step("x", false, ""))).ok)
    }
}
