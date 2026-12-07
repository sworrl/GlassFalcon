# GlassFalcon Video Decoder & Whitebox Cryptography Spec
**Status: CLEAN ROOM SPECIFICATION**
**Author: Dirty Room Engineer**

This document provides the mathematically precise and abstract logic required to implement the DJI OcuSync 2.0 / Lightbridge video stream decryption and the WhiteBox keychain cryptography loop. 

**DO NOT INCLUDE DIRTY IMPLEMENTATION CODE IN THIS SPEC.**

---

## 1. OcuSync 2.0 Video Stream Parsing & Decryption

The OcuSync 2.0 multiplexed video stream (typically received on TCP port 8914) consists of a sequence of frames. Each frame contains a header followed by an AES-CTR encrypted payload.

### 1.1 Frame Header Layout
Each frame begins with a fixed 16-byte header. All multi-byte integers are **Little-Endian**.

| Offset | Length (bytes) | Type | Name | Description |
|--------|----------------|------|------|-------------|
| 0x00 | 2 | uint16 | Magic | Identifies the payload type. `0x5506` for Video. `0x5507` for Audio/Meta. |
| 0x02 | 2 | uint16 | Reserved | Always `0x0000`. |
| 0x04 | 4 | uint32 | Total Size | The total length of the frame in bytes, including this 16-byte header. |
| 0x08 | 4 | uint32 | Counter | The frame counter / session timestamp. Used as the base for the AES-CTR nonce. |
| 0x0C | 4 | uint32 | Flags | Frame flags. `0x01000000` (byte value `0x01` at offset 0x0C) for Video frames. |

### 1.2 Payload Extraction & Decryption
The encrypted payload starts at offset `0x10` and has a length of `Total Size - 16`. 

**Cipher Details:**
- **Algorithm:** AES-128, AES-192, or AES-256 in **CTR (Counter) mode**.
- **AES Key:** The key (16, 24, or 32 bytes) is derived externally (e.g., from the MSDK handshake on port 10000).
- **CTR Nonce & Initial Counter Construction:**
  CTR mode requires a 16-byte initialization block for each frame. The initialization block is constructed as follows:
  1. **Bytes 0-7:** Exactly 8 null bytes (`0x00 * 8`).
  2. **Bytes 8-15:** The `initial_value` block counter for the AES-CTR cipher. 
     - This is formed by taking the 4-byte `Counter` from the frame header (offset 0x08, little-endian).
     - Pad it with 4 null bytes at the end (`0x00 0x00 0x00 0x00`).
     - Treat the resulting 8 bytes as a **Big-Endian 64-bit integer**.
  
  *Example:*
  If the `Counter` field in the header is `0x12345678` (represented in memory as `78 56 34 12`), the 16-byte CTR initialization block for the frame will be exactly:
  `00 00 00 00 00 00 00 00 78 56 34 12 00 00 00 00`

### 1.3 H.264 Reassembly
Once decrypted, the payload of a Video frame (`Magic == 0x5506`) consists of raw H.264 Annex B NAL units. 
- Implementations should concatenate these decrypted payloads sequentially.
- The resulting stream is valid Annex B H.264 and can be passed directly to standard decoders (like ffmpeg or MediaCodec).
- Frames with `Magic` other than `0x5506` (like `0x5507`) should be skipped for video-only decoding.

---

## 2. WhiteBox Cryptography & Keychain Extraction

The drone's native libraries (e.g. `libDJICSDKCommon.so`) utilize a custom WhiteBox CBC-like feedback loop to decrypt embedded keychain materials.

### 2.1 State Initialization
The decryption process uses a 64-byte state buffer (`state`). Prior to decrypting a keychain entry, the state is initialized as follows:
- `state[0..31]` = 32 bytes of zeros (`0x00 * 32`)
- `state[32..47]` = 16 bytes of `IV_KEY_MATERIAL` (extracted from the keychain table)
- `state[48..63]` = 16 bytes of zeros (`0x00 * 16`)

### 2.2 Block Decryption Loop
The encrypted keychain ciphertext is processed in 16-byte blocks. For each 16-byte ciphertext block (`ct_block`):

1. **WhiteBox Transformation:**
   The `ct_block` undergoes a table-driven transformation using a lookup table (e.g., extracted from offset `0x19d718`) along with the `state` buffer. *(Abstract specification of the exact permutation matrix is pending lookup table extraction).*

2. **Plaintext Extraction:**
   The 16-byte plaintext block (`pt_block`) is extracted via an XOR feedback mechanism:
   For `i` from 0 to 15:
   `pt_block[i] = state[i] XOR state[16 + i]`

3. **State Feedback Update:**
   The state is shifted to prepare for the next ciphertext block:
   - `state[0..15]` is overwritten with `pt_block`
   - `state[16..31]` is overwritten with the current `ct_block`

### 2.3 Unpadding
After all blocks are decrypted and concatenated, the resulting plaintext is unpadded using standard **PKCS#7**.
- Let `pad_len` be the value of the last byte of the plaintext.
- If `1 <= pad_len <= 16`, remove the last `pad_len` bytes from the end of the plaintext to yield the final key material.
