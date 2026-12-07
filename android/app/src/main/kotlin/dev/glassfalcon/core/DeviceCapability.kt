// GlassFalcon, authored and owned by FalconTechnix.
// Copyright (C) 2026 FalconTechnix.
// SPDX-License-Identifier: GPL-3.0-or-later
//
// Free software released by FalconTechnix under the GNU GPL v3 or later.
// See LICENSE at the repository root or <https://www.gnu.org/licenses/>.

package dev.glassfalcon.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/**
 * Decides whether this phone can host the on-device Gemma co-pilot at all. The whole AI co-pilot
 * (voice Q&A, drone actions, and camera vision) runs locally via [GemmaEngine], so a device that
 * can't hold the model in RAM simply doesn't get the co-pilot, rather than crashing on first use.
 *
 * This is a capability gate, not a Pixel allow-list: it admits any 64-bit ARM phone with enough
 * RAM (Pixel 8/10 and comparable flagships), which is exactly the "Pixel or supported in this
 * way" line. The ultimate gate is still whether [GemmaEngine] actually initialises the model;
 * this just keeps the UI honest before the pilot leans on it.
 */
object DeviceCapability {
    // Gemma 3n E2B needs several GB resident at inference time. 6GB total is the practical floor
    // that separates flagships (Pixel 8 = 8GB, Pixel 10 = 12GB) from low/mid devices that would
    // thrash or OOM.
    private const val MIN_RAM_BYTES = 6L * 1024 * 1024 * 1024

    fun supportsLocalAi(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" } &&
            totalRam(ctx) >= MIN_RAM_BYTES

    /** Human-readable reason, shown in Settings so an unsupported phone explains itself. */
    fun reason(ctx: Context): String = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O -> "On-device AI needs Android 8.0 or newer."
        Build.SUPPORTED_ABIS.none { it == "arm64-v8a" } -> "On-device AI needs a 64-bit ARM phone."
        totalRam(ctx) < MIN_RAM_BYTES ->
            "This device has ${totalRam(ctx) / (1024 * 1024 * 1024)}GB RAM; on-device Gemma needs 6GB or more."
        else -> "This device can run on-device Gemma."
    }

    private fun totalRam(ctx: Context): Long {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
    }
}
