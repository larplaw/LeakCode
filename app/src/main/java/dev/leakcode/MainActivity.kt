package dev.leakcode

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.leakcode.ui.chat.ChatScreen
import dev.leakcode.ui.chat.ChatViewModel
import dev.leakcode.ui.effects.ProvideEffectClock
import dev.leakcode.ui.effects.motionAllowed
import dev.leakcode.ui.theme.LeakCodeTheme
import dev.leakcode.ui.theme.LocalGlassActive
import dev.leakcode.ui.theme.LocalHapticsEnabled
import dev.leakcode.ui.theme.LocalPerformanceMode
import dev.leakcode.ui.theme.LocalReduceMotion

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            val vm: ChatViewModel = viewModel()
            val display by vm.display.collectAsState()
            val uiPrefs by vm.uiPrefs.collectAsState()
            val settings by vm.settings.collectAsState()
            val context = LocalContext.current
            val systemMotionOn = remember(context) { motionAllowed(context) }
            val glassActive = uiPrefs.glassEffect && !settings.performanceMode
            LeakCodeTheme(
                amoled = display.amoledBlack,
                uiScale = display.uiScale,
                fontSize = uiPrefs.fontSize,
            ) {
                CompositionLocalProvider(
                    LocalReduceMotion provides (uiPrefs.reduceMotion || !systemMotionOn),
                    LocalHapticsEnabled provides uiPrefs.haptics,
                    LocalGlassActive provides glassActive,
                    LocalPerformanceMode provides settings.performanceMode,
                ) {
                    ProvideEffectClock {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background,
                        ) {
                            ChatScreen(vm)
                        }
                    }
                }
            }
        }
    }
}
