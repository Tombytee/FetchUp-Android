package com.tombytee.fetchup

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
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
    val colors = if (dark) darkColorScheme(primary = Color(0xFF7C8CFF), onPrimary = Color(0xFF0B1030),
        background = Color(0xFF0B0D12), surface = Color(0xFF151821), onSurfaceVariant = Color(0xFF9BA1B0),
        secondaryContainer = Color(0xFF272D4A), outlineVariant = Color(0xFF262A36))
    else lightColorScheme(primary = Color(0xFF4457E6), background = Color(0xFFF4F5FA), surface = Color.White,
        onSurfaceVariant = Color(0xFF646A7A), secondaryContainer = Color(0xFFE3E7FF), outlineVariant = Color(0xFFE4E6EF))
    val type = Typography(
        headlineLarge = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
        titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp))
    val focus = LocalFocusManager.current
    val lists = List(3) { rememberLazyListState() }
    var apkOnly by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    fun fetch(s: String) { focus.clearFocus(); expanded = false; load(s) }

    MaterialTheme(colorScheme = colors, typography = type) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Box {
                AnimatedContent(tab, label = "tab", transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (fadeIn() + slideInHorizontally { dir * it / 8 }) togetherWith fadeOut()
                }) { current ->
                    when (current) {
                        0 -> Screen("FetchUp", "GitHub releases, one tap away", lists[0]) {
                            if (update != null) item {
                                Panel {
                                    Title("Update ${update!!.first.tag} is ready")
                                    Button({ tab = 2 }) { Text("View update") }
                                }
                            }
                            item {
                                Panel {
                                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                                        shape = RoundedCornerShape(18.dp), placeholder = { Text("owner/repo or GitHub URL") },
                                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                        trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Clear") } },
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { fetch(query) }))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        FilledTonalButton({
                                            val t = clipboard.getText()?.text?.trim().orEmpty()
                                            if (t.isEmpty()) failure = "Clipboard is empty"
                                            else { query = t; if (parseRepo(t) != null) fetch(t) else failure = "Clipboard has no repository link" }
                                        }, Modifier.height(50.dp)) { Text("Paste") }
                                        Button({ fetch(query) }, Modifier.weight(1f).height(50.dp), enabled = !loading && query.isNotBlank()) {
                                            Text(if (loading) "Fetching" else "Get releases")
                                        }
                                    }
                                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                                }
                            }
                            if (recent.isNotEmpty() && picked == null) item {
                                Panel {
                                    Title("Recent")
                                    recent.forEach { r ->
                                        Text(r, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { fetch(r) }.padding(vertical = 10.dp))
                                    }
                                    TextButton({ recent = emptyList(); prefs.edit().remove("recent").apply() }) { Text("Clear history") }
                                }
                            }
                            failure?.let { msg -> item { Panel { Text(msg, color = colors.error); if (query.isNotBlank()) TextButton({ fetch(query) }) { Text("Try again") } } } }
                            if (list?.isEmpty() == true) item { Panel { Title("No releases yet"); Text("This repository has not published a release.") } }
                            picked?.let { rel ->
                                item {
                                    Panel {
                                        Text(recent.firstOrNull().orEmpty(), color = colors.primary)
                                        Text(rel.tag, style = type.headlineLarge)
                                        Chips {
                                            Tag(if (rel.pre) "Pre-release" else "Stable")
                                            Tag(rel.date)
                                            Tag("${rel.assets.size} files")
                                            Tag("${rel.assets.sumOf { it.count }} downloads")
                                        }
                                        Chips { list.orEmpty().forEach { r -> FilterChip(r == rel, { picked = r; expanded = false }, { Text(r.tag) }) } }
                                        Text(rel.notes.ifBlank { "No release notes" }, color = colors.onSurfaceVariant,
                                            maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis)
                                        Row {
                                            if (rel.notes.isNotBlank()) TextButton({ expanded = !expanded }) { Text(if (expanded) "Show less" else "Read more") }
                                            TextButton({
                                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${recent.firstOrNull()}/releases/tag/${Uri.encode(rel.tag)}"))) }
                                            }) { Text("Open on GitHub") }
                                        }
                                    }
                                }
                                item { Chips { FilterChip(!apkOnly, { apkOnly = false }, { Text("All files") }); FilterChip(apkOnly, { apkOnly = true }, { Text("APK only") }) } }
                                val shown = rel.assets.filter { !apkOnly || it.name.endsWith(".apk", true) }.sortedByDescending { score(it.name) }
                                val best = shown.maxOfOrNull { score(it.name) } ?: 0
                                if (shown.isEmpty()) item { Panel { Text("No matching files in this release.") } }
                                items(shown, key = { it.id }) { a ->
                                    val apk = a.name.endsWith(".apk", true)
                                    val d = downloads.find { it.id == a.id }
                                    Panel {
                                        if (best >= 70 && score(a.name) == best) Tag("Best for your device")
                                        Title(a.name)
                                        Text("${a.name.substringAfterLast('.', "file").uppercase()} • ${sizeText(a.size)} • ${a.count} downloads" +
                                            if (apk) " • ${abiOf(a.name) ?: "architecture not stated"}" else "", color = colors.onSurfaceVariant)
                                        if (score(a.name) == 10) Text("Built for a different processor", color = colors.error)
                                        if (d == null) Button({ enqueue(context, a); tab = 1 }) { Text("Download") }
                                        else FilledTonalButton({ tab = 1 }) { Text("View in Downloads") }
                                    }
                                }
                            }
                            item { Text("Your device: ${Build.SUPPORTED_ABIS.first()} • Android ${Build.VERSION.RELEASE}", color = colors.onSurfaceVariant) }
                        }
                        1 -> Screen("Downloads", "${downloads.count { it.status == "RUNNING" }} active • ${downloads.size} total", lists[1]) {
                            if (downloads.isEmpty()) item { Panel { Title("No downloads yet"); Text("Files you download appear here."); Button({ tab = 0 }) { Text("Find releases") } } }
                            items(downloads, key = { it.id }) { DownloadCard(it) }
                        }
                        else -> Screen("Settings", "Make FetchUp yours", lists[2]) {
                            item {
                                Panel {
                                    Title("Appearance")
                                    Chips { listOf("System", "Light", "Dark").forEach { t -> FilterChip(theme == t, { theme = t; prefs.edit().putString("theme", t).apply() }, { Text(t) }) } }
                                }
                            }
                            item {
                                Panel {
                                    Title("App updates")
                                    Text(updateText, color = colors.onSurfaceVariant)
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
                                    Text("Downloads use ${sizeText(used)} • ${sizeText((root.parentFile ?: root).usableSpace)} free")
                                    TextButton({ confirm = true }, enabled = downloads.any { it.status != "RUNNING" }) { Text("Delete inactive downloads") }
                                }
                            }
                            item { Panel { Title("About"); Text("FetchUp ${BuildConfig.VERSION_NAME}\ngithub.com/$OWN_REPO") } }
                        }
                    }
                }
                NavDock(tab, downloads.count { it.status == "RUNNING" }, { focus.clearFocus(); tab = it }, Modifier.align(Alignment.BottomCenter))
                if (confirm) AlertDialog({ confirm = false },
                    title = { Text("Delete downloads?") }, text = { Text("Finished, paused and failed files will be removed.") },
                    confirmButton = { TextButton({ downloads.filter { it.status != "RUNNING" }.forEach { send(context, "cancel", it.id) }; confirm = false }) { Text("Delete") } },
                    dismissButton = { TextButton({ confirm = false }) { Text("Keep") } })
            }
        }
    }
}

@Composable
fun Screen(title: String, subtitle: String, state: LazyListState, content: LazyListScope.() -> Unit) {
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().imePadding(), state,
        contentPadding = PaddingValues(20.dp, 20.dp, 20.dp, 140.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Column { Text(title, style = MaterialTheme.typography.headlineLarge); Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        content()
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(26.dp)).animateContentSize().padding(18.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

@Composable
fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)

@Composable
fun Tag(text: String) = Text(text, Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer)
    .padding(horizontal = 10.dp, vertical = 5.dp), fontSize = 12.sp, fontWeight = FontWeight.Medium)

@Composable
fun Chips(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), content = content)

@Composable
fun DownloadCard(d: Dl) {
    val c = LocalContext.current
    val progress = if (d.total > 0) (d.done.toFloat() / d.total).coerceIn(0f, 1f) else 0f
    Panel {
        Chips { Tag(d.status.lowercase().replaceFirstChar { it.uppercase() }); Tag("${(progress * 100).toInt()}%") }
        Title(d.name)
        if (d.status != "DONE") LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
        val eta = if (d.status == "RUNNING" && d.speed > 0) " • ${sizeText(d.speed)}/s • ${(d.total - d.done).coerceAtLeast(0) / d.speed}s left" else ""
        Text("${sizeText(d.done)} of ${sizeText(d.total)}$eta", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (d.error.isNotEmpty()) Text(d.error, color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            when (d.status) {
                "RUNNING" -> Button({ send(c, "pause", d.id) }) { Text("Pause") }
                "PAUSED" -> Button({ send(c, "run", d.id) }) { Text("Resume") }
                "FAILED" -> Button({ send(c, "run", d.id) }) { Text("Retry") }
                else -> Button({ install(c, d) }) { Text(if (d.name.endsWith(".apk", true)) "Install" else "Open") }
            }
            TextButton({ send(c, "cancel", d.id) }) { Text(if (d.status == "DONE") "Delete" else "Cancel") }
            if (d.status == "DONE") IconButton({ share(c, d) }) { Icon(Icons.Rounded.Share, "Share file") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NavDock(tab: Int, active: Int, select: (Int) -> Unit, modifier: Modifier) {
    val s = MaterialTheme.colorScheme
    Row(modifier.navigationBarsPadding().padding(bottom = 14.dp).shadow(18.dp, CircleShape).clip(CircleShape)
        .background(s.surface.copy(alpha = 0.96f)).border(1.dp, s.outlineVariant, CircleShape).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Home" to Icons.Rounded.Home, "Downloads" to DownloadIcon, "Settings" to Icons.Rounded.Settings)
            .forEachIndexed { i, (label, icon) ->
                val on = i == tab
                val bg by animateColorAsState(if (on) s.primary else Color.Transparent, label = "bg")
                val fg by animateColorAsState(if (on) s.onPrimary else s.onSurfaceVariant, label = "fg")
                Row(Modifier.height(52.dp).clip(CircleShape).background(bg).clickable { select(i) }
                    .animateContentSize(spring(dampingRatio = 0.8f)).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    BadgedBox(badge = { if (i == 1 && active > 0) Badge { Text("$active") } }) { Icon(icon, label, tint = fg) }
                    if (on) Text(label, Modifier.padding(start = 8.dp), color = fg, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
    }
}
