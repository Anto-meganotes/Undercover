package com.meganotes.undercover

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.meganotes.undercover.ui.UndercoverApp
import com.meganotes.undercover.ui.UndercoverViewModel
import com.meganotes.undercover.ui.theme.UndercoverTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent {
            UndercoverTheme {
                val viewModel: UndercoverViewModel = viewModel()
                UndercoverApp(viewModel)
            }
        }
    }
}
