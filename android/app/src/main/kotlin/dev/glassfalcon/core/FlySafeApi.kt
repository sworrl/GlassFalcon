// GlassFalcon, authored and owned by FalconTechnix.
// Copyright (C) 2026 FalconTechnix.
// SPDX-License-Identifier: GPL-3.0-or-later
//
// Free software released by FalconTechnix under the GNU GPL v3 or later.
// See LICENSE at the repository root or <https://www.gnu.org/licenses/>.

package dev.glassfalcon.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * DJI FlySafe API Client.
 * Uses extracted cloud request-signing HMAC keys (KEY_2) to authenticate directly
 * with DJI's backend to download geofence unlocking licenses natively without GO4.
 */
object FlySafeApi {
    private const val HOST = "https://flysafe-api.dji.com"

    // Extracted KEY_2: 55726862666b5732594339387454536b4e4c55694c6472327261334639426d7a
    private val KEY_2 = byteArrayOf(
        0x55, 0x72, 0x68, 0x62, 0x66, 0x6b, 0x57, 0x32,
        0x59, 0x43, 0x39, 0x38, 0x74, 0x54, 0x53, 0x6b,
        0x4e, 0x4c, 0x55, 0x69, 0x4c, 0x64, 0x72, 0x32,
        0x72, 0x61, 0x33, 0x46, 0x39, 0x42, 0x6d, 0x7a
    )

    /**
     * Signs the API request exactly as DJI's backend expects:
     * {HTTP_METHOD}\n{URL_PATH}?{QUERY_PARAMS}\n{DEVICE_ID}\n{TIMESTAMP}\n
     */
    fun generateSignature(method: String, path: String, queryParams: String, deviceId: String, timestamp: String): String {
        val message = "$method\n$path?$queryParams\n$deviceId\n$timestamp\n"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(KEY_2, "HmacSHA256"))
        val hashBytes = mac.doFinal(message.toByteArray(Charsets.UTF_8))
        return hashBytes.joinToString("") { "%02x".format(it).uppercase() }
    }

    /**
     * Fetches the user's geofence licenses directly from DJI's cloud.
     * The response contains the raw, encrypted binary payload intended for the Flight Controller.
     */
    suspend fun fetchLicenses(deviceId: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val timestamp = (System.currentTimeMillis() / 1000).toString()
            val path = "/api/v3/licenses/status_check"
            val queryParams = "timestamp=$timestamp&version=01.00.01.09"
            val signature = generateSignature("GET", path, queryParams, deviceId, timestamp)
            val fullUrl = "$HOST$path?$queryParams&signature=$signature"

            val conn = URL(fullUrl).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            // The UUID of the device that the licenses are tied to
            conn.setRequestProperty("Device-Id", deviceId)
            conn.connectTimeout = 10000
            conn.readTimeout = 10000

            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                // Return the raw byte payload from DJI which will be wrapped in the 0x03/0xcd DUML frame
                return@withContext conn.inputStream.readBytes()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        null
    }
}
