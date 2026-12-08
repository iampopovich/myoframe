package io.github.iampopovich.myoframe

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import io.github.iampopovich.myoframe.navigation.MyoframeNavHost
import io.github.iampopovich.myoframe.ui.theme.MyoframeTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyoframeTheme {
                MyoframeNavHost()
            }
        }
    }
}
