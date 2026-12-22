package vn.tomtom.nhonhanh

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import vn.tomtom.nhonhanh.ui.Main
import vn.tomtom.nhonhanh.ui.NhoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        setContent { NhoTheme { Main(application as App) } }
    }
}
