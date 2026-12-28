package com.tombytee.fetchup

import android.Manifest
import android.app.NotificationManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.*

private val DownloadIcon = ImageVector.Builder("Download", 24.dp, 24.dp, 24f, 24f).apply {
    path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
        moveTo(12f, 3f); lineTo(12f, 15f)
        moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f)
        moveTo(5f, 21f); lineTo(19f, 21f)
    }
}.build()

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        setContent { Root() }
    }
}

@Composable
fun Root() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", 0) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var tab by remember { mutableIntStateOf(0) }
    var theme by remember { mutableStateOf(prefs.getString("theme", "System")!!) }
    var auto by remember { mutableStateOf(prefs.getBoolean("auto", true)) }
    var query by remember { mutableStateOf("") }
    var recent by remember { mutableStateOf(prefs.getString("recent", "")!!.split(",").filter { it.isNotEmpty() }) }
    var list by remember { mutableStateOf<List<Release>?>(null) }
    var picked by remember { mutableStateOf<Release?>(null) }
    var loading by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<Pair<Release, Asset>?>(null) }
    var updateText by remember { mutableStateOf("Version ${BuildConfig.VERSION_NAME}") }
    var checking by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    val downloads by Store.items.collectAsState()

    fun load(input: String) {
        val repo = parseRepo(input)
        if (repo == null) { failure = "Enter owner/repository or a GitHub URL"; return }
        if (loading) return
        query = repo; loading = true; failure = null; list = null; picked = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { releases(repo) }
                list = result
                picked = result.firstOrNull { !it.pre } ?: result.firstOrNull()
                recent = (listOf(repo) + recent.filter { it != repo }).take(8)
                prefs.edit().putString("recent", recent.joinToString(",")).apply()
            } catch (e: Exception) { failure = e.message ?: "Could not reach GitHub" }
            loading = false
        }
    }

    fun check(notify: Boolean) {
        if (checking) return
        checking = true; updateText = "Checking for updates"
        scope.launch {
            try {
                update = withContext(Dispatchers.IO) { checkUpdate() }
                updateText = update?.let { "${it.first.tag} is available" } ?: "You are up to date (${BuildConfig.VERSION_NAME})"
                if (notify) update?.let {
                    context.getSystemService(NotificationManager::class.java)
                        .notify(2, notification(context, "FetchUp ${it.first.tag} is available"))
                }
            } catch (e: Exception) { updateText = "Update check failed: ${e.message}" }
            checking = false
        }
    }
    LaunchedEffect(Unit) { if (auto) check(true) }

    val dark = when (theme) { "Dark" -> true; "Light" -> false; else -> isSystemInDarkTheme() }
    val activity = context as ComponentActivity
    SideEffect {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val colors = if (dark) darkColorScheme(primary = Color(0xFF0A84FF), onPrimary = Color.White,
        background = Color.Black, surface = Color(0xFF1C1C1E), secondaryContainer = Color(0xFF2C3A4F))
    else lightColorScheme(primary = Color(0xFF007AFF), background = Color(0xFFF2F2F7),
        surface = Color.White, secondaryContainer = Color(0xFFDCEBFF))

    MaterialTheme(colorScheme = colors) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Box {
                AnimatedContent(tab, label = "tab", transitionSpec = { fadeIn() togetherWith fadeOut() }) { current ->
                    when (current) {
                        0 -> Screen("FetchUp") {
                            if (update != null) item {
                                Panel {
                                    Title("Update available: ${update!!.first.tag}")
                                    Button({ tab = 2 }) { Text("View update") }
                                }
                            }
                            item {
                                Panel {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
                                            shape = RoundedCornerShape(16.dp), placeholder = { Text("owner/repo or URL") },
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                            keyboardActions = KeyboardActions(onSearch = { load(query) }))
                                        Spacer(Modifier.width(8.dp))
                                        FilledTonalButton({
                                            val text = clipboard.getText()?.text?.trim()
                                            if (text.isNullOrEmpty()) failure = "Clipboard is empty"
                                            else { query = text; failure = null }
                                        }) { Text("Paste") }
                                    }
                                    Button({ load(query) }, Modifier.fillMaxWidth().height(50.dp), enabled = !loading) { Text("Get releases") }
                                    if (recent.isNotEmpty()) Chips {
                                        recent.forEach { r -> AssistChip({ load(r) }, { Text(r) }) }
                                    }
                                }
                            }
                            if (loading) item { Box(Modifier.fillMaxWidth(), Alignment.Center) { CircularProgressIndicator() } }
                            failure?.let { msg -> item { Panel { Text(msg, color = colors.error); TextButton({ load(query) }) { Text("Try again") } } } }
                            if (list?.isEmpty() == true) item { Panel { Title("No releases yet"); Text("This repository has not published a release.") } }
                            picked?.let { rel ->
                                item {
                                    Panel {
                                        Text(rel.tag, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                                        Text((if (rel.pre) "Pre-release, " else "") + "published ${rel.date}", color = Color.Gray)
                                        Chips {
                                            list.orEmpty().forEach { r -> FilterChip(r == rel, { picked = r }, { Text(r.tag) }) }
                                        }
                                        Text(rel.notes.ifBlank { "No release notes" },
                                            Modifier.clickable { expanded = !expanded },
                                            maxLines = if (expanded) Int.MAX_VALUE else 6)
                                    }
                                }
                                if (rel.assets.isEmpty()) item { Panel { Text("This release has no attached files.") } }
                                val best = rel.assets.maxOfOrNull { score(it.name) } ?: 0
                                items(rel.assets.sortedByDescending { score(it.name) }, key = { it.id }) { a ->
                                    Panel {
                                        Title(a.name)
                                        if (best >= 70 && score(a.name) == best) Text("Recommended for this device", color = colors.primary)
                                        val type = a.name.substringAfterLast('.', "file").uppercase()
                                        val abi = if (type == "APK") abiOf(a.name) ?: "architecture not stated" else ""
                                        Text("$type, ${sizeText(a.size)}, ${a.count} downloads\n$abi".trim(), color = Color.Gray)
                                        if (score(a.name) == 10) Text("Built for a different processor", color = colors.error)
                                        Button({ enqueue(context, a); tab = 1 }) { Text("Download") }
                                    }
                                }
                            }
                            item {
                                Text("This device: ${Build.SUPPORTED_ABIS.first()}, Android ${Build.VERSION.RELEASE}", color = Color.Gray)
                            }
                        }
                        1 -> Screen("Downloads") {
                            if (downloads.isEmpty()) item { Panel { Title("Nothing downloaded yet"); Text("Pick a file on Home to start.") } }
                            items(downloads, key = { it.id }) { DownloadCard(it) }
                        }
                        else -> Screen("Settings") {
                            item {
                                Panel {
                                    Title("Appearance")
                                    Chips {
                                        listOf("System", "Light", "Dark").forEach { t ->
                                            FilterChip(theme == t, { theme = t; prefs.edit().putString("theme", t).apply() }, { Text(t) })
                                        }
                                    }
                                }
                            }
                            item {
                                Panel {
                                    Title("App updates")
                                    Text(updateText)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Check when the app opens", Modifier.weight(1f))
                                        Switch(auto, { auto = it; prefs.edit().putBoolean("auto", it).apply() })
                                    }
                                    Button({ check(false) }, enabled = !checking) { Text("Check for updates") }
                                    update?.let { (rel, apk) ->
                                        Text(rel.notes)
                                        if (downloads.none { it.id == apk.id }) Button({ enqueue(context, apk) }) { Text("Download update") }
                                    }
                                }
                            }
                            update?.let { u -> downloads.find { it.id == u.second.id }?.let { item { DownloadCard(it) } } }
                            item {
                                Panel {
                                    Title("Storage")
                                    val root = Store.root(context)
                                    val used = remember(downloads) { root.walk().filter { it.isFile }.sumOf { it.length() } }
                                    Text("Downloads use ${sizeText(used)}\n${sizeText((root.parentFile ?: root).usableSpace)} free")
                                    TextButton({ downloads.filter { it.status != "RUNNING" }.forEach { send(context, "cancel", it.id) } }) {
                                        Text("Delete all inactive downloads")
                                    }
                                }
                            }
                            item { Panel { Title("About"); Text("FetchUp ${BuildConfig.VERSION_NAME}\ngithub.com/$OWN_REPO") } }
                        }
                    }
                }
                NavPill(tab, { tab = it }, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@Composable
fun Screen(title: String, content: LazyListScope.() -> Unit) {
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 130.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(title, fontSize = 34.sp, fontWeight = FontWeight.Bold) }
        content()
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface)
        .animateContentSize().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp), content = content)

@Composable
fun Title(text: String) = Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)

@Composable
fun Chips(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), content = content)

@Composable
fun DownloadCard(d: Dl) {
    val c = LocalContext.current
    Panel {
        Title(d.name)
        if (d.total > 0) LinearProgressIndicator({ (d.done.toFloat() / d.total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
        val state = d.status.lowercase().replaceFirstChar { it.uppercase() }
        Text("$state, ${sizeText(d.done)} of ${sizeText(d.total)}" + if (d.status == "RUNNING") ", ${sizeText(d.speed)}/s" else "", color = Color.Gray)
        if (d.error.isNotEmpty()) Text(d.error, color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (d.status) {
                "RUNNING" -> Button({ send(c, "pause", d.id) }) { Text("Pause") }
                "PAUSED" -> Button({ send(c, "run", d.id) }) { Text("Resume") }
                "FAILED" -> Button({ send(c, "run", d.id) }) { Text("Retry") }
                else -> Button({ install(c, d) }) { Text(if (d.name.endsWith(".apk", true)) "Install" else "Open") }
            }
            TextButton({ send(c, "cancel", d.id) }) { Text(if (d.status == "DONE") "Delete" else "Cancel") }
        }
    }
}

@Composable
fun NavPill(tab: Int, select: (Int) -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val x by animateDpAsState(96.dp * tab, spring(dampingRatio = 0.75f, stiffness = 400f), label = "pill")
    Box(modifier.navigationBarsPadding().padding(bottom = 12.dp).shadow(10.dp, CircleShape).clip(CircleShape)
        .background(scheme.surface.copy(alpha = 0.9f)).border(1.dp, Color.Gray.copy(alpha = 0.25f), CircleShape).padding(6.dp)) {
        Box(Modifier.offset(x = x).size(96.dp, 54.dp).clip(CircleShape).background(scheme.primary.copy(alpha = 0.16f)))
        Row {
            listOf("Home" to Icons.Rounded.Home, "Downloads" to DownloadIcon,
                "Settings" to Icons.Rounded.Settings).forEachIndexed { i, (label, icon) ->
                val tint by androidx.compose.animation.animateColorAsState(if (i == tab) scheme.primary else Color.Gray, label = "tint")
                Column(Modifier.size(96.dp, 54.dp).clip(CircleShape).clickable { select(i) },
                    Arrangement.Center, Alignment.CenterHorizontally) {
                    Icon(icon, null, tint = tint)
                    Text(label, color = tint, fontSize = 11.sp)
                }
            }
        }
    }
}
