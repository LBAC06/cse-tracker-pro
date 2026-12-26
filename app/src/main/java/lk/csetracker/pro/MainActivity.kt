package lk.csetracker.pro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import lk.csetracker.pro.ui.CseTrackerRoot
import lk.csetracker.pro.ui.state.MainViewModel
import lk.csetracker.pro.ui.theme.CseTrackerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as CseTrackerApp
        setContent {
            CseTrackerTheme {
                val vm: MainViewModel = viewModel(
                    factory = MainViewModel.Factory(app.container.repository, app)
                )
                CseTrackerRoot(
                    viewModel = vm,
                    notifier = app.container.notifier
                )
            }
        }
    }
}
