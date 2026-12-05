package com.myop.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

object Updater {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val version: String) : State
        data class Downloading(val percent: Int) : State
        data object Installing : State
        data class Failed(val res: Int) : State
    }

    private const val LATEST = "https://api.github.com/repos/ilyopp/Myop/releases/latest"
    private const val DOWNLOADS = "https://github.com/ilyopp/Myop/releases/download/"
    private const val MAX_SIZE = 300L * 1024 * 1024

    private data class Release(val version: String, val url: String)

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val busy = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state
    private var release: Release? = null
    private var checkedAtLaunch = false

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun auto(context: Context): Boolean? =
        prefs(context).takeIf { it.contains("updates.auto") }?.getBoolean("updates.auto", false)

    fun setAuto(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("updates.auto", enabled).apply()
    }

    fun current(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"

    fun newer(remote: String, local: String): Boolean {
        val a = remote.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
        val b = local.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun latest(): Release? {
        val request = Request.Builder().url(LATEST)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Myop")
            .build()
        val body = http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
        val json = JSONObject(body)
        val version = json.optString("tag_name").removePrefix("v").ifEmpty { return null }
        val assets = json.optJSONArray("assets") ?: return null
        val urls = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
            .associate { it.optString("name") to it.optString("browser_download_url") }
        for (abi in Build.SUPPORTED_ABIS) {
            val url = urls.entries.firstOrNull { it.key.endsWith("-$abi.apk") }?.value ?: continue
            if (url.startsWith(DOWNLOADS)) return Release(version, url)
        }
        return null
    }

    fun launchCheck(context: Context) {
        if (checkedAtLaunch || auto(context) != true) return
        checkedAtLaunch = true
        startCheck(context, install = true)
    }

    fun startCheck(context: Context, install: Boolean) {
        scope.launch { check(context.applicationContext, install) }
    }

    fun startInstall(context: Context) {
        scope.launch { install(context.applicationContext) }
    }

    private suspend fun check(context: Context, install: Boolean) {
        if (!busy.tryLock()) return
        try {
            _state.value = State.Checking
            val found = withContext(Dispatchers.IO) { latest() }
            if (found == null || !newer(found.version, current(context))) {
                release = null
                _state.value = State.UpToDate
                return
            }
            release = found
            _state.value = State.Available(found.version)
            if (install) download(context, found)
        } catch (e: CancellationException) {
            _state.value = State.Idle
            throw e
        } catch (e: Exception) {
            _state.value = State.Failed(if (_state.value is State.Checking) R.string.update_offline else R.string.update_failed)
        } finally {
            busy.unlock()
        }
    }

    private suspend fun install(context: Context) {
        val found = release ?: return
        if (!busy.tryLock()) return
        try {
            download(context, found)
        } catch (e: CancellationException) {
            _state.value = State.Available(found.version)
            throw e
        } catch (e: Exception) {
            _state.value = State.Failed(R.string.update_failed)
        } finally {
            busy.unlock()
        }
    }

    private suspend fun download(context: Context, found: Release) {
        val file = File(context.cacheDir, "update.apk")
        try {
            withContext(Dispatchers.IO) {
                _state.value = State.Downloading(0)
                val request = Request.Builder().url(found.url).header("User-Agent", "Myop").build()
                http.newCall(request).execute().use { r ->
                    val body = r.body
                    if (!r.isSuccessful || body == null) throw IOException("HTTP ${r.code}")
                    val total = body.contentLength()
                    if (total > MAX_SIZE) throw IOException("too large")
                    body.byteStream().use { input ->
                        file.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var done = 0L
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                                done += n
                                if (done > MAX_SIZE) throw IOException("too large")
                                if (total > 0) _state.value = State.Downloading((done * 100 / total).toInt())
                            }
                        }
                    }
                }
                _state.value = State.Installing
                commit(context, file)
            }
        } finally {
            file.delete()
        }
    }

    private fun commit(context: Context, file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("myop.apk", 0, file.length()).use { output ->
                    file.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                val intent = Intent(context, UpdateReceiver::class.java).setPackage(context.packageName)
                val pending = PendingIntent.getBroadcast(
                    context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(pending.intentSender)
            }
        } catch (e: Exception) {
            installer.abandonSession(id)
            throw e
        }
    }

    internal fun finished(success: Boolean) {
        _state.value = if (success) State.Idle else State.Failed(R.string.update_failed)
    }

    internal fun aborted() {
        _state.value = release?.let { State.Available(it.version) } ?: State.Idle
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm == null) {
                    Updater.finished(false)
                } else {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.finished(true)
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.aborted()
            else -> Updater.finished(false)
        }
    }
}
