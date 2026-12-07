// GlassFalcon, authored and owned by FalconTechnix.
// Copyright (C) 2026 FalconTechnix.
// SPDX-License-Identifier: GPL-3.0-or-later
//
// Free software released by FalconTechnix under the GNU GPL v3 or later.
// See LICENSE at the repository root or <https://www.gnu.org/licenses/>.

package dev.glassfalcon.core

/**
 * Status of an individual authentication/clearance step in the Cyberpunk Auth Terminal.
 */
enum class AuthStepStatus {
    PENDING,
    IN_PROGRESS,
    GO,
    NO_GO
}

/**
 * Represents a discrete step in the hardware link and flight envelope unlock sequence.
 */
data class AuthTerminalStep(
    val id: String,
    val opCode: String,
    val title: String,
    val detail: String,
    val status: AuthStepStatus = AuthStepStatus.PENDING,
    val timestamp: String = "",
)

/**
 * Live state for the Cyberpunk animated terminal overlay.
 */
data class AuthTerminalState(
    val visible: Boolean = false,
    val steps: List<AuthTerminalStep> = defaultSteps(),
    val logLines: List<String> = emptyList(),
    val isClearedForTakeoff: Boolean = false,
    val systemStatusText: String = "INITIALIZING HARDWARE ENCLAVE...",
) {
    companion object {
        fun defaultSteps(): List<AuthTerminalStep> = listOf(
            AuthTerminalStep(
                id = "link",
                opCode = "0x55/AOA",
                title = "COMM LINK & ROUTER BRIDGE",
                detail = "USB AOA / TCP 5555 Telemetry & 8914 Downlink",
            ),
            AuthTerminalStep(
                id = "activation",
                opCode = "0x03/0x10",
                title = "FC LEGAL ACTIVATION",
                detail = "Verifying NVRAM Hardware Descriptor & Token",
            ),
            AuthTerminalStep(
                id = "enrollment",
                opCode = "0x11/0x15",
                title = "HMS SUBSYSTEM ENROLLMENT",
                detail = "Injecting 64B Security Protocol Handshake",
            ),
            AuthTerminalStep(
                id = "crypto",
                opCode = "0x11/0x43",
                title = "HMAC-SHA256 AUTH HEARTBEAT",
                detail = "Signed Nonce+Token (Keychain Index 11)",
            ),
            AuthTerminalStep(
                id = "gps",
                opCode = "0x03/0x20",
                title = "MOBILE PILOT TELEMETRY",
                detail = "Injecting Phone GPS & Home Proximity Vector",
            ),
            AuthTerminalStep(
                id = "flysafe",
                opCode = "0x03/0xCE",
                title = "FLYSAFE GEOFENCE DATABASE",
                detail = "Synchronizing RSA Signed Airspace Database",
            ),
            AuthTerminalStep(
                id = "envelope",
                opCode = "FC_STATE",
                title = "FLIGHT ENVELOPE CLEARANCE",
                detail = "30M Novice Ceiling Lifted · FC-Configured Envelope Applies",
            ),
        )
    }
}
