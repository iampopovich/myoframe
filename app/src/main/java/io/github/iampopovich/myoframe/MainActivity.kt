package io.github.iampopovich.myoframe

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import io.github.iampopovich.myoframe.navigation.MyoframeNavHost
import io.github.iampopovich.myoframe.pose.IncomingVideos
import io.github.iampopovich.myoframe.ui.theme.MyoframeTheme
import javax.inject.Inject

@AndroidEntryPoint
// AppCompatActivity: per-app language from AppCompatDelegate also applies below API 33.
class MainActivity : AppCompatActivity() {

    @Inject lateinit var incomingVideos: IncomingVideos

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            MyoframeTheme {
                MyoframeNavHost()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            else -> null
        }
        uri?.let(incomingVideos::post)
    }
}
