package net.kdt.pojavlaunch.emcl

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import net.kdt.pojavlaunch.R
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class EmclActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EmclShareImport.handle(this, intent)
        setContent { EmclApp() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        EmclShareImport.handle(this, intent)
    }
}

enum class Page(val label: String, val icon: ImageVector) {
    HOME("首页", Icons.Filled.Home),
    RESOURCE("资源", Icons.Filled.KeyboardArrowDown),
    VERSION("版本", Icons.Filled.List),
    SETTINGS("设置", Icons.Filled.Settings),
    ABOUT("关于", Icons.Filled.Info)
}

private val EmclBlue = Color(0xFF2F7FD1)
private val EmclDeep = Color(0xFF0B2B52)
private val EmclLight = Color(0xFFF2F7FD)

@Composable
fun EmclApp() {
    var page by remember { mutableStateOf(Page.HOME) }
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = EmclBlue,
            onPrimary = Color.White,
            background = EmclLight,
            surface = Color.White,
            onSurface = Color(0xFF14283B)
        )
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().background(EmclLight)) {
            val wide = maxWidth >= 900.dp
            if (wide) {
                Row(Modifier.fillMaxSize().systemBarsPadding()) {
                    NavigationRail(
                        containerColor = Color.White,
                        modifier = Modifier.fillMaxHeight().width(190.dp)
                    ) {
                        Spacer(Modifier.height(12.dp))
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                                .background(EmclBlue),
                            contentAlignment = Alignment.Center
                        ) { Text("E", color = Color.White, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.height(18.dp))
                        Page.entries.forEach { p ->
                            NavigationRailItem(
                                selected = page == p,
                                onClick = { page = p },
                                icon = { Icon(p.icon, contentDescription = p.label) },
                                label = { Text(p.label, fontSize = 12.sp) },
                                alwaysShowLabel = true
                            )
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        PageContent(page, Modifier.fillMaxSize())
                    }
                }
            } else {
                Scaffold(
                    containerColor = EmclLight,
                    bottomBar = {
                        NavigationBar(containerColor = Color.White) {
                            Page.entries.forEach { p ->
                                NavigationBarItem(
                                    selected = page == p,
                                    onClick = { page = p },
                                    icon = { Icon(p.icon, contentDescription = p.label) },
                                    label = { Text(p.label, fontSize = 10.sp) }
                                )
                            }
                        }
                    }
                ) { padding ->
                    Box(Modifier.padding(padding).fillMaxSize()) {
                        PageContent(page, Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

@Composable
fun PageContent(page: Page, modifier: Modifier = Modifier) {
    when (page) {
        Page.HOME -> HomePage(modifier)
        Page.RESOURCE -> ResourcePage(modifier)
        Page.VERSION -> VersionPage(modifier)
        Page.SETTINGS -> SettingsPage(modifier)
        Page.ABOUT -> AboutPage(modifier)
    }
}

@Composable
fun PageHeader(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp)) {
        Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = EmclDeep)
        Text(subtitle, fontSize = 12.sp, color = Color(0xFF60758C))
    }
}

@Composable
fun HomePage(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val holiday = remember { HolidayDetector.current() }
    val preset = remember { HolidayPreferences.get(context) }
    val customPath = remember { HolidayPreferences.customPath(context) }
    val customBitmap = remember(customPath) {
        customPath?.let { p -> File(p).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.absolutePath)?.asImageBitmap() } }
    }
    val holidayImageId = when (preset) {
        "auto" -> holiday?.id
        "default" -> null
        else -> preset
    }
    val imageRes = HolidayDetector.imageFor(holidayImageId) ?: R.drawable.home_panorama
    val memorial = holiday?.memorial == true && preset != "default"
    var showHolidayDialog by remember { mutableStateOf(false) }
    var modCount by remember { mutableStateOf(0) }
    var versionCount by remember { mutableStateOf(0) }
    var activeVersion by remember { mutableStateOf<String?>(null) }
    var javaReady by remember { mutableStateOf(false) }
    var announcements by remember { mutableStateOf<List<EmclAnnouncement>>(emptyList()) }
    var latestUpdate by remember { mutableStateOf<EmclUpdate?>(null) }
    var accountName by remember { mutableStateOf("Player") }

    // 从系统文件管理器分享/打开 .jar 返回启动器时，刷新首页的模组计数。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                modCount = installedModFiles(context).size
                versionCount = installedVersionIds(context).size
                activeVersion = selectedVersion(context) ?: installedVersionIds(context).firstOrNull()
                accountName = EmclAccount.displayName(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == EmclShareImport.ACTION_MOD_IMPORTED) {
                    modCount = installedModFiles(context).size
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(EmclShareImport.ACTION_MOD_IMPORTED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    LaunchedEffect(Unit) {
        modCount = installedModFiles(context).size
        versionCount = installedVersionIds(context).size
        activeVersion = selectedVersion(context) ?: installedVersionIds(context).firstOrNull()
        javaReady = PojavBridge.javaRuntimePresent(context as AppCompatActivity)
        accountName = EmclAccount.displayName(context)
        announcements = EmclRemote.announcements()
        latestUpdate = EmclRemote.latestUpdate()
    }

    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 28.dp)) {
        if (holiday != null) {
            item { HolidayBanner(holiday) { showHolidayDialog = true } }
        }
        item {
            Box(
                Modifier.fillMaxWidth().height(330.dp).padding(horizontal = 18.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(22.dp))
            ) {
                if (customBitmap != null) {
                    Image(
                        bitmap = customBitmap,
                        contentDescription = "自定义首页背景",
                        contentScale = ContentScale.Crop,
                        colorFilter = if (memorial) androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                            androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }
                        ) else null,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(imageRes),
                        contentDescription = if (holiday != null) "${holiday.name}背景" else "Minecraft panorama",
                        contentScale = ContentScale.Crop,
                        colorFilter = if (memorial) androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                            androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }
                        ) else null,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0x88071522), Color(0xDD071522))
                        )
                    )
                )
                Column(
                    Modifier.align(Alignment.BottomStart).padding(24.dp)
                ) {
                    Text(holiday?.let { "${it.dateLabel} · ${it.name}" } ?: "MINECRAFT / JAVA EDITION",
                        color = Color(0xFFB9DDF7), fontSize = 11.sp)
                    Text(holiday?.greeting ?: "世界，等你出发。", color = Color.White, fontSize = 30.sp,
                        fontWeight = FontWeight.Bold)
                    if (holiday != null) {
                        Text(holiday.note, color = Color(0xFFD8E5EF), fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            val version = selectedVersion(context) ?: installedVersionIds(context).firstOrNull()
                            if (version == null) {
                                Toast.makeText(context, "请先在版本管理中安装游戏版本", Toast.LENGTH_SHORT).show()
                            } else {
                                Thread {
                                    try {
                                        PojavBridge.launch(context as AppCompatActivity, version)
                                    } catch (e: Throwable) {
                                        (context as? android.app.Activity)?.runOnUiThread {
                                            Toast.makeText(context, "启动失败：" + e.message, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }.start()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmclBlue),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) { Text("启动游戏", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                    Text(
                        if (activeVersion == null) "当前未安装游戏版本"
                        else "已安装 $activeVersion · " + if (javaReady) "Java 运行时就绪" else "Java 运行时缺失",
                        color = Color(0xFFB9C9D9), fontSize = 11.sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard(modCount.toString(), "已安装模组", Modifier.weight(1f))
                StatCard(versionCount.toString(), "已下载版本", Modifier.weight(1f))
                StatCard(if (javaReady) "就绪" else "缺失", "Java 运行时", Modifier.weight(1f))
            }
        }
        item {
            SectionTitle("快捷入口")
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickCard("版本管理", "下载游戏版本", Icons.Filled.List, Modifier.weight(1f))
                QuickCard("资源管理", "模组 · 光影", Icons.Filled.KeyboardArrowDown, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickCard("账户管理", accountName, Icons.Filled.Person, Modifier.weight(1f))
                QuickCard("联机服务器", "推荐 · 状态", Icons.Filled.Star, Modifier.weight(1f))
            }
        }
        item {
            SectionTitle("启动器公告")
            val list = announcements.take(3)
            if (list.isEmpty()) {
                Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("欢迎使用 EMCL Android", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("正在获取官网公告…", fontSize = 11.sp,
                            color = Color(0xFF60758C), modifier = Modifier.padding(top = 4.dp))
                    }
                }
            } else {
                list.forEach { a ->
                    Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(a.title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(a.body, fontSize = 11.sp, color = Color(0xFF60758C),
                                modifier = Modifier.padding(top = 4.dp), maxLines = 3,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        latestUpdate?.let { u ->
            item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("最新 Android 版本：${u.version}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("前往官网下载更新", fontSize = 11.sp, color = EmclBlue,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
    if (showHolidayDialog && holiday != null) {
        HolidayDialog(holiday) { showHolidayDialog = false }
    }
}

@Composable
fun HolidayBanner(holiday: HolidayDetector.Holiday, onClick: () -> Unit) {
    val container = if (holiday.memorial) Color(0xFF2C2C2C) else EmclDeep
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = container)
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(9.dp))
                    .background(if (holiday.memorial) Color(0xFF555555) else Color(0x33FFFFFF)),
                contentAlignment = Alignment.Center
            ) { Text(holiday.icon, color = Color.White, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(holiday.greeting, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("${holiday.dateLabel} · ${holiday.name}", color = Color(0xFFB9C9D9), fontSize = 10.sp)
            }
            Icon(Icons.Filled.KeyboardArrowRight, contentDescription = "查看节日", tint = Color.White)
        }
    }
}

@Composable
fun HolidayDialog(holiday: HolidayDetector.Holiday, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(holiday.name, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("${holiday.dateLabel} · ${holiday.greeting}", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                Text(holiday.note, fontSize = 12.sp, color = Color(0xFF60758C))
                if (holiday.memorial) {
                    Spacer(Modifier.height(10.dp))
                    Text("1937 年 12 月 13 日，南京沦陷，三十万同胞惨遭杀戮。昭昭前事，惕惕后人。铭记历史，缅怀遇难同胞，珍爱和平。",
                        fontSize = 12.sp, color = Color(0xFF444444))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了") }
        }
    )
}

@Composable
fun StatCard(value: String, label: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(label, fontSize = 10.sp, color = Color(0xFF60758C))
        }
    }
}

@Composable
fun QuickCard(title: String, desc: String, icon: ImageVector, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = EmclBlue, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                Text(desc, fontSize = 10.sp, color = Color(0xFF60758C), maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = EmclDeep,
        modifier = Modifier.padding(start = 20.dp, top = 22.dp, bottom = 8.dp))
}

@Composable
fun ResourcePage(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("sodium") }
    var hits by remember { mutableStateOf<List<ModHit>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var installing by remember { mutableStateOf<Set<String>>(emptySet()) }
    var status by remember { mutableStateOf("") }
    var installedCount by remember { mutableStateOf(0) }
    var installedMods by remember { mutableStateOf<List<File>>(emptyList()) }

    fun refreshInstalled() {
        val files = installedModFiles(context)
        installedCount = files.size
        installedMods = files
    }

    val modImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val name = (context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
                    }) ?: "imported-mod.jar"
                    val safeName = File(name).name.ifBlank { "imported-mod.jar" }
                    val dir = File(context.getExternalFilesDir(null), ".minecraft/mods").apply { mkdirs() }
                    val target = File(dir, if (safeName.endsWith(".jar")) safeName else "$safeName.jar")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("无法读取文件")
                    refreshInstalled()
                    status = "已导入 ${target.name}"
                }.onFailure { status = "导入失败：${it.message}" }
            }
        }
    }

    fun doSearch() {
        if (loading) return
        scope.launch {
            loading = true
            status = ""
            runCatching { searchMods(query) }
                .onSuccess { hits = it; status = "找到 ${it.size} 个结果" }
                .onFailure { status = "加载失败：${it.message}" }
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        refreshInstalled()
        loading = true
        runCatching { searchMods("sodium") }
            .onSuccess { hits = it; status = "已加载推荐模组" }
            .onFailure { status = "加载失败：${it.message}" }
        loading = false
    }

    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            PageHeader("资源", "Modrinth 实时搜索 · 已安装 $installedCount 个模组")
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("搜索模组，如 sodium", fontSize = 12.sp) }
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { doSearch() },
                    enabled = !loading,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier.height(54.dp)
                ) { Text(if (loading) "搜索中" else "搜索", fontSize = 12.sp) }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { modImporter.launch(arrayOf("application/java-archive", "application/zip", "*/*")) },
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.height(54.dp)
                ) { Text("导入", fontSize = 12.sp) }
            }
        }
        if (loading && hits.isEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("正在从 Modrinth 获取…", fontSize = 11.sp, color = Color(0xFF60758C))
                }
            }
        }
        if (status.isNotEmpty()) {
            item {
                Text(status, fontSize = 10.sp, color = Color(0xFF60758C),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            }
        }
        if (installedMods.isNotEmpty()) {
            item { SectionTitle("已安装模组") }
            items(installedMods) { file ->
                Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 3.dp),
                    shape = RoundedCornerShape(12.dp)) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        val disabled = file.name.endsWith(".disabled")
                        Text(file.name.removeSuffix(".disabled"), fontSize = 12.sp, modifier = Modifier.weight(1f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = {
                            val targetName = if (disabled) file.name.removeSuffix(".disabled") else "${file.name}.disabled"
                            runCatching { file.renameTo(File(file.parentFile, targetName)) }
                            refreshInstalled()
                            status = if (disabled) "已启用 ${file.name.removeSuffix(".disabled")}" else "已禁用 ${file.name}"
                        }) { Text(if (disabled) "启用" else "禁用", fontSize = 11.sp) }
                        TextButton(onClick = {
                            runCatching { file.delete() }
                            refreshInstalled()
                            status = "已删除 ${file.name}"
                        }) { Text("删除", fontSize = 11.sp) }
                    }
                }
            }
        }
        items(hits) { item ->
            Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 5.dp),
                shape = RoundedCornerShape(15.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(EmclBlue),
                            contentAlignment = Alignment.Center) {
                            Text(item.title.take(1), color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("by ${item.author}", fontSize = 10.sp, color = Color(0xFF60758C))
                        }
                        if (item.categories.isNotEmpty()) {
                            AssistChip(onClick = {}, label = { Text(item.categories.first(), fontSize = 10.sp) })
                        }
                    }
                    Text(item.description, fontSize = 11.sp, color = Color(0xFF52687D),
                        modifier = Modifier.padding(top = 10.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${formatCount(item.downloads)} 次下载", fontSize = 10.sp,
                            color = Color(0xFF60758C), modifier = Modifier.weight(1f))
                        Button(
                            onClick = {
                                if (item.id in installing) return@Button
                                installing = installing + item.id
                                scope.launch {
                                    runCatching { installMod(context, item) }
                                        .onSuccess {
                                            status = "已安装 ${it.name}"
                                            refreshInstalled()
                                            Toast.makeText(context, "已安装 ${it.name}", Toast.LENGTH_SHORT).show()
                                        }
                                        .onFailure {
                                            status = "安装失败：${it.message}"
                                            Toast.makeText(context, "安装失败", Toast.LENGTH_SHORT).show()
                                        }
                                    installing = installing - item.id
                                }
                            },
                            enabled = item.id !in installing,
                            contentPadding = PaddingValues(horizontal = 18.dp)
                        ) { Text(if (item.id in installing) "下载中" else "安装", fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

fun formatCount(n: Long): String {
    return when {
        n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000.0)
        n >= 1_000 -> String.format("%.1fK", n / 1_000.0)
        else -> n.toString()
    }
}

@Composable
fun VersionPage(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var versions by remember { mutableStateOf<List<GameVersion>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }
    var installed by remember { mutableStateOf(installedVersionIds(context)) }
    var installing by remember { mutableStateOf<Set<String>>(emptySet()) }
    var installProgress by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(selectedVersion(context)) }
    var filter by remember { mutableStateOf("") }

    fun load() {
        scope.launch {
            loading = true
            status = ""
            installed = installedVersionIds(context)
            runCatching { fetchGameVersions() }
                .onSuccess {
                    versions = (it.filter { v -> v.type == "release" } + it.filter { v -> v.type != "release" }).take(200)
                    status = "已获取 ${it.size} 个版本"
                }
                .onFailure { status = "版本清单加载失败：${it.message}" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    LaunchedEffect(selected) {
        val id = selected ?: return@LaunchedEffect
        if (id.contains("fabric", ignoreCase = true) && !id.contains("quilt", ignoreCase = true)) {
            val mc = id.split("-").lastOrNull { it.matches(Regex("\\d+\\.\\d+(\\.\\d+)?")) }
            if (mc != null) {
                runCatching { installFabricApi(context, mc) }
                    .onSuccess { status = "Fabric API 已就绪：${it.name}" }
                    .onFailure { status = "Fabric API 下载失败：${it.message}" }
            }
        }
    }

    // 本地安装的 Forge/NeoForge/Quilt 等版本通常不在 Mojang 清单里；始终把它们置顶显示，否则装完无法选中。
    val installedOnly = installed
        .filter { id -> versions.none { it.id == id } }
        .sorted()
        .map { GameVersion(it, "installed", "") }

    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            OutlinedButton(
                onClick = { context.startActivity(Intent(context, EmclLoaderActivity::class.java)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp)
            ) { Text("加载器安装（Fabric / Forge / OptiFine）", fontSize = 12.sp) }
        }
        item {
            PageHeader("版本管理", "Mojang 版本清单 · api.emcl.life")
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(status, fontSize = 10.sp, color = Color(0xFF60758C), modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { load() }, enabled = !loading) {
                    Text(if (loading) "加载中" else "刷新清单", fontSize = 11.sp)
                }
            }
        }
        item {
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                singleLine = true,
                placeholder = { Text("筛选版本，如 1.7.10", fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp)
            )
        }
        if (installProgress.isNotEmpty()) {
            item {
                Text(installProgress, fontSize = 10.sp, color = EmclBlue,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            }
        }
        if (loading && versions.isEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(30.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("正在获取版本清单…", fontSize = 11.sp)
                }
            }
        }
        items((installedOnly + versions).filter {
            val f = filter.replace('。', '.').replace('．', '.')
            f.isBlank() || it.id.contains(f, ignoreCase = true)
        }) { v ->
            Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(v.id, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(Modifier.width(8.dp))
                            AssistChip(
                                onClick = {},
                                label = { Text(if (v.type == "release") "正式版" else if (v.type == "snapshot") "快照" else if (v.type == "installed") "已安装" else v.type, fontSize = 9.sp) }
                            )
                        }
                        Text(if (v.releaseTime.isNotBlank()) v.releaseTime.take(10) else "本地已安装版本", fontSize = 10.sp, color = Color(0xFF60758C))
                    }
                    if (v.id in installed) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = {
                                    setSelectedVersion(context, v.id)
                                    selected = v.id
                                },
                                enabled = selected != v.id,
                                contentPadding = PaddingValues(horizontal = 12.dp)
                            ) {
                                Text(if (selected == v.id) "使用中" else "使用", fontSize = 10.sp)
                            }
                            IconButton(onClick = {
                                val dir = File(context.getExternalFilesDir(null), ".minecraft/versions/${v.id}")
                                dir.deleteRecursively()
                                val remaining = installedVersionIds(context)
                                installed = remaining
                                if (selected == v.id) {
                                    val next = remaining.firstOrNull()
                                    if (next != null) {
                                        setSelectedVersion(context, next)
                                        selected = next
                                    } else {
                                        context.getSharedPreferences("emcl", 0).edit()
                                            .remove("selectedVersion").apply()
                                        selected = null
                                    }
                                }
                                status = "已删除 ${v.id}"
                            }) {
                                Icon(Icons.Filled.Delete, contentDescription = "删除版本",
                                    tint = Color(0xFFB45353))
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                if (v.id.isEmpty() || v.id in installing) return@Button
                                installing = installing + v.id
                                scope.launch {
                                    runCatching {
                                        installVersion(context, v.id) { msg ->
                                            installProgress = msg
                                        }
                                    }
                                        .onSuccess {
                                            installed = installedVersionIds(context)
                                            setSelectedVersion(context, v.id)
                                            selected = v.id
                                            status = "已安装并选中 ${v.id}"
                                            installProgress = ""
                                        }
                                        .onFailure {
                                            status = "安装失败：${it.message}"
                                            installProgress = ""
                                        }
                                    installing = installing - v.id
                                }
                            },
                            enabled = v.id !in installing,
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Text(if (v.id in installing) "安装中" else "安装", fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsPage(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var holidayPreset by remember { mutableStateOf(HolidayPreferences.get(context)) }
    var customPath by remember { mutableStateOf(HolidayPreferences.customPath(context)) }
    val customImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val target = File(context.filesDir, "custom_home_bg.img")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                } ?: error("无法读取图片")
                HolidayPreferences.setCustomPath(context, target.absolutePath)
                customPath = target.absolutePath
            }
        }
    }
    var javaReady by remember { mutableStateOf(PojavBridge.javaRuntimePresent(context as AppCompatActivity)) }
    val scope = rememberCoroutineScope()
    var update by remember { mutableStateOf<EmclUpdate?>(null) }
    var updateState by remember { mutableStateOf("") }
    var accounts by remember { mutableStateOf(EmclAccounts.list(context)) }
    var selectedAccountId by remember { mutableStateOf(EmclAccounts.selected(context).id) }
    var accountName by remember { mutableStateOf(EmclAccounts.displayName(context)) }
    var accountSaved by remember { mutableStateOf("") }
    var runtimeStatus by remember { mutableStateOf("") }
    var runtimeBusy by remember { mutableStateOf(false) }
    var tpServer by remember { mutableStateOf(EmclThirdParty.server(context) ?: "https://littleskin.cn/api/yggdrasil") }
    var tpUser by remember { mutableStateOf("") }
    var tpPassword by remember { mutableStateOf("") }
    var tpStatus by remember { mutableStateOf("") }
    fun reloadAccounts() {
        accounts = EmclAccounts.list(context)
        selectedAccountId = EmclAccounts.selected(context).id
        accountName = EmclAccounts.displayName(context)
    }
    val microsoftLogin = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            reloadAccounts()
            accountSaved = "微软账户已登录：$accountName"
        }
    }
    LaunchedEffect(Unit) { update = EmclRemote.latestUpdate() }
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 28.dp)) {
        item { PageHeader("设置", "目录、Java 运行时、多账户与主题") }
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(18.dp)) {
                    SettingRow("Java 运行时", if (javaReady) "Java 17/21 已就绪" else "仅内置 Java 8")
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    SettingRow("游戏目录", "/storage/emulated/0/EMCL")
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    SettingRow("最大内存", "2048 MB")
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    SettingRow("版本隔离", "开启")
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(18.dp)) {
                    Text("Java 运行时下载", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = EmclDeep)
                    Text("从 api.emcl.life 下载 Java 17 / Java 21；Java 8 仍内置在安装包中。首次启动对应版本时会自动下载。",
                        fontSize = 11.sp, color = Color(0xFF60758C), modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
                    Text("已安装：" + EmclRuntime.describe(context), fontSize = 11.sp, color = EmclDeep,
                        modifier = Modifier.padding(bottom = 6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !runtimeBusy,
                            onClick = {
                                runtimeBusy = true
                                runtimeStatus = "正在准备 Java 17…"
                                scope.launch {
                                    runCatching {
                                        withContext(Dispatchers.IO) {
                                            EmclRuntime.ensure(context, 17) { msg ->
                                                android.os.Handler(android.os.Looper.getMainLooper()).post { runtimeStatus = msg }
                                            }
                                        }
                                    }.onSuccess {
                                        javaReady = PojavBridge.javaRuntimePresent(context as AppCompatActivity)
                                        runtimeStatus = "Java 17 已下载并安装"
                                    }.onFailure {
                                        runtimeStatus = "下载失败：${it.message}"
                                    }
                                    runtimeBusy = false
                                }
                            }
                        ) { Text("下载 Java 17", fontSize = 12.sp) }
                        OutlinedButton(
                            enabled = !runtimeBusy,
                            onClick = {
                                runtimeBusy = true
                                runtimeStatus = "正在准备 Java 21…"
                                scope.launch {
                                    runCatching {
                                        withContext(Dispatchers.IO) {
                                            EmclRuntime.ensure(context, 21) { msg ->
                                                android.os.Handler(android.os.Looper.getMainLooper()).post { runtimeStatus = msg }
                                            }
                                        }
                                    }.onSuccess {
                                        javaReady = PojavBridge.javaRuntimePresent(context as AppCompatActivity)
                                        runtimeStatus = "Java 21 已下载并安装"
                                    }.onFailure {
                                        runtimeStatus = "下载失败：${it.message}"
                                    }
                                    runtimeBusy = false
                                }
                            }
                        ) { Text("下载 Java 21", fontSize = 12.sp) }
                    }
                    if (runtimeStatus.isNotEmpty()) {
                        Text(runtimeStatus, fontSize = 11.sp, color = EmclBlue,
                            modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)) {
                Text("节日主页图片", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = EmclDeep,
                    modifier = Modifier.padding(top = 8.dp))
                Text("按本机日期自动切换节日图片，也可以固定选择一张。", fontSize = 11.sp,
                    color = Color(0xFF60758C), modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(HolidayDetector.presets) { p ->
                        Column(
                            Modifier.width(120.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (holidayPreset == p.id) Color(0xFFE3F0FF) else Color.White)
                                .clickable {
                                    holidayPreset = p.id
                                    HolidayPreferences.set(context, p.id)
                                }
                                .padding(5.dp)
                        ) {
                            Image(
                                painter = painterResource(p.imageRes),
                                contentDescription = p.label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Text(p.label, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                color = if (holidayPreset == p.id) EmclBlue else Color(0xFF40566D),
                                modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("自定义首页背景", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = EmclDeep)
                    Text(if (customPath != null) "已选择本地图片；首页优先显示它。" else "可选择任意本地图片作为首页背景。",
                        fontSize = 11.sp, color = Color(0xFF60758C), modifier = Modifier.padding(top = 4.dp))
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { customImagePicker.launch(arrayOf("image/*")) }) { Text("选择图片", fontSize = 12.sp) }
                        if (customPath != null) {
                            TextButton(onClick = {
                                File(customPath ?: "").delete()
                                HolidayPreferences.setCustomPath(context, null)
                                customPath = null
                            }) { Text("删除自定义图片", fontSize = 12.sp) }
                        }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(18.dp)) {
                    val msName = EmclAccount.microsoftName(context)
                    val currentAccount = accounts.firstOrNull { it.id == selectedAccountId } ?: EmclAccounts.selected(context)
                    Text("账户", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("当前账户：${currentAccount.display}",
                        fontSize = 11.sp, color = Color(0xFF60758C),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Text("已保存 ${accounts.size} 个账户；启动游戏时使用当前选中的账户。",
                        fontSize = 10.sp, color = Color(0xFF60758C),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    accounts.forEach { acc ->
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(acc.display, fontSize = 12.sp,
                                    fontWeight = if (acc.id == selectedAccountId) FontWeight.Bold else FontWeight.Normal)
                                if (acc.id == selectedAccountId) {
                                    Text("当前使用", fontSize = 9.sp, color = EmclBlue)
                                }
                            }
                            if (acc.id != selectedAccountId) {
                                TextButton(onClick = {
                                    EmclAccounts.select(context, acc.id)
                                    reloadAccounts()
                                    accountSaved = "已切换到：${acc.name}"
                                }) { Text("使用", fontSize = 11.sp) }
                            }
                            TextButton(onClick = {
                                EmclAccounts.remove(context, acc.id)
                                reloadAccounts()
                                accountSaved = "已移除账户：${acc.name}"
                            }) { Text("删除", fontSize = 11.sp, color = Color(0xFFB45353)) }
                        }
                    }
                    OutlinedTextField(
                        value = accountName,
                        onValueChange = { accountName = it },
                        singleLine = true,
                        label = { Text("离线用户名", fontSize = 11.sp) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = {
                            EmclAccounts.addOffline(context, accountName)
                            reloadAccounts()
                            accountSaved = "已保存并切换到离线账户：$accountName"
                        }) { Text("保存离线账户", fontSize = 12.sp) }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            microsoftLogin.launch(Intent(context, EmclMicrosoftLoginActivity::class.java))
                        }) { Text("微软登录", fontSize = 12.sp) }
                        if (currentAccount.type == "microsoft") {
                            TextButton(onClick = {
                                EmclAccounts.remove(context, currentAccount.id)
                                reloadAccounts()
                                accountSaved = "已移除微软账户"
                            }) { Text("移除微软账户", fontSize = 11.sp) }
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Text("第三方登录（LittleSkin / 自定义 Yggdrasil）",
                        fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    OutlinedTextField(
                        value = tpServer,
                        onValueChange = { tpServer = it },
                        singleLine = true,
                        label = { Text("认证服务器地址", fontSize = 10.sp) },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                    )
                    OutlinedTextField(
                        value = tpUser,
                        onValueChange = { tpUser = it },
                        singleLine = true,
                        label = { Text("邮箱 / 用户名", fontSize = 10.sp) },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                    )
                    OutlinedTextField(
                        value = tpPassword,
                        onValueChange = { tpPassword = it },
                        singleLine = true,
                        label = { Text("密码", fontSize = 10.sp) },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = {
                            scope.launch {
                                tpStatus = "第三方登录中…"
                                runCatching { EmclThirdParty.login(context, tpServer, tpUser, tpPassword) }
                                    .onSuccess {
                                        reloadAccounts()
                                        accountSaved = "第三方账户已登录：$accountName"
                                        tpStatus = "登录成功"
                                    }
                                    .onFailure { tpStatus = "登录失败：${it.message}" }
                            }
                        }) { Text("第三方登录", fontSize = 12.sp) }
                        if (tpStatus.isNotEmpty()) {
                            Text(tpStatus, fontSize = 11.sp, color = EmclBlue,
                                modifier = Modifier.padding(start = 10.dp))
                        }
                    }
                    if (EmclThirdParty.server(context) != null) {
                        Text("当前第三方服务器：${EmclThirdParty.server(context)}",
                            fontSize = 10.sp, color = Color(0xFF60758C),
                            modifier = Modifier.padding(top = 4.dp))
                    }
                    if (accountSaved.isNotEmpty()) {
                        Text(accountSaved, fontSize = 11.sp, color = EmclBlue,
                            modifier = Modifier.padding(top = 6.dp))
                    }
                    Text("可同时保存离线、微软和第三方账户；启动游戏时使用列表里选中的账户。",
                        fontSize = 10.sp, color = Color(0xFF60758C),
                        modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        item {
            val u = update
            Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(18.dp)) {
                    Text("应用更新", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        if (u == null) "正在检查官网更新…"
                        else "官网最新版本：${u.version}",
                        fontSize = 11.sp, color = Color(0xFF60758C),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    if (u != null) {
                        if (updateState.isNotEmpty()) {
                            Text(updateState, fontSize = 11.sp, color = EmclBlue,
                                modifier = Modifier.padding(top = 6.dp))
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    updateState = "下载更新中…"
                                    runCatching {
                                        val file = EmclRemote.downloadUpdate(context, u)
                                        updateState = "下载完成，正在打开安装器…"
                                        EmclRemote.installUpdate(context, file)
                                    }.onFailure {
                                        updateState = "更新失败：${it.message}"
                                    }
                                }
                            },
                            modifier = Modifier.padding(top = 10.dp)
                        ) { Text("下载并安装更新", fontSize = 12.sp) }
                    } else {
                        TextButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://www.emcl.life/download.html"))
                                )
                            },
                            contentPadding = PaddingValues(0.dp)
                        ) { Text("打开官网下载页", fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingRow(title: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value, fontSize = 12.sp, color = Color(0xFF60758C))
    }
}

@Composable
fun AboutPage(modifier: Modifier = Modifier) {
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 28.dp)) {
        item { PageHeader("关于与鸣谢", "EMCL Android 1.4.0") }
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text("EMCL", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = EmclDeep)
                    Text("Enderman MineCraft Launcher", fontSize = 12.sp, color = EmclBlue)
                    Text("面向 Android 的原生 Minecraft Java 版启动器，界面参考 PCL2 的信息层级与操作路径。",
                        fontSize = 11.sp, color = Color(0xFF60758C), modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(18.dp)) {
                    Text("鸣谢", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Credit("DeepSeek Harness", "第一开发者")
                    Credit("MC_Enderman7810", "第二开发者")
                    Credit("szy", "第二开发者")
                    Credit("PCL2", "设计参考")
                    Credit("Mojang Studios", "游戏与认证")
                }
            }
        }
    }
}

@Composable
fun Credit(name: String, role: String) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(EmclBlue),
            contentAlignment = Alignment.Center) {
            Text(name.take(1), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Text(name, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(role, fontSize = 10.sp, color = Color(0xFF60758C))
    }
}

fun selectedVersion(context: android.content.Context): String? =
    context.getSharedPreferences("emcl", 0).getString("selectedVersion", null)

fun setSelectedVersion(context: android.content.Context, version: String) {
    context.getSharedPreferences("emcl", 0).edit().putString("selectedVersion", version).apply()
}
