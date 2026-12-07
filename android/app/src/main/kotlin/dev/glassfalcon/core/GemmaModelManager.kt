// GlassFalcon, authored and owned by FalconTechnix.
// Copyright (C) 2026 FalconTechnix.
// SPDX-License-Identifier: GPL-3.0-or-later
//
// Free software released by FalconTechnix under the GNU GPL v3 or later.
// See LICENSE at the repository root or <https://www.gnu.org/licenses/>.

package dev.glassfalcon.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * Owns the on-device Gemma model file. The `.task` weights are multiple GB, far too large to ship
 * inside the APK, so they're fetched on first use into the app's private files dir (or side-loaded
 * there manually) and then handed to [GemmaEngine]. Nothing here talks to the model, this is purely
 * "is the file present, and download it if not".
 */
object GemmaModelManager {
    const val MODEL_FILE = "gemma-3n-e2b.task"
    private const val PREFS_NAME = "glassfalcon_gemma"
    private const val KEY_MODEL_URL = "model_url"

    // Default host URL; editable in Settings -> AI Co-Pilot -> Model download URL.
    // A pilot can also adb-push the file to filesDir/gemma-3n-e2b.task and skip the download.
    const val DEFAULT_MODEL_URL = "https://falcontechnix.com/models/gemma-3n-e2b.task"

    enum class State { NOT_PRESENT, DOWNLOADING, READY, ERROR }
    data class Status(val state: State, val progress: Float = 0f, val error: String? = null)

    private val _status = MutableStateFlow(Status(State.NOT_PRESENT))
    val status: StateFlow<Status> = _status

    private val http = OkHttpClient()

    fun modelUrl(ctx: Context): String {
        val saved = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MODEL_URL, null)?.trim()
        return if (!saved.isNullOrEmpty()) saved else DEFAULT_MODEL_URL
    }

    fun saveModelUrl(ctx: Context, url: String) {
        val trimmed = url.trim()
        val editor = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (trimmed.isEmpty()) editor.remove(KEY_MODEL_URL) else editor.putString(KEY_MODEL_URL, trimmed)
        editor.apply()
    }

    fun modelFile(ctx: Context): File = File(ctx.filesDir, MODEL_FILE)
    fun modelPath(ctx: Context): String = modelFile(ctx).absolutePath
    fun isPresent(ctx: Context): Boolean = modelFile(ctx).let { it.exists() && it.length() > 0 }

    /** Re-reads the filesystem, so a side-loaded file flips the UI to READY without a download. */
    fun refresh(ctx: Context) {
        _status.value = if (isPresent(ctx)) Status(State.READY) else Status(State.NOT_PRESENT)
    }

    /** Streams the model to filesDir, publishing a 0..1 progress fraction. Writes to a .part file
     *  and renames on success so an interrupted download never looks like a valid model. */
    suspend fun download(ctx: Context, url: String = modelUrl(ctx)) = withContext(Dispatchers.IO) {
        if (_status.value.state == State.DOWNLOADING) return@withContext
        val dest = modelFile(ctx)
        val tmp = File(ctx.filesDir, "$MODEL_FILE.part")
        _status.value = Status(State.DOWNLOADING, 0f)
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    _status.value = Status(State.ERROR, error = "HTTP ${resp.code}")
                    return@withContext
                }
                val body = resp.body ?: run {
                    _status.value = Status(State.ERROR, error = "empty response")
                    return@withContext
                }
                val total = body.contentLength()
                body.byteStream().use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(1 shl 16)
                        var read = 0L
                        var n: Int
                        while (input.read(buf).also { n = it } >= 0) {
                            out.write(buf, 0, n)
                            read += n
                            if (total > 0) _status.value = Status(State.DOWNLOADING, read.toFloat() / total)
                        }
                    }
                }
            }
            if (tmp.renameTo(dest)) _status.value = Status(State.READY)
            else { tmp.delete(); _status.value = Status(State.ERROR, error = "could not save model file") }
        } catch (e: Exception) {
            tmp.delete()
            _status.value = Status(State.ERROR, error = e.message ?: "download failed")
        }
    }
}
