package dev.glassfalcon.core

/**
 * Clean-room scaffold of the DJI WhiteBox cryptography sequence (SPECIFICATION ONLY).
 *
 * STATUS: NOT USED in the flight path. The 0x11/0x43 auth key was extracted from the
 * white-box keychain (Index 11) and is used directly by Mavic2Auth/Auth via HMAC-SHA256;
 * nothing in the app or SDK calls [WhiteboxCrypto]. The inner block permutation is
 * intentionally not implemented here because the verified unlock never needs it — do not
 * wire this stub into any path without implementing and validating `decryptBlock`.
 */
class WhiteboxCrypto(private val lookupTable: ByteArray) {

    /**
     * Abstract representation of the decryption block function.
     * Needs the specific table permutations for full functionality.
     */
    private fun decryptBlock(ctBlock: ByteArray, state: ByteArray) {
        // TODO: Implement the inner table-driven S-box/permutation layer
        // utilizing the lookupTable semantics. See cleanroom_specs/auth_and_whitebox_spec.md.
    }

    /**
     * Decrypts an entry using the WhiteBox CBC-like loop.
     *
     * @param ciphertext The encrypted key material (multiple of 16 bytes).
     * @param ivKeyMaterial The 16-byte key material / IV.
     * @return The PKCS#7 unpadded plaintext.
     */
    fun decryptKeychainEntry(ciphertext: ByteArray, ivKeyMaterial: ByteArray): ByteArray {
        require(ciphertext.size % 16 == 0) { "Ciphertext size must be a multiple of 16 bytes" }
        require(ivKeyMaterial.size == 16) { "IV Key Material must be 16 bytes" }

        // 1. Initialize 64-byte State Buffer
        val state = ByteArray(64)
        // state 0..31 is already 0x00
        System.arraycopy(ivKeyMaterial, 0, state, 32, 16)
        // state 48..63 is already 0x00

        val plaintext = ByteArray(ciphertext.size)

        // 2. Process Blocks
        val numBlocks = ciphertext.size / 16
        for (b in 0 until numBlocks) {
            val ctBlock = ByteArray(16)
            System.arraycopy(ciphertext, b * 16, ctBlock, 0, 16)

            // Call the whitebox function
            decryptBlock(ctBlock, state)

            // Extract Plaintext: PT[i] = state[i] ^ state[16+i]
            val ptBlock = ByteArray(16)
            for (i in 0 until 16) {
                ptBlock[i] = (state[i].toInt() xor state[16 + i].toInt()).toByte()
            }
            System.arraycopy(ptBlock, 0, plaintext, b * 16, 16)

            // Setup next block feedback
            System.arraycopy(ptBlock, 0, state, 0, 16)
            System.arraycopy(ctBlock, 0, state, 16, 16)
        }

        // 3. Unpadding (Standard PKCS#7)
        if (plaintext.isNotEmpty()) {
            val padLen = plaintext.last().toInt() and 0xFF
            if (padLen in 1..16) {
                val unpadded = ByteArray(plaintext.size - padLen)
                System.arraycopy(plaintext, 0, unpadded, 0, unpadded.size)
                return unpadded
            }
        }

        return plaintext
    }
}
