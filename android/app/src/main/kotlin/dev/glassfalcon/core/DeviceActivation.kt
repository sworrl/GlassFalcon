// GlassFalcon, authored and owned by FalconTechnix.
// Copyright (C) 2026 FalconTechnix.
// SPDX-License-Identifier: GPL-3.0-or-later
//
// Free software released by FalconTechnix under the GNU GPL v3 or later.
// See LICENSE at the repository root or <https://www.gnu.org/licenses/>.

package dev.glassfalcon.core

import android.content.Context
import android.util.Log
import dev.glassfalcon.GlassFalconApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * Handles legal Flight Controller activation and geofencing database updates
 * over the DUML interface.
 */
object DeviceActivation {
    private const val TAG = "DeviceActivation"
    private const val PREFS_NAME = "glassfalcon_activation"
    private const val KEY_FLYSAFE_SYNC = "flysafe_db_sync"
    private const val TOKEN_SIZE = 64

    @Volatile
    private var geofenceSynced = false

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Opt-in toggle for syncing the packaged FlySafe geofence database
     * (`dji.nfzdb2.confumix` + `dji.nfzdb2.sig`). Persisted in SharedPreferences.
     */
    var flysafeDbSyncEnabled: Boolean
        get() = runCatching {
            prefs(GlassFalconApp.ctx).getBoolean(KEY_FLYSAFE_SYNC, false)
        }.getOrDefault(false)
        set(value) {
            runCatching {
                prefs(GlassFalconApp.ctx).edit().putBoolean(KEY_FLYSAFE_SYNC, value).apply()
            }
        }

    fun customTokenFile(context: Context): File =
        File(File(context.filesDir, "flysafe"), "activation_token.bin")

    fun hasBundledAssetToken(context: Context): Boolean = runCatching {
        context.assets.open("flysafe/activation_token.bin").use { it.readBytes().size == TOKEN_SIZE }
    }.getOrDefault(false)

    fun hasBundledFlysafeDb(context: Context): Boolean = runCatching {
        context.assets.open("flysafe/dji.nfzdb2.confumix").close()
        context.assets.open("flysafe/dji.nfzdb2.sig").close()
        true
    }.getOrDefault(false)

    fun tokenStatus(context: Context): String {
        val custom = customTokenFile(context)
        return when {
            custom.exists() && custom.length() == TOKEN_SIZE.toLong() -> "Custom (imported)"
            hasBundledAssetToken(context) -> "Bundled asset"
            else -> "Not set"
        }
    }

    fun readActivationToken(context: Context): ByteArray? {
        val custom = customTokenFile(context)
        if (custom.exists() && custom.length() == TOKEN_SIZE.toLong()) {
            return runCatching { custom.readBytes() }.getOrNull()?.takeIf { it.size == TOKEN_SIZE }
        }
        return try {
            context.assets.open("flysafe/activation_token.bin").use { it.readBytes() }
                .takeIf { it.isNotEmpty() }
        } catch (_: FileNotFoundException) {
            null
        }
    }

    fun saveActivationTokenBytes(context: Context, bytes: ByteArray): Result<Unit> = runCatching {
        require(bytes.size == TOKEN_SIZE) {
            "Expected $TOKEN_SIZE bytes for activation token, got ${bytes.size}"
        }
        val dst = customTokenFile(context)
        dst.parentFile?.mkdirs()
        val tmp = File(dst.parentFile, "${dst.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(dst)) {
            dst.writeBytes(bytes)
            tmp.delete()
        }
    }

    fun saveActivationTokenHex(context: Context, hex: String): Result<Unit> = runCatching {
        val clean = hex.replace("\\s+".toRegex(), "").removePrefix("0x").removePrefix("0X")
        require(clean.length == TOKEN_SIZE * 2 && clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            "Expected ${TOKEN_SIZE * 2} hex characters ($TOKEN_SIZE bytes)"
        }
        val out = ByteArray(TOKEN_SIZE) { idx ->
            clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
        saveActivationTokenBytes(context, out).getOrThrow()
    }

    fun clearActivationToken(context: Context) {
        val custom = customTokenFile(context)
        if (custom.exists()) custom.delete()
    }

    /**
     * Performs the legal activation sequence and (optionally) the flysafe database sync:
     * 1. Query current activation status from the Flight Controller (Cmd Set 0x03, Cmd ID 0x10).
     * 2. If an activation token is configured in app storage or assets, write it to the Flight
     *    Controller to authorize flight and clear the "Product not activation, stop motor" gate
     *    (Cmd Set 0x03, Cmd ID 0x11).
     * 3. Sync the packaged Flysafe geofence database (dji.nfzdb2.confumix + dji.nfzdb2.sig) ONLY if
     *    the pilot has opted in. Geofence data is an airspace-restriction database; GlassFalcon's
     *    default posture is to leave legality/geofencing to the pilot and NOT push new restriction
     *    data to the FC, so this step is opt-in (see flysafeDbSyncEnabled).
     */
    suspend fun performLegalUnlock(context: Context, duml: DumlConnection) = withContext(Dispatchers.IO) {
        Log.i(TAG, "[*] Initiating Flight Controller Legal Unlock sequence...")

        try {
            // Step 1: Query Activation Status (0x03 / 0x10)
            Log.i(TAG, "[*] Querying activation state...")
            duml.send(DumlConnection.FC, 0x03, 0x10, byteArrayOf())
        } catch (e: Exception) {
            Log.e(TAG, "[-] Failed to query activation state: ${e.message}")
        }

        // Step 2: Read and write the activation token if present (custom user token or bundled asset)
        try {
            val tokenBytes = readActivationToken(context)
            if (tokenBytes != null) {
                Log.i(TAG, "[+] Found activation token (${tokenBytes.size} bytes). Writing to Flight Controller...")
                duml.send(DumlConnection.FC, 0x03, 0x11, tokenBytes)
            } else {
                Log.d(TAG, "[*] No activation_token.bin configured in settings or assets. Skipping token flashing.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "[-] Error sending activation token: ${e.message}")
        }

        // Step 3: Flash flysafe geofence database (dji.nfzdb2.confumix + dji.nfzdb2.sig).
        // Opt-in only: this pushes DJI's airspace-restriction database to the FC, which is the
        // opposite of GlassFalcon's default no-enforcement posture. The 30 m novice cap is lifted
        // by the GO4-parity unlock (mobile-GPS stream + 0xDA burst), not by this sync.
        if (!flysafeDbSyncEnabled) {
            Log.i(TAG, "[*] Flysafe geofence database sync is opt-in and currently OFF. Skipping 0x03/0xcd + 0x03/0xce (no restriction data pushed).")
            return@withContext
        }
        if (geofenceSynced) {
            Log.i(TAG, "[*] Flysafe database already synchronized during this session. Skipping flash.")
            return@withContext
        }

        var dbStream: InputStream? = null
        var sigStream: InputStream? = null
        try {
            dbStream = context.assets.open("flysafe/dji.nfzdb2.confumix")
            sigStream = context.assets.open("flysafe/dji.nfzdb2.sig")

            val dbBytes = dbStream.readBytes()
            val sigBytes = sigStream.readBytes()

            Log.i(TAG, "[+] Loaded local flysafe database (${dbBytes.size} bytes) and signature (${sigBytes.size} bytes)")

            // Upload geofence signature block to FC
            Log.i(TAG, "[+] Syncing geofence database signature to Flight Controller (0x03/0xcd)...")
            duml.send(DumlConnection.FC, 0x03, 0xcd, sigBytes)

            // Segment database upload (Standard DUML payload chunk size is 1000 bytes)
            Log.i(TAG, "[+] Streaming database chunks to Flight Controller (0x03/0xce)...")
            val chunkSize = 1000
            var offset = 0
            while (offset < dbBytes.size) {
                val len = minOf(chunkSize, dbBytes.size - offset)
                val chunk = dbBytes.copyOfRange(offset, offset + len)

                // Pack chunk metadata: [offset_uint32_le] [total_len_uint32_le] [chunk]
                val segment = java.nio.ByteBuffer.allocate(8 + chunk.size)
                    .order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    .putInt(offset)
                    .putInt(dbBytes.size)
                    .put(chunk)
                    .array()

                duml.send(DumlConnection.FC, 0x03, 0xce, segment)
                offset += len
                kotlinx.coroutines.delay(2)
            }
            geofenceSynced = true
            Log.i(TAG, "[+] Flysafe database sync completed successfully.")
        } catch (_: FileNotFoundException) {
            Log.w(TAG, "[-] Database files not found in assets. Skipping database synchronization.")
        } catch (e: Exception) {
            Log.e(TAG, "[-] Failed to sync flysafe database: ${e.message}")
        } finally {
            dbStream?.close()
            sigStream?.close()
        }
    }
}
