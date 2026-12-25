package dev.leakcode

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.leakcode.ui.chat.ChatScreen
import dev.leakcode.ui.chat.ChatViewModel
import dev.leakcode.ui.effects.ProvideEffectClock
import dev.leakcode.ui.theme.LeakCodeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: ChatViewModel = viewModel()
            val display by vm.display.collectAsState()
            LeakCodeTheme(amoled = display.amoledBlack, uiScale = display.uiScale) {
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
