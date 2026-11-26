package io.github.autoclicker

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as ClickerApp
        setContent { MaterialTheme { SettingsScreen(app) } }
        ClickService.instance?.showOverlay()
    }
    @Composable private fun SettingsScreen(app: ClickerApp) {
        val scope = rememberCoroutineScope()
        val config by app.settings.overlay.collectAsState(initial = null)
        val status by ClickService.status.collectAsState()
        var interval by remember { mutableStateOf("500") }
        var duration by remember { mutableStateOf("60") }
        var repeats by remember { mutableStateOf("0") }
        var showAdd by remember { mutableStateOf(true) }
        var showRemove by remember { mutableStateOf(true) }
        var loaded by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("") }
        LaunchedEffect(config) { if (!loaded && config != null) { val c=config!!; interval=c.interval.toString(); duration=c.duration.toString(); repeats=c.repeats.toString(); showAdd=c.showAdd; showRemove=c.showRemove; loaded=true } }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("悬浮连点器", style=MaterialTheme.typography.headlineMedium)
            Text("状态：$status")
            Text("启用服务后会显示悬浮球和点击点。点击悬浮球打开控制中心，拖动玻璃圆点设置位置。")
            Button(onClick={ if (ClickService.instance == null) startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) else { ClickService.instance?.showOverlay(); moveTaskToBack(true) } }, Modifier.fillMaxWidth()) { Text(if (ClickService.instance == null) "开启无障碍服务" else "打开悬浮窗") }
            OutlinedButton(onClick={ startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, Modifier.fillMaxWidth()) { Text("无障碍服务设置") }
            HorizontalDivider()
            Text("点击设置", style=MaterialTheme.typography.titleLarge)
            OutlinedTextField(interval, { interval=it }, Modifier.fillMaxWidth(), label={Text("每次点击后等待（毫秒）")}, singleLine=true)
            OutlinedTextField(duration, { duration=it }, Modifier.fillMaxWidth(), label={Text("按住时长（毫秒）")}, singleLine=true)
            OutlinedTextField(repeats, { repeats=it }, Modifier.fillMaxWidth(), label={Text("循环次数（0 表示无限）")}, singleLine=true)
            Text("悬浮菜单按钮", style=MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) { Text("显示添加按钮 ＋"); Switch(checked=showAdd, onCheckedChange={showAdd=it}) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) { Text("显示删除按钮 －"); Switch(checked=showRemove, onCheckedChange={showRemove=it}) }
            Button(onClick={
                val i=interval.toLongOrNull(); val d=duration.toLongOrNull(); val r=repeats.toIntOrNull()
                if (i == null || i !in 20..3600000 || d == null || d !in 1..60000 || r == null || r < 0) message="请输入有效数值：等待 20–3600000 毫秒，按住 1–60000 毫秒，循环为非负整数。"
                else scope.launch { app.settings.saveOverlay(OverlayConfig(i,d,r,showAdd,showRemove)); ClickService.instance?.reloadMenu(); message="设置已保存，下次开始时生效" }
            }, Modifier.fillMaxWidth()) { Text("保存设置") }
            Text("拖动悬浮球可移动到屏幕边缘；点击悬浮球展开控制中心。控制中心可开始、暂停、停止及管理点击点。")
            Text("运行时圆点仍可见，并让点击穿过圆点；停止后可再次拖动。更换屏幕方向或目标页面布局后请检查点击位置。")
            if(message.isNotEmpty()) Text(message, color=MaterialTheme.colorScheme.primary)
        }
    }
}
