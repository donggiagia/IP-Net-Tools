package com.donggiagia.nettools

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.donggiagia.nettools.ui.AppTheme
import com.donggiagia.nettools.ui.CameraScreen
import com.donggiagia.nettools.ui.DevicesScreen
import com.donggiagia.nettools.ui.ToolsScreen
import com.donggiagia.nettools.ui.WifiScreen

/** Màn hình chính: 4 thẻ ở dưới cùng. */
class MainActivity : ComponentActivity() {
    private data class Tab(val label: String, val icon: ImageVector)
    private val tabs = listOf(Tab("Thiết bị", Icons.Filled.Home), Tab("Camera", Icons.Filled.Search), Tab("Wi-Fi", Icons.Filled.Info), Tab("Công cụ", Icons.Filled.Build))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                Scaffold(bottomBar = {
                    NavigationBar {
                        tabs.forEachIndexed { i, t ->
                            NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(t.icon, contentDescription = null) }, label = { Text(t.label) })
                        }
                    }
                }) { pad ->
                    val m = Modifier.padding(pad)
                    when (tab) {
                        0 -> DevicesScreen(m)
                        1 -> CameraScreen(m)
                        2 -> WifiScreen(m)
                        else -> ToolsScreen(m)
                    }
                }
            }
        }
    }
}
