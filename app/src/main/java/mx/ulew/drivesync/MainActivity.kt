package mx.ulew.drivesync

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import mx.ulew.drivesync.ui.screens.DriveSyncRoot
import mx.ulew.drivesync.ui.theme.DriveSyncTheme
import mx.ulew.drivesync.ui.viewmodel.DriveSyncViewModel
import mx.ulew.drivesync.ui.viewmodel.DriveSyncViewModelFactory

class MainActivity : ComponentActivity() {

    private val viewModel: DriveSyncViewModel by viewModels {
        DriveSyncViewModelFactory((application as DriveSyncApp).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DriveSyncTheme {
                DriveSyncRoot(viewModel = viewModel)
            }
        }
    }
}
