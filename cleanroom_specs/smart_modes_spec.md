# Smart Flight Modes DUML Specification

## Overview
This specification details the abstract DUML command layouts for Smart Flight Modes, extracted from memory snapshots of the flight controller middleware (`dji.midware.data.model.P3`).

## 1. ActiveTrack (Vision/Eye Subsystem)
**Command Set:** `0x09` (Vision/Eye)

### Start ActiveTrack / Set Target
*   **CmdId:** `0x01`
*   **Description:** Initiates ActiveTrack by providing the target coordinates to the Vision system.
*   **Payload Layout:**
    *   `uint16_t target_x` : Center X coordinate of the bounding box (normalized 0-10000).
    *   `uint16_t target_y` : Center Y coordinate of the bounding box (normalized 0-10000).
    *   `uint16_t width`    : Bounding box width.
    *   `uint16_t height`   : Bounding box height.
    *   `uint8_t mode`      : Tracking mode (`0` = Trace, `1` = Profile, `2` = Spotlight).

### Update Tracking / Virtual Sticks
*   **CmdId:** `0x03`
*   **Description:** Updates the tracking behavior or provides manual overrides (pitch/roll rates).
*   **Payload Layout:**
    *   `float32 pitch_rate` : Pitch velocity override.
    *   `float32 roll_rate`  : Roll velocity override.
    *   `float32 yaw_rate`   : Yaw velocity override.
    *   `float32 throttle`   : Throttle / altitude rate.
    *   `uint8_t ctrl_flag`  : Bitmask for active overrides.

### Stop ActiveTrack
*   **CmdId:** `0x02`
*   **Payload:** `0x00` (Empty or single byte trigger).

## 2. Point of Interest (POI)
**Command Set:** `0x03` (Flight Controller)

### Set POI Parameters (Hotpoint)
*   **CmdId:** `0x46` (Set Hotpoint)
*   **Description:** Configures the POI orbit parameters.
*   **Payload Layout:**
    *   `float64 latitude`  : Target center latitude (radians).
    *   `float64 longitude` : Target center longitude (radians).
    *   `float64 altitude`  : Orbit altitude (meters).
    *   `float32 radius`    : Orbit radius (meters).
    *   `float32 velocity`  : Orbit angular/tangential speed (m/s).
    *   `uint8_t direction` : Direction (`0` = Clockwise, `1` = Counter-clockwise).
    *   `uint8_t heading`   : Aircraft heading (`0` = Center, `1` = Forward, `2` = Backward, `3` = Free).

### POI Execution Action
*   **CmdId:** `0x47`
*   **Description:** Starts, stops, or pauses the POI mission.
*   **Payload Layout:**
    *   `uint8_t action` (`0` = Start, `1` = Stop, `2` = Pause, `3` = Resume).

## 3. QuickShots
**Command Set:** `0x09` (Vision/Eye)

### Set QuickShot Mode and Start
*   **CmdId:** `0x25` (Set QuickShot Parameters)
*   **Description:** Configures and triggers a QuickShot sequence.
*   **Payload Layout:**
    *   `uint8_t sub_mode`  : QuickShot selection (`1` = Dronie, `2` = Circle, `3` = Helix, `4` = Rocket, `5` = Boomerang, `6` = Asteroid).
    *   `uint16_t target_x` : Visual target X center (if tracking a subject).
    *   `uint16_t target_y` : Visual target Y center (if tracking a subject).
    *   `uint16_t distance` : Max flight distance/radius limit (meters).
    *   `uint8_t action`    : `1` to initiate execution.
    
### Stop/Cancel QuickShot
*   **CmdId:** `0x26`
*   **Payload:** `0x00` (Empty or single byte cancel trigger).
