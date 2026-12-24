package dev.leakcode.core.shizuku

/**
 * Pure command builder for ZappCode's Protect step: turn off Transsion's
 * process killers where present, whitelist LeakCode and Termux from Doze, put
 * both in the active standby bucket and allow background activity.
 */
object ProtectCommands {
    const val USF = "com.transsion.usf"
    const val RMS = "com.transsion.performance.rms"
    const val TERMUX = "com.termux"

    fun commands(packageName: String, strong: Boolean): List<String> = buildList {
        add("pm disable-user --user 0 $USF")
        if (strong) add("pm disable-user --user 0 $RMS")
        add("cmd deviceidle whitelist +$packageName")
        add("cmd deviceidle whitelist +$TERMUX")
        add("am set-standby-bucket $packageName active")
        add("am set-standby-bucket $TERMUX active")
        add("appops set $packageName RUN_ANY_IN_BACKGROUND allow")
        add("appops set $TERMUX RUN_ANY_IN_BACKGROUND allow")
    }
}
