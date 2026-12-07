# DJI System Architecture & End-to-End Operational Lifecycle Specification

## Overview

This specification details the complete end-to-end technical flow used by the DJI system (specifically the **Mavic 2 Pro / wm240** platform and DJI GO 4 / DJI Pilot ecosystem), covering hardware power-on, link negotiation, the cryptographic handshake required to lift the 30-meter altitude ceiling, flight control, landing, power-off, and aircraft internal/SD card storage interactions for the gallery.

---

## 1. End-to-End System Flow Architecture

```mermaid
sequenceDiagram
    autonumber
    participant AC as Aircraft (FC / ESC / Core)
    participant RC as Remote Controller (RC240)
    participant App as Mobile App (AOA / TCP)

    rect rgb(25, 30, 40)
    note over AC,App: Phase 1: Boot & Link Binding
    AC->>AC: BMS Wakeup, ESC POST Chimes, Gimbal 3-Axis Calibration
    RC->>RC: RC Boot, OcuSync 2.0 RF Scan (2.4/5.8 GHz)
    RC-->>AC: Leadcore SDR Preamble & Pairing Sync
    App->>RC: USB AOA Enumeration (VID 0x2CA3 / PID 0x001F)
    RC->>App: Multiplex TCP 5555 (DUML) & TCP 8914 (Encrypted Video)
    end

    rect rgb(30, 40, 30)
    note over AC,App: Phase 2: Auth Handshake (Lifting 30m Cap)
    App->>AC: 0x03/0x10 Activation Query
    App->>AC: 0x03/0x11 Write Onboard Activation Token (64B)
    App->>AC: 0x11/0x15 HMS Auth Enrollment (64B)
    loop Every 1000ms (~1 Hz)
        App->>AC: 0x11/0x43 HMAC-SHA256 Auth Heartbeat (80B)
        App->>AC: 0x03/0x20 Mobile GPS Coordinate Stream
    end
    App->>AC: 0x03/0xDA Timing & Device ID Burst (3 frames @ 60ms)
    App->>AC: 0x03/0xCD & 0xCE FlySafe Database Sync (dji.nfzdb2.confumix)
    note over AC: 30m / 50m Altitude & Distance Envelope Lifted
    end

    rect rgb(40, 35, 25)
    note over AC,App: Phase 3: Flight Lifecycle
    AC-->>App: 0x09/0x43 Telemetry (10 Hz) & 0x0d/0x02 Battery (2 Hz)
    RC->>AC: Physical Sticks (CSC Arm) / App: 0x03/0x01 AutoTakeoff
    AC->>AC: Climb to 1.2m Hover, Record Home Point (0x09/0x42)
    RC->>AC: OcuSync Physical Channel Sticks (Pitch / Roll / Yaw / Throttle)
    App->>AC: 0x03/0x0c AutoLand (or Throttle Down)
    AC->>AC: Downward ToF + Vision Ground Detect (<0.5m), Motor Cutoff
    end

    rect rgb(35, 25, 35)
    note over AC,App: Phase 4: Storage & Gallery Subsystem
    App->>AC: 0x02/0x10 Camera Set Mode (0x02 = Playback / 0x03 = Download)
    alt In-Flight DUML Protocol
        App->>AC: 0x02/0x2d MultiPreview / 0x02/0x4a Chunked Download
    else Wi-Fi / QuickTransfer HTTP API
        App->>AC: GET http://192.168.2.1/cgi-bin/media/list.cgi
        App->>AC: GET http://192.168.2.1/DCIM/100MEDIA/DJI_0001.JPG
    end
    end
```

---

## 2. Phase 1: Power-On, Hardware Boot & Link Negotiation

### 2.1 Aircraft Boot (Smart Battery & Core Electronics)
1. **BMS Power Button Press:** The user performs a short-press followed by a long-press (2 seconds) on the smart battery. The battery's micro-controller (BMS) wakes up, samples individual cell voltages, and closes the main solid-state FET switches, energizing the internal 4S power bus (~15.2V nominal).
2. **Subsystem Rail Sequencing:**
   - **ESC Board (`0x0c`):** 4-in-1 motor ESCs boot up. The ESCs pulse the brushless motor stator coils at audio frequencies to emit the startup chime (testing the MOSFET half-bridges).
   - **Core Board (`0x28`):** Powers the Ambarella H2 SoC (Linux OS for video encoding and camera control) and Leadcore LC1860 SDR baseband coprocessor.
   - **Flight Controller (`0x03`):** STM32-based FlyC boots its real-time OS, loads sensor calibration tables from NVRAM, and checks the dual IMU, barometers, and compass.
   - **Gimbal (`0x04`):** The 3-axis brushless gimbal runs a mechanical limit test: drives yaw, roll, and pitch to their mechanical hard stops to find optical zero, then levels the camera.
3. **LED Beaconing:** The front orientation LEDs light solid red. The rear aircraft status LED blinks yellow rapidly (warming up / searching for RC link).

### 2.2 Remote Controller (RC240) Boot
1. User powers on the RC with the same short-press + long-press sequence.
2. The RC baseband CPU boots and spins up its Leadcore OcuSync 2.0 RF transceiver, initiating carrier sensing on the 2.4 GHz (2.400–2.4835 GHz) and 5.8 GHz (5.725–5.850 GHz) bands.

### 2.3 Aircraft $\leftrightarrow$ RC Pairing (OcuSync 2.0 SDR Link)
1. **Synchronization:** The aircraft and RC exchange proprietary OFDM preambles. Once the pre-shared pairing token matches, frequency hopping (FHSS) synchronization is established.
2. **Channel Allocation:** The radio monitors interference across 10 MHz/20 MHz sub-bands and assigns uplink (RC control stick packets + DUML commands) and downlink (high-throughput H.264 video + telemetry frames).
3. **Link State:** The aircraft rear LED transitions from flashing yellow to slow flashing green once GPS fix is acquired.

### 2.4 RC $\leftrightarrow$ Mobile Device USB Connection
1. **AOA Handshake:** The phone connects via USB-C or Micro-USB to the RC side/bottom port. The RC acts as a USB host and triggers the **Android Open Accessory (AOA)** protocol (Vendor ID `0x2CA3`, Product ID `0x001F`).
2. **Socket Multiplexing:** Inside the Android app / SDK layer, the USB bulk stream is split into two local TCP endpoints:
   - **`127.0.0.1:5555`:** DUML control framing protocol (command packets, telemetry pushes, parameter updates).
   - **`127.0.0.1:8914`:** Downlink video stream wrapping encrypted H.264 frames with a 16-byte custom header.

---

## 3. Phase 2: Clearing the 30m Altitude & 50m Distance Cap

When the drone boots without an authenticated DJI app session, the flight controller firmware enforces a hard **30-meter altitude and 50-meter radius ceiling**. Parameter adjustments (such as `g_config.flying_limit.max_height_0`) are rejected or ignored until the firmware's internal authentication state machine transitions to `UNLOCKED`.

Lifting this restriction requires a multi-step DUML protocol handshake:

```
   Mobile App (0x02)                                  Flight Controller (0x03) / HMS (0x11)
          │                                                               │
          │──── 1. Query Activation (0x03 / 0x10) ───────────────────────>│
          │<─── Returns unactivated / session check ──────────────────────│
          │                                                               │
          │──── 2. Write Onboard Token (0x03 / 0x11, 64-byte payload) ───>│
          │<─── ACK (0x00) ───────────────────────────────────────────────│
          │                                                               │
          │──── 3. Auth Subsystem Enrollment (0x11 / 0x15, 64-byte) ─────>│
          │<─── ACK (0x00) ───────────────────────────────────────────────│
          │                                                               │
          │──── 4. 0xDA Burst (0x03 / 0xDA, 3 frames @ 60ms intervals) ──>│
          │                                                               │
          │──── 5. Cryptographic Heartbeat (0x11 / 0x43, 80-byte HMAC) ──>│ [Repeats @ 1 Hz]
          │                                                               │
          │──── 6. Phone GPS Injection (0x03 / 0x20) ─────────────────────>│ [Repeats @ 1 Hz]
          │                                                               │
          │──── 7. FlySafe NFZ & Licenses (0x03 / 0xCD & 0xCE) ──────────>│
          │                                                               │
```

### 3.1 Legal Device Activation (`0x03/0x10` & `0x03/0x11`)
- The app checks if the aircraft has valid onboard activation credentials via `cmd_set=0x03, cmd_id=0x10`.
- The app transmits the 64-byte `onboard_token` (`activation_token.bin`) via `cmd_set=0x03, cmd_id=0x11`.

### 3.2 HMS Authentication Enrollment Frame (`0x11/0x15`)
- Initializes the FC's Hardware Management & Security subsystem.
- **Command Set:** `0x11`, **Command ID:** `0x15`.
- **Payload (64 bytes static):**
  ```hex
  6fe71e0e4e93ca434ab8b9c780107fb75ae4bb529bae2519af3f10db47015933
  8bcf9738eded28e1d2ca61b30ae603feb384f4d3162d33c0be86be2c26d64a8f
  ```

### 3.3 Cryptographic Authentication Heartbeat (`0x11/0x43`)
- **Crucial:** This frame must be transmitted immediately and then maintained at **~1 Hz**. If missing for >3–5 seconds, the FC immediately drops back to the 30m cap.
- **Payload (84 bytes on the wire):**
  - `[00..03]` (4 bytes): Inner-frame length header `0x50 00 00 00` (= 80).
  - `[04..35]` (32 bytes): Cryptographically secure random nonce generated per frame by the app.
  - `[36..51]` (16 bytes): Static hardware device token:
    ```hex
    d3006306bd44fe08200bfd10025716a5
    ```
  - `[52..83]` (32 bytes): HMAC-SHA256 signature calculated over `Nonce (32B) + Device Token (16B)`.
  - **HMAC Secret Key:** ASCII string `"3b1c269783ae421b9e21ec32f41d6f6b"` (protected via the WhiteBox engine in `libDJICSDKCommon.so` at offset `0xb2b38`).

### 3.4 Flight Controller 0xDA Burst (`0x03/0xDA`)
- A 3-frame burst transmitted at 60 ms intervals.
- **Payload (17 bytes):**
  - `[0]` = `0x0D`
  - `[1..3]` = Little-endian 24-bit sequence counter (increments by 60 ms per frame)
  - `[4..8]` = Static header `2E 9F 01 00 00`
  - `[9..11]` = Device ID (e.g. `A8 5F 5D`)
  - `[12]` = `0x00`
  - `[13..16]` = Static hardware MAC identifier `2E 8C E3 FE`

### 3.5 Mobile Device GPS Coordinate Injection (`0x03/0x20`)
- The app reads phone GPS (lat, lon, horizontal accuracy, altitude, timestamp) and streams it to the FC at 1 Hz via `cmd_set=0x03, cmd_id=0x20`.
- **Purpose:** The FC uses phone GPS to verify that the controller and pilot are physically co-located with the drone, check local country aviation jurisdictions, and establish Home Point validity. Without an active mobile GPS stream, the FC refuses to clear novice limits.

### 3.6 FlySafe Geofence & License Synchronization
- The app checks the aircraft geofence version. It uploads the RSA signature header via `cmd_set=0x03, cmd_id=0xCD` and streams the chunked `dji.nfzdb2.confumix` database (1000-byte segments) via `0x03/0xCE`.
- Stored unlocking licenses from `flysafe_user_license.db` are transmitted so local authorized airspace zones are unblocked.

---

## 4. Phase 3: Telemetry Streams & Video Decryption Pipeline

### 4.1 Core Telemetry Pushes (OSD `0x09`)
- **OSD General (`0x09/0x43`, 10 Hz, 42+ bytes):**
  - `[00..15]`: Longitude and Latitude (f64 LE radians, converted via `Math.toDegrees()`).
  - `[16..17]`: Relative altitude above takeoff point (i16 LE, units of 0.1m).
  - `[18..23]`: NED velocity vector: $V_x$ (North), $V_y$ (East), $V_z$ (Down) in 0.1 m/s.
  - `[24..29]`: Pitch, Roll, Yaw Euler angles (i16 LE, 0.1° resolution).
  - `[32..35]`: `controller_state` bitfield (`0x02` on-ground, `0x04` in-air, `0x08` motors spinning, `0x8000` GPS velocity mode active).
  - `[36]`: GPS satellite count.
  - `[38]`: **Motor start failure reason byte:** Must be `0x00` to permit arming. Non-zero values indicate compass calibration required (`0x02`), IMU warming up/calibrating (`0x01`), or battery error (`0x04`).
- **OSD Home Point (`0x09/0x42`, 2 Hz, 34 bytes):**
  - Transmits Home longitude, latitude, altitude, RTH trigger state, and failsafe RTH return height (`g_config.go_home.fixed_go_home_altitude_0`).
- **Smart Battery Dynamic (`0x0d/0x02`, 2 Hz, 21 bytes):**
  - Pack voltage (mV), current draw (mA), remaining capacity (mAh), temperature (0.1°C), and state-of-charge percentage.
- **Vision/ToF Distance (`0x09/0x6a`, 10 Hz, 13 bytes):**
  - Real-time obstacle distance in centimeters for Front (ch A), Rear (ch B), Left (ch C), and Right (ch D).

### 4.2 Video Stream Decryption (Port 8914)
- Live video arrives over TCP port 8914.
- **Packet Structure:** Each frame begins with a 16-byte header:
  - Magic `0x5506` (2 bytes)
  - 32-bit packet length
  - 32-bit little-endian frame/sequence counter
- **Decryption:** The body is decrypted with **AES-CTR** using the session key derived from the video handshake, with IV formatted as:
  $$\text{IV} = [0\times00 \times 8 \parallel \text{counter}_{LE} \parallel 0\times00 \times 4]$$
- **H.264 Reconstruction:** The decrypted stream yields standard H.264 Annex B NAL units (SPS `0x67`, PPS `0x68`, IDR keyframe `0x65`, non-IDR slice `0x61`), routed into Android's `MediaCodec` decoder configured with a low-latency rendering `SurfaceView`.

---

## 5. Phase 4: Flight Execution, Maneuvering & Landing

```
        Physical RC Sticks                   Flight Controller (0x03)
     [CSC Inward Diagonals] ───────────────> Arm ESCs (Motors idle @ 1200 RPM)
                                                        │
   Mobile App: AutoTakeoff (0x03 / 0x01) ──────────────> Spool up props, climb to 1.2m,
                                                         lock Home Point & hover
                                                        │
        Physical RC Sticks                   OcuSync RF Direct Link
   (Pitch, Roll, Yaw, Throttle) ───────────> 10-20ms closed-loop flight attitude
                                                        │
   Mobile App: AutoLand (0x03 / 0x0C) ─────────────────> Descent @ 1.5 m/s
                                                         At 0.5m: Downward ToF detects ground
                                                         Descent slows to 0.3 m/s
                                                         Touchdown: Vertical velocity = 0
                                                         Cut motors, disarm ESCs
```

### 5.1 Takeoff & Motor Arming
- **Method A (Physical Stick Gesture - CSC):**
  The pilot pulls both RC sticks simultaneously to the bottom-inner (or bottom-outer) diagonal corners. The FC reads raw stick channels over OcuSync, verifies `startFailReason == 0`, and arms the ESCs. Propellers idle at ~1200 RPM. Pushing the left stick (Mode 2 throttle) up initiates takeoff.
- **Method B (App Automated Takeoff):**
  User slides the "Takeoff" slider. The app sends `cmd_set=0x03, cmd_id=0x01` (`payload = 0x01`). The FC automatically spools motors, climbs vertically to 1.2 meters, checks GPS lock stability, locks Home Point coordinates into memory, and enters hover.

### 5.2 Flight Control Dynamics
- **Primary Flight Controls:** Handled directly between the physical RC sticks and the aircraft over OcuSync RF frames (bypassing the mobile app to ensure <20 ms latency).
- **Virtual Stick Control (App SDK Mode):** When executing programmatic flights or missions, the app sends Virtual Joystick frames (`cmd_set=0x03, cmd_id=0x06`) at 10 Hz containing float values for Pitch, Roll, Yaw, and Vertical Throttle.
- **Gimbal Pitch Control:** The RC left index dial transmits rate/angle commands to the Gimbal subsystem (`cmd_set=0x04, cmd_id=0x0c`).

### 5.3 Landing & Disarming Sequence
1. **Initiation:** The pilot holds throttle down at low altitude, presses RTH, or the app sends `flyc_auto_land` (`cmd_set=0x03, cmd_id=0x0c` or `FunctionControl` `0x03/0x2a`).
2. **Controlled Descent:** The aircraft descends at ~1.5 m/s.
3. **Precision Surface Sensing:** At ~10m, downward monocular/binocular vision and ultrasonic/ToF sensors activate. At 0.5m above ground, descent velocity slows to ~0.3 m/s.
4. **Touchdown Verification:** When the landing gear contacts the ground:
   - The barometer and vertical IMU detect that descent has stopped ($V_z \approx 0$).
   - Throttle remains low, but altitude no longer decreases.
   - The FC confirms touchdown, cuts PWM driving signals to the motor ESCs within 500ms, and sets `controller_state` flag `on_ground` (`0x02`) while clearing `in_air` (`0x04`) and `motor_on` (`0x08`).

---

## 6. Phase 5: Shutdown & Power-Off

1. **Power-Off Trigger:** The pilot presses and holds the battery power button for 3 seconds.
2. **Gimbal Parking:** The gimbal motor driver gently relaxes torque and drives the camera pitch axis forward/level into its parked travel position.
3. **Flight Log Commit:** The Ambarella Linux OS and STM32 FC flush cached in-memory ring buffers and commit flight records (`.DAT` blackbox logs) to internal eMMC flash (`/data/`).
4. **Camera Unmount:** The media filesystem synchronizes dirty FAT32/exFAT blocks and closes open MP4/MOV container headers.
5. **Bus Power Cut:** The BMS commands the primary power FET switches open. All DC voltage rails collapse.
6. **RC Shutdown:** Pilot powers down the RC; the OcuSync RF carrier ceases and the USB AOA link unbinds.

---

## 7. Phase 6: Aircraft Storage Interaction & Gallery Architecture

The DJI Mavic 2 Pro (wm240) exposes dual storage targets managed by the Ambarella H2 core system:
1. **Internal Storage:** 8 GB high-speed onboard eMMC (partition mounted at `/data/media` or `/media/mmcblk0p1`).
2. **External Storage:** Removable MicroSD card (slot mounted at `/sdcard` or `/media/card`).

Interacting with storage and presenting photos/videos in the app's gallery uses two distinct architectures depending on connection mode:

```
┌────────────────────────────────────────────────────────────────────────┐
│                        DJI Media Storage System                        │
└────────────────────────────────────────────────────────────────────────┘
          │                                              │
          ▼                                              ▼
┌─────────────────────────────────┐   ┌───────────────────────────────────┐
│     In-Flight / RC OcuSync      │   │     Wi-Fi Direct / QuickTransfer  │
│        (DUML Protocol)          │   │         (HTTP REST API)           │
├─────────────────────────────────┤   ├───────────────────────────────────┤
│ • cmd_set = 0x02 (Camera)       │   │ • Connects to 192.168.2.1:80      │
│ • 0x02/0x10: Set Mode (Playback)│   │ • GET /cgi-bin/media/list.cgi     │
│ • 0x02/0x2d: MultiPreview Grid  │   │ • GET /cgi-bin/media/thumb.cgi    │
│ • 0x02/0x4a: Chunked DL Stream  │   │ • HTTP Range: full file downloads │
└─────────────────────────────────┘   └───────────────────────────────────┘
```

### 7.1 Method 1: In-Flight DUML Protocol (Over OcuSync & USB RC Link)

This is the standard mechanism used inside DJI GO 4 while linked over the remote controller.

#### 1. Camera Work Mode Switch (`0x02/0x10`)
The camera cannot record 4K video while simultaneously random-seeking storage. To view media, the app switches the camera mode:
- **Command:** `cmd_set=0x02, cmd_id=0x10`
- **Payload:**
  - `0x00` = Photo Mode
  - `0x01` = Video Mode
  - `0x02` = **Playback Mode**
  - `0x03` = **Download Mode**
- Switching to Playback stops the live camera sensor feed and switches the Ambarella DSP to media decoding.

#### 2. Storage Selection & State
- **Query Storage State:** `cmd_set=0x02, cmd_id=0x71` (`DataCameraGetPushStorageInfo`). Returns total capacity, remaining free space, file system type, and currently selected storage target (`0x00` = SD card, `0x01` = Internal eMMC).
- **Select Storage Location:** `cmd_set=0x02, cmd_id=0x74` with payload `0x00` (SD Card) or `0x01` (Internal storage).
- **Format Media:** `cmd_set=0x02, cmd_id=0x72`.

#### 3. Gallery Playback & Multi-Preview Navigation
- **Playback Status Push (`0x02/0x80` / `0x02/0x2c`):** The camera pushes `DataCameraGetPushPlaybackStatus` containing:
  - Total file count in current storage
  - Current selected file index
  - Current file type (`0` = JPEG, `1` = DNG RAW, `2` = MP4, `3` = MOV)
  - Video duration / photo resolution
- **Interactive Browsing (`cmd_set=0x02, cmd_id=0x2d`):**
  - `EnterMultiPreview`: Instructs the camera to render an on-aircraft **3×3 or 4×2 thumbnail grid** and encode that grid directly into the H.264 video stream. The app renders the video feed and maps user touch coordinates to thumbnail indices.
  - `NextFile` / `PrevFile` / `JumpToFile(index)`: Selects items.
  - `SingleFilePreview`: Displays a high-resolution preview of the selected image.
  - `PlayVideo` / `PauseVideo` / `Scrub(ms)`: The camera decodes the recorded video file on the drone and streams it across the live downlink.

#### 4. DUML Chunked Media Download (`0x02/0x4a` - `0x02/0x4c`)
To pull actual image bytes over the RC link:
1. **Download Request (`0x02/0x4a`):** App sends file index and target sub-type (`0` = 120×80 thumbnail, `1` = 1080p screen-nail preview, `2` = full-resolution original file).
2. **Data Streaming (`0x02/0x4b`):** The camera responds with sliced packets containing packet sequence, byte offset, and raw data chunks (512 to 1024 bytes per frame).
3. **ACK / Flow Control (`0x02/0x4c`):** App returns sequence window acknowledgments until the byte count matches the file header size.

---

### 7.2 Method 2: High-Speed Wi-Fi Direct / QuickTransfer (HTTP REST API)

When connecting the phone directly to the aircraft Wi-Fi access point (e.g. `192.168.2.1` or `192.168.42.2` over USB RNDIS), as implemented in `OffloadManager.kt`:

#### 1. Media File Index Query
The mobile app queries the onboard web daemon via HTTP GET:
```http
GET http://192.168.2.1/cgi-bin/media/list.cgi HTTP/1.1
Host: 192.168.2.1
```
The drone returns a JSON catalog of recorded media:
```json
{
  "MediaFileList": [
    {
      "FilePath": "/DCIM/100MEDIA/DJI_0001.JPG",
      "Size": 8345120,
      "DateTime": "2026:07:06 14:22:10",
      "Duration": 0,
      "Type": "JPG"
    },
    {
      "FilePath": "/DCIM/100MEDIA/DJI_0002.MP4",
      "Size": 524288000,
      "DateTime": "2026:07:06 14:25:00",
      "Duration": 42,
      "Type": "MP4"
    }
  ]
}
```

#### 2. Thumbnail & Screen-Nail Retrieval
Instead of downloading large 20–50 MB raw files, the gallery fetches embedded thumbnails:
```http
GET http://192.168.2.1/cgi-bin/media/thumb.cgi?path=/DCIM/100MEDIA/DJI_0001.JPG HTTP/1.1
```
The Ambarella SoC extracts the embedded EXIF thumbnail or fast-decodes an I-frame preview, streaming back a small JPEG image rendered in the app's Compose grid (`GalleryScreen.kt`).

#### 3. Full File Download
When the user taps "Download" or opens full-screen view:
- The app issues direct HTTP GET requests with multi-threading and standard `Range: bytes=X-Y` headers:
  ```http
  GET http://192.168.2.1/DCIM/100MEDIA/DJI_0001.JPG HTTP/1.1
  Range: bytes=0-1048575
  ```
- Files are saved directly to the device's local gallery (`/sdcard/DCIM/GlassFalcon/`) where `LocalFolderMediaRepository.kt` indexes them for local offline viewing and video playback via ExoPlayer.

---

## 8. Summary Checklist of Subsystems & Command IDs

| Subsystem | Module ID | Command Set | Key Commands / Handshakes |
|---|---|---|---|
| **Flight Controller** | `0x03` | `0x03` | `0x10`/`0x11` (Activation), `0xDA` (Burst), `0x20` (Mobile GPS injection), `0x01` (AutoTakeoff), `0x0c` (AutoLand), `0x06` (Joystick) |
| **HMS / Security** | `0x11` | `0x11` | `0x15` (Enrollment), `0x43` (HMAC-SHA256 Auth Heartbeat — **clears 30m cap**) |
| **OSD / Telemetry** | `0x09` | `0x09` | `0x43` (OSD General @ 10 Hz), `0x42` (Home Point @ 2 Hz), `0x6a` (Obstacle ToF distance) |
| **Smart Battery** | `0x0b` / `0x0d` | `0x0d` | `0x02` (Battery Dynamic Telemetry @ 2 Hz) |
| **Camera & Gallery** | `0x01` | `0x02` | `0x10` (Set Mode: Photo/Video/Playback/Download), `0x71` (SD/Storage info), `0x2d` (MultiPreview grid), `0x4a`-`0x4c` (Chunked file transfer), `list.cgi` (HTTP offload) |
| **Gimbal** | `0x04` | `0x04` | `0x0c` (Gimbal speed/rate control), `0x05` (Gimbal status push) |
| **Remote Control** | `0x06` | `0x06` | `0x51` (RC buttons/wheel push), physical 11-bit OcuSync stick channels |
| **Video Downlink** | `0x09` | Port 8914 | 16-byte frame header, AES-CTR decryption, Annex B H.264 stream into `MediaCodec` |


---

## 9. Cryptographic Derivation, Key Provenance & Hardware Binding

### 9.1 RSA Key Infrastructure & Derivation Analysis

During the reverse-engineering of the DJI GO 4 application and wm240 platform, cryptographic keys were categorized across two architectural tiers:

```
┌────────────────────────────────────────────────────────────────────────┐
│                        DJI Cryptographic Tiers                         │
├───────────────────────────────────┬────────────────────────────────────┤
│ Application-Embedded Static Keys  │ Cloud Infrastructure Asymmetric    │
├───────────────────────────────────┼────────────────────────────────────┤
│ • Extracted RSA-2048 Private Key  │ • DJI Corporate RSA Private Key    │
│ • Whitebox HMAC-SHA256 Secret     │   (held securely on DJI servers)   │
│ • Scope: Identical in EVERY app   │ • Aircraft Hardcoded RSA PubKey    │
│ • Derivation: None (Compile-time) │   (550B, burned into STM32 flash)  │
│ • Binding: Global to APK version  │ • Scope: Per-database / Per-unlock │
└───────────────────────────────────┴────────────────────────────────────┘
```

#### 1. The Bundled RSA-2048 Private Key (`RSA_PRIVATE_KEY.pem` / `Mavic2Auth.kt`)
- **Extraction Source:** Extracted from Android runtime process heap memory dumps (`go4_frozen.gmsnap`) and native library `libDJIFlySafeCore.so`.
- **Derivation Mechanism:** **Not derived dynamically.** The key is an unencrypted, static compile-time asset embedded directly within the vendor's application binary.
- **Scope & Binding:**
  - **Per-User:** No. It does not incorporate user IDs, accounts, or telemetry.
  - **Per-Aircraft:** No. It does not incorporate aircraft UUIDs, serial numbers, or MAC addresses.
  - **Reality:** Every Android device running that specific version of DJI GO 4 holds the exact same RSA private key.
- **Protocol Role & Historical RE Finding:** Early research hypothesized that the `0x11/0x43` altitude limit unlock frame was signed using this RSA key. Subsequent live memory forensics and kprobe validation proved that the Flight Controller’s physical device gate actually uses **HMAC-SHA256** with the 32-byte secret ASCII key `"3b1c269783ae421b9e21ec32f41d6f6b"` (extracted from native keychain index 11).

#### 2. Cloud Infrastructure Asymmetric Keys (The Real Chain of Trust)
True asymmetric authentication is enforced on-aircraft to maintain the integrity of airspace restrictions:
- **FlySafe Geofence Database (`dji.nfzdb2.confumix` / `dji.nfzdb2.sig`):**
  - Signed offline by DJI's corporate RSA root key before release.
  - Validated by the Flight Controller using a **550-byte RSA Public Key** hardcoded into firmware ROM.
  - Binding: Global system-wide; rejects any database file not signed by DJI's private key.
- **Airspace Unlock Certificates (`flysafe_user_license.db` / `geo_unlock.db`):**
  - Generated when an operator receives authorization through the DJI FlySafe portal.
  - Signed by DJI Cloud with the user ID, drone serial number, and polygon boundaries.
  - Binding: **Cryptographically bound to BOTH the specific Aircraft Serial Number and the User Account.**

---

### 9.2 The Activation Token (`activation_token.bin` / `onboard_token`)

The 64-byte binary token located at `android/app/src/main/assets/flysafe/activation_token.bin` corresponds to `onboard_token.kv1`:

```hex
2e 8f 2b 0d bc 13 3b ad 79 38 26 a5 50 4a 4b 48
9e c3 33 46 31 59 58 de 46 98 f8 ff a0 c1 9e 33
bf df ce 34 fd ba 3d 5b ad 8a bd 2c a2 75 51 b2
b7 63 2d 81 3a c7 59 59 a7 b4 cd ff f5 e8 26 bd
```

#### Generation & Lifecycle:
1. **Initial Device Handshake:** When first connected, the app reads hardware serial numbers from the Flight Controller (`0x03`), Core Board (`0x28`), and Camera (`0x01`).
2. **Cloud Registration:** The app issues an HTTPS request to `https://service-api.dji.com/api/v3/device/activation` passing the aircraft serial, MAC `2E 8C E3 FE`, account identifier (`<user_id>`), and phone timestamp.
3. **Cryptographic Issuance:** DJI's servers generate an `onboard_token` (`kv1` and `kv2`) containing a signed hash of the aircraft's hardware UID.
4. **Flashing to NVRAM (`0x03/0x11`):** The app writes the 64-byte blob to the Flight Controller via DUML command `0x03/0x11`.
5. **Hardware Validation:** The Flight Controller verifies the token against its own internal serial number in factory OTP (One-Time Programmable) memory and stores it in NVRAM, flipping the hardware state from `FACTORY_UNACTIVATED` to `LEGAL_ACTIVE`.

#### Hardware Binding:
- **Binding:** **Bound to the AIRCRAFT.**
- The token is cryptographically tied to the unique hardware signature of that specific drone. Transferring `activation_token.bin` from Drone A to Drone B will fail verification on Drone B's Flight Controller.

---

### 9.3 Thought Experiment: Brand New Out-of-the-Box Drone (Never Online)

#### Scenario Constraints:
- A user unboxes a factory-sealed Mavic 2 Pro (wm240) that has never touched the internet or official DJI cloud servers.
- The user operates solely via an open-source flight controller (such as **GlassFalcon**).
- **Condition 1:** Zero personal data used (no user account, email, or personally identifiable information).
- **Condition 2:** Zero DJI-derived or DJI-controlled data or keys used.

#### Feasibility Matrix:

| Operational Dimension | Status | Technical Root Cause / Mechanism |
|---|:---:|---|
| **RF Link & Video Feed** | ⚠️ Partial | OcuSync 2.0 RF binds cleanly; video requires static AES session keys. |
| **Manual Motor Arm & Low Hover** | ✅ **Works** | Physical sticks (CSC) command FC directly; motors spin up, hover at 1.2m. |
| **Complete Privacy (Zero PII)** | ✅ **Works** | The `0x11/0x43` auth handshake uses nonces, device tokens, and math. **No user credentials or network calls are required.** |
| **Bypassing 30m Cap Without DJI Secrets** | ❌ **Fails** | **Firmware Hard Block.** The FC firmware is a closed cryptographic verifier expecting an HMAC-SHA256 signature calculated with DJI's secret key (`3b1c269783...`). |
| **Clearing Factory Unactivated NVRAM** | ❌ **Fails** | **Firmware Hard Block.** The FC expects a 64-byte `onboard_token` signed by DJI's cloud activation server matching the drone's OTP serial number. |
| **Airspace / No-Fly Zone Unlocks** | ❌ **Fails** | The FC validates geofence licenses against DJI's hardcoded 550-byte RSA public key. Third-party software cannot synthesize valid signatures. |

#### Architectural Conclusion:
1. **Privacy Independence:** Third-party software can control and fly the aircraft with **100% privacy and zero user tracking**. The protocol does not require transmitting personal identity to the drone or cloud.
2. **Cryptographic Independence:** Third-party software **CANNOT** lift the 30-meter altitude limit on a stock drone without utilizing DJI-derived cryptographic artifacts (specifically the HMAC-SHA256 authentication key and protocol frames). The restriction is enforced by closed-source Flight Controller firmware running on the onboard STM32 microcontroller. Unlocking the full flight envelope without DJI secrets would require an in-circuit firmware modification (JTAG flash override) or exploiting a firmware-level vulnerability.
