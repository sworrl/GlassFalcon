package dev.glassfalcon.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Clean-room implementation of the OcuSync 2.0 Video Stream Decryptor (Port 8914).
 * Parses the 16-byte frame header and decrypts the AES-CTR payload.
 */
class VideoDecryptor(keyBytes: ByteArray) {
    private val keySpec = SecretKeySpec(keyBytes, "AES")

    init {
        require(keyBytes.size == 16 || keyBytes.size == 24 || keyBytes.size == 32) {
            "AES key must be 16, 24, or 32 bytes"
        }
    }

    /**
     * Decrypts a raw frame captured from the 8914 stream.
     * Returns the decrypted H.264 Annex B payload, or null if the frame is invalid/non-video.
     */
    fun decryptFrame(frameData: ByteArray): ByteArray? {
        if (frameData.size < 16) return null

        val buffer = ByteBuffer.wrap(frameData).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buffer.short.toInt() and 0xFFFF
        val reserved = buffer.short
        val totalSize = buffer.int
        val counter = buffer.int
        val flags = buffer.int

        // Only process Video frames (Magic 0x5506)
        if (magic != 0x5506) return null
        
        // Ensure we have enough data
        val payloadLen = totalSize - 16
        if (frameData.size < totalSize || payloadLen <= 0) return null

        val payload = ByteArray(payloadLen)
        System.arraycopy(frameData, 16, payload, 0, payloadLen)

        // Construct 16-byte CTR Initialization Vector (Nonce + Big-Endian Counter)
        // Bytes 0-7: 0x00
        // Bytes 8-11: 4-byte counter (Little-Endian)
        // Bytes 12-15: 0x00
        val iv = ByteArray(16)
        iv[8] = (counter and 0xFF).toByte()
        iv[9] = ((counter shr 8) and 0xFF).toByte()
        iv[10] = ((counter shr 16) and 0xFF).toByte()
        iv[11] = ((counter shr 24) and 0xFF).toByte()

        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keySpec, IvParameterSpec(iv))
        
        return cipher.doFinal(payload)
    }
}
