package com.meganotes.undercover

import android.os.Bundle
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
        // FLAG_SECURE n'est plus posé ici : il bloque les captures sur toute
        // l'app. Il est appliqué/retiré selon la phase courante par
        // ScreenshotSecurityEffect (uniquement les écrans privés).
        enableEdgeToEdge()
        setContent {
            UndercoverTheme {
                val viewModel: UndercoverViewModel = viewModel()
                UndercoverApp(viewModel)
            }
        }
    }
}
