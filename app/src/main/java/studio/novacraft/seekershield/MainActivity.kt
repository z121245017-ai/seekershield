package studio.novacraft.seekershield

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import studio.novacraft.seekershield.ui.MainViewModel
import studio.novacraft.seekershield.ui.SeekerShieldApp

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleDeepLink(intent)
        setContent {
            SeekerShieldApp(vm)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "seekershield" && data.host == "token") {
            val mint = data.pathSegments.firstOrNull()
            if (!mint.isNullOrBlank()) {
                vm.scanInput(mint, switchToRadar = true)
            }
        }
    }
}
