package com.tombytee.fetchup

import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class Dl(val id: Long, val name: String, val url: String, val sha: String?, val total: Long,
              val done: Long = 0, val speed: Long = 0, val status: String = "RUNNING", val error: String = "")

object Store {
    val items = MutableStateFlow(listOf<Dl>())
    private lateinit var prefs: SharedPreferences

    fun root(c: Context) = File(c.getExternalFilesDir(null) ?: c.filesDir, "downloads")
    fun file(c: Context, d: Dl) = File(root(c), "${d.id}/${File(d.name).name}")

    fun init(c: Context) {
        prefs = c.getSharedPreferences("downloads", 0)
        val a = JSONArray(prefs.getString("items", "[]"))
        items.value = (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val d = Dl(o.getLong("id"), o.getString("name"), o.getString("url"),
                o.optString("sha").ifEmpty { null }, o.getLong("total"),
                status = o.getString("status"), error = o.optString("error"))
            val f = file(c, d)
            // Anything still "running" belongs to a dead process, so it is resumable.
            d.copy(done = if (f.exists()) f.length() else File(f.path + ".part").length(),
                status = if (d.status == "RUNNING") "PAUSED" else d.status)
        }
    }

    @Synchronized fun save() {
        val a = JSONArray()
        items.value.forEach { d ->
            a.put(JSONObject().put("id", d.id).put("name", d.name).put("url", d.url).put("sha", d.sha ?: "")
                .put("total", d.total).put("status", d.status).put("error", d.error))
        }
        prefs.edit().putString("items", a.toString()).apply()
    }

    fun patch(id: Long, f: (Dl) -> Dl) = items.update { list -> list.map { if (it.id == id) f(it) else it } }
}

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("dl", "Downloads and updates", NotificationManager.IMPORTANCE_LOW))
    }
}

fun notification(c: Context, title: String, progress: Int? = null): Notification =
    Notification.Builder(c, "dl").setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentTitle(title).setOnlyAlertOnce(true).setAutoCancel(true)
        .setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .apply { if (progress != null) setProgress(100, progress, false) }.build()

fun send(c: Context, action: String, id: Long) {
    c.startForegroundService(Intent(c, DownloadService::class.java).setAction(action).putExtra("id", id))
}

fun enqueue(c: Context, a: Asset) {
    val old = Store.items.value.find { it.id == a.id }
    if (old?.status == "RUNNING") return
    if (old?.status == "DONE" && Store.file(c, old).exists() && (a.sha == null || a.sha == old.sha)) return
    // A finished file with a different checksum must be fetched again.
    if (old?.status == "DONE") Store.file(c, old).delete()
    val d = Dl(a.id, a.name, a.url, a.sha, a.size, done = old?.done ?: 0)
    Store.items.update { list -> listOf(d) + list.filter { it.id != a.id } }
    Store.save()
    send(c, "run", a.id)
}

fun install(c: Context, d: Dl) {
    val f = Store.file(c, d)
    fun toast(m: String) = Toast.makeText(c, m, Toast.LENGTH_LONG).show()
    if (!f.exists()) return toast("File is missing. Delete it and download again.")
    val apk = d.name.endsWith(".apk", true)
    if (apk) {
        val info = c.packageManager.getPackageArchiveInfo(f.path, 0) ?: return toast("This is not a valid APK")
        if ((info.applicationInfo?.minSdkVersion ?: 0) > Build.VERSION.SDK_INT) return toast("This APK needs a newer Android version")
        if (!c.packageManager.canRequestPackageInstalls()) {
            toast("Allow installs from FetchUp, then tap Install again")
            c.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}")))
            return
        }
    }
    val uri = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, if (apk) "application/vnd.android.package-archive" else mime(d.name))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { c.startActivity(intent) }.onFailure { toast("No app can open this file") }
}

private fun mime(name: String) =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.').lowercase()) ?: "*/*"

fun share(c: Context, d: Dl) {
    val f = Store.file(c, d)
    if (!f.exists()) return Toast.makeText(c, "File is missing", Toast.LENGTH_SHORT).show()
    val uri = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
    val send = Intent(Intent.ACTION_SEND).setType(mime(d.name)).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(d.name, uri)
    c.startActivity(Intent.createChooser(send, "Share or save file"))
}

private fun sha256(f: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    f.inputStream().use { input ->
        val b = ByteArray(65536)
        while (true) { val n = input.read(b); if (n < 0) break; md.update(b, 0, n) }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val jobs = mutableMapOf<Long, Job>()
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notification(this, "FetchUp is downloading"))
        val id = intent?.getLongExtra("id", 0) ?: 0
        when (intent?.action) {
            "run" -> run(id)
            "pause" -> {
                jobs[id]?.cancel()
                Store.patch(id) { it.copy(status = "PAUSED", speed = 0) }
                Store.save()
            }
            "cancel" -> {
                val old = jobs[id]
                jobs[id] = scope.launch {
                    old?.cancelAndJoin()
                    Store.items.value.find { it.id == id }?.let { Store.file(this@DownloadService, it).parentFile?.deleteRecursively() }
                    Store.items.update { list -> list.filter { it.id != id } }
                    Store.save()
                }.also { job -> job.invokeOnCompletion { scope.launch { stopIfIdle() } } }
            }
        }
        stopIfIdle()
        return START_NOT_STICKY
    }

    private fun stopIfIdle() {
        if (jobs.values.none { it.isActive }) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun run(id: Long) {
        val old = jobs[id]
        jobs[id] = scope.launch {
            old?.cancelAndJoin()
            val d = Store.items.value.find { it.id == id } ?: return@launch
            Store.patch(id) { it.copy(status = "RUNNING", error = "") }
            Store.save()
            try {
                withContext(Dispatchers.IO) { download(d) }
                Store.patch(id) { it.copy(status = "DONE", done = it.total, speed = 0) }
                getSystemService(NotificationManager::class.java)
                    .notify(id.toInt(), notification(this@DownloadService, "Downloaded ${d.name}"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Store.patch(id) { it.copy(status = "FAILED", speed = 0, error = e.message ?: "Download failed") }
                getSystemService(NotificationManager::class.java)
                    .notify(id.toInt(), notification(this@DownloadService, "Failed: ${d.name}"))
            }
            Store.save()
        }.also { job -> job.invokeOnCompletion { scope.launch { stopIfIdle() } } }
    }

    private fun CoroutineScope.download(d: Dl) {
        val out = Store.file(this@DownloadService, d)
        out.parentFile?.mkdirs()
        val part = File(out.path + ".part")
        var have = part.length()
        if (d.total == 0L || have != d.total) {
            val c = URL(d.url).openConnection() as HttpURLConnection
            c.connectTimeout = 20000
            c.readTimeout = 20000
            c.setRequestProperty("User-Agent", "FetchUp")
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
            try {
                val code = c.responseCode
                if (code != 200 && code != 206) {
                    if (code == 416) part.delete()
                    error("Server returned HTTP $code. Tap Retry.")
                }
                if (code == 200) have = 0
                c.inputStream.use { input ->
                    FileOutputStream(part, code == 206).use { output ->
                        val buf = ByteArray(65536)
                        var last = System.currentTimeMillis()
                        var mark = have
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            have += n
                            val now = System.currentTimeMillis()
                            if (now - last >= 700) {
                                val speed = (have - mark) * 1000 / (now - last)
                                ensureActive()
                                Store.patch(d.id) { it.copy(done = have, speed = speed) }
                                val pct = if (d.total > 0) (have * 100 / d.total).toInt() else 0
                                getSystemService(NotificationManager::class.java)
                                    .notify(1, notification(this@DownloadService, d.name, pct))
                                last = now
                                mark = have
                            }
                        }
                    }
                }
            } finally { c.disconnect() }
        }
        ensureActive()
        if (d.total > 0 && part.length() != d.total) error("Incomplete download. Tap Retry.")
        if (d.sha != null && !sha256(part).equals(d.sha, true)) {
            part.delete()
            error("Checksum mismatch. The corrupted file was deleted.")
        }
        if (!part.renameTo(out)) error("Could not save the file")
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        jobs.values.forEach { it.cancel() }
        Store.items.update { l -> l.map { if (it.status == "RUNNING") it.copy(status = "PAUSED", speed = 0) else it } }
        Store.save()
        stopSelf()
    }

    override fun onDestroy() { scope.cancel() }
}
