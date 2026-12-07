package dev.glassfalcon.core

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * DJI 0x11 authentication routines: 0x11/0x15 enrollment + 0x11/0x43 HMAC-SHA256 auth frames.
 * The signing key was recovered from libDJIFlySafeCore.so's white-box keychain (Index 11) and is
 * the same verified key used by Mavic2Auth in the app module.
 */
object Auth {

    // 16-byte Device Token
    private val DEVICE_TOKEN = byteArrayOf(
        0xd3.toByte(), 0x00.toByte(), 0x63.toByte(), 0x06.toByte(),
        0xbd.toByte(), 0x44.toByte(), 0xfe.toByte(), 0x08.toByte(),
        0x20.toByte(), 0x0b.toByte(), 0xfd.toByte(), 0x10.toByte(),
        0x02.toByte(), 0x57.toByte(), 0x16.toByte(), 0xa5.toByte()
    )

    // HMAC Key (ASCII string)
    private val HMAC_KEY = "3b1c269783ae421b9e21ec32f41d6f6b".toByteArray(Charsets.US_ASCII)

    /**
     * Generates the static 64-byte enrollment token for 0x11/0x15.
     */
    fun getEnrollmentPayload(): ByteArray {
        val hexStr = "6fe71e0e4e93ca434ab8b9c780107fb75ae4bb529bae2519af3f10db47015933" +
                     "8bcf9738eded28e1d2ca61b30ae603feb384f4d3162d33c0be86be2c26d64a8f"
        return hexStringToByteArray(hexStr)
    }

    /**
     * Generates a dynamic authentication payload for 0x11/0x43.
     *
     * Wire format (verified against real GO4 frames, see Mavic2Auth.kt): the DUML payload is
     * an 84-byte inner frame = 4-byte little-endian length header (0x50 = 80) followed by the
     * 80-byte auth body: Nonce (32) + Device Token (16) + HMAC-SHA256 Signature (32).
     */
    fun getAuthenticationPayload(): ByteArray {
        // 1. Generate 32-byte Cryptographic Nonce
        val nonce = ByteArray(32)
        SecureRandom().nextBytes(nonce)

        // 2. Compute HMAC-SHA256 Signature over (Nonce + Device Token)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(HMAC_KEY, "HmacSHA256"))
        mac.update(nonce)
        val signature = mac.doFinal(DEVICE_TOKEN)

        // 3. Construct the 80-byte auth body: Nonce (32) + Device Token (16) + Signature (32)
        val body = ByteArray(80)
        System.arraycopy(nonce, 0, body, 0, 32)
        System.arraycopy(DEVICE_TOKEN, 0, body, 32, 16)
        System.arraycopy(signature, 0, body, 48, 32)

        // 4. Prepend the 4-byte inner-frame length header (0x50 = 80), matching real
        //    0x11/0x43 frames captured from DJI GO 4.
        return byteArrayOf(0x50.toByte(), 0x00, 0x00, 0x00) + body
    }
    
    /**
     * Generates the 0x03/0xDA initialization burst payload.
     * @param sequence 24-bit little-endian sequence integer
     * @param deviceId 3-byte device ID
     */
    fun getInitializationBurstPayload(sequence: Int, deviceId: ByteArray): ByteArray {
        require(deviceId.size == 3) { "Device ID must be 3 bytes" }
        
        val payload = ByteArray(17)
        payload[0] = 0x0D
        payload[1] = (sequence and 0xFF).toByte()
        payload[2] = ((sequence shr 8) and 0xFF).toByte()
        payload[3] = ((sequence shr 16) and 0xFF).toByte()
        
        // Static bytes 2E 9F 01 00 00
        payload[4] = 0x2E.toByte()
        payload[5] = 0x9F.toByte()
        payload[6] = 0x01.toByte()
        payload[7] = 0x00.toByte()
        payload[8] = 0x00.toByte()
        
        // Device ID
        System.arraycopy(deviceId, 0, payload, 9, 3)
        
        payload[12] = 0x00.toByte()
        
        // Static MAC 2E 8C E3 FE
        payload[13] = 0x2E.toByte()
        payload[14] = 0x8C.toByte()
        payload[15] = 0xE3.toByte()
        payload[16] = 0xFE.toByte()
        
        return payload
    }

    private fun hexStringToByteArray(s: String): ByteArray {
        val len = s.length
        val data = ByteArray(len / 2)
        for (i in 0 until len step 2) {
            data[i / 2] = ((Character.digit(s[i], 16) shl 4) +
                            Character.digit(s[i + 1], 16)).toByte()
        }
        return data
    }
}
