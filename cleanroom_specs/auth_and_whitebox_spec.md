# DJI Authentication & Whitebox Cryptography Specification

## 1. DUML Protocol Handshake Sequences

### 1.1 Activation/Enrollment (0x11/0x15)
- **Command Set:** 0x11
- **Command ID:** 0x15
- **Purpose:** Sent once to initialize the FC's auth subsystem.
- **Payload:** 64-byte static token.
- **Token Hex:** `6fe71e0e4e93ca434ab8b9c780107fb75ae4bb529bae2519af3f10db470159338bcf9738eded28e1d2ca61b30ae603feb384f4d3162d33c0be86be2c26d64a8f`

### 1.2 Authentication Frame (0x11/0x43)
- **Command Set:** 0x11
- **Command ID:** 0x43
- **Purpose:** Sent after enrollment to authenticate and bypass FC flight limitations.
- **DUML payload (84 bytes total):**
  - `[00..03]`: 4-byte inner-frame length header, little-endian `0x50 00 00 00` (= 80)
  - `[04..35]`: 32-byte Cryptographic Nonce (Randomly generated)
  - `[36..51]`: 16-byte Device Token (Hex: `d3006306bd44fe08200bfd10025716a5`)
  - `[52..83]`: 32-byte HMAC-SHA256 Signature
- **Signature Algorithm:** HMAC-SHA256
- **Signature Input:** `Nonce (32B) + Device Token (16B)` (the 80-byte body after the length header)
- **HMAC Key:** ASCII string `"3b1c269783ae421b9e21ec32f41d6f6b"` (extracted from keychain index 11)

### 1.3 Flight Controller 0xDA Burst (0x03/0xDA)
- **Command Set:** 0x03
- **Command ID:** 0xDA
- **Purpose:** Burst sequence with timing and device ID info.
- **Payload Structure (17 bytes total):**
  - `[0]`: 0x0D
  - `[1..3]`: Sequence int (little-endian 24-bit, increments by 60ms)
  - `[4..8]`: Static bytes `2E 9F 01 00 00`
  - `[9..11]`: Device ID (e.g., `A8 5F 5D`)
  - `[12]`: 0x00
  - `[13..16]`: Static MAC `2E 8C E3 FE`

## 2. WhiteBox Cryptography Structures
The application uses a custom WhiteBox implementation to protect static cryptographic keys and tokens in memory.

### 2.1 Module & Memory Layout
- **Target Library:** `libDJICSDKCommon.so`
- **Core Decryption Function Offset:** `0xb2b38`
  - *Signature:* `void decrypt_block(uint8_t* ct_block, uint8_t* state, uint8_t* table)`
- **WhiteBox Lookup Table Offset:** `0x19d718`
- **Keychain Entry Table Offset:** `0x196688`

### 2.2 Keychain Entry Structure
The table contains up to 288 entries, each 24 bytes long:
- `offset 0x00`: Pointer to Ciphertext (uint64_t)
- `offset 0x08`: Ciphertext Size (uint64_t)
- `offset 0x10`: Pointer to Key Material / IV (uint64_t, 16 bytes)

### 2.3 Decryption Algorithm (CBC-like)
To decrypt an entry of size `sz`:
1. **Initialize 64-byte State Buffer:**
   - `state[0..31]` = `0x00`
   - `state[32..47]` = 16-byte Key Material from the entry table
   - `state[48..63]` = `0x00`
2. **Process Blocks:**
   - Iterate through the ciphertext in 16-byte blocks (`b = 0` to `sz/16 - 1`).
   - Call the WhiteBox function: `decrypt_block(ct + b*16, state, table)`
   - Extract Plaintext: For `i` in `0..15`, `PT[i] = state[i] ^ state[16+i]`
   - Setup next block feedback:
     - `state[0..15] = PT[0..15]`
     - `state[16..31] = CT[b*16 .. b*16 + 15]`
3. **Unpadding:**
   - Standard PKCS#7 unpadding is applied to the final plaintext buffer.

## 3. Geofencing RSA & Hashing API Signatures
- **Public Key Validation:** The drone validates `dji.nfzdb2.confumix` utilizing a 550-byte RSA public key via `SHA256withRSA`. This geofencing db is decrypted dynamically block by block.
- **API Request Authentication:** HMAC-SHA256 using static keys (e.g. `UrhbfkW2YC98tTSkNLUiLdr2ra3F9Bmz`, `NSIO8yhgnb7BD7hgb7bbn8Hnb8nQE6gb`) and HMAC-SHA1 for device client identification (e.g. `221edf0e-edf7-42b5-a451-776a5872ae4c`).
