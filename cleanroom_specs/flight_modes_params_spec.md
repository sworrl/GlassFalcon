# Flight Controller Parameter Tree & Smart Modes Specification

## 1. Flight Controller (FC) Parameter Tree

The Flight Controller (FC) manages configuration state via an internal parameter tree. The parameter tree can be queried and modified over the DUML protocol.

### 1.1 Parameter Access Operations
- **Read Parameter**: Send `GetParamByHash` (`cmd_set=0x03`, `cmd_id=0xF8`). The payload requires a 4-byte hash of the parameter name.
- **Write Parameter**: Send `SetParamByHash` (`cmd_set=0x03`, `cmd_id=0xF9`). The payload requires a 4-byte hash followed by the new parameter value.
- **Parameter Info**: Send `GetParamInfo` (`cmd_set=0x03`, `cmd_id=0x03`). The payload requires a 4-byte hash. Returns metadata including min, max, and default values.

### 1.2 Key Configuration Parameters

The tree follows the format `g_config.<category>.<name>`. Important non-security related fields include:

**Flight & Altitude Limits:**
- `g_config.flying_limit.max_height_0`: Maximum allowed flight altitude.
- `g_config.flying_limit.min_height_0`: Minimum allowed flight altitude.
- `g_config.flying_limit.max_radius_0`: Maximum allowed flight distance/radius.
- `g_config.advanced_function.height_limit_enabled_0`: Flag enabling altitude limits.
- `g_config.advanced_function.radius_limit_enabled_0`: Flag enabling radius limits.
- `g_config.novice_cfg.novice_func_enabled_0`: Beginner/Novice mode flag (limits speed and distance).

**Return to Home (RTH):**
- `g_config.go_home.fixed_go_home_altitude_0`: The altitude the aircraft will climb to before returning home.
- `g_config.go_home.go_home_method_0`: Configures the RTH behavior/pathing.
- `g_config.go_home.cur_height_gohome_enable_0`: Enables RTH at the current altitude without climbing.
- `g_config.go_home.adv_gohome_enable_0`: Advanced/Smart RTH enabling flag.

**Gimbal Control:**
- `g_config.pantilt.pitch_speed_0`: Gimbal pitch movement speed.
- `g_config.pantilt.roll_speed_0`: Gimbal roll movement speed.
- `g_config.pantilt.yaw_speed_0`: Gimbal yaw movement speed.

**Sensor Calibrations (Read-only/System Maintained):**
- **Compass**: `g_config.compass.bias_x_0`, `g_config.compass.bias_y_0`, `g_config.compass.bias_z_0`, `g_config.compass.scale_x_0`, `g_config.compass.scale_y_0`, `g_config.compass.scale_z_0`.
- **IMU/GPS Offsets**: `g_config.imu_gps.imu_offset_x_0`, `g_config.imu_gps.imu_offset_y_0`, `g_config.imu_gps.imu_offset_z_0`.

---

## 2. Smart Flight Modes DUML Sequences

Non-security smart flight features rely on specific DUML command sets and sequences.

### 2.1 ActiveTrack
Handled by the Vision/Eye subsystem (`cmd_set=0x09`). 

* **Start Tracking (`cmd_id=0x01`)**
  * **Payload Structure (9 bytes):** 
    * `target_x` (u16 LE, normalized 0-10000)
    * `target_y` (u16 LE, normalized 0-10000)
    * `width` (u16 LE)
    * `height` (u16 LE)
    * `mode` (u8) (0 = Trace, 1 = Profile, 2 = Spotlight)
* **Update / Manual Override (`cmd_id=0x03`)**
  * **Payload Structure (17 bytes):** 
    * `pitch_rate` (f32 LE)
    * `roll_rate` (f32 LE)
    * `yaw_rate` (f32 LE)
    * `throttle` (f32 LE)
    * `ctrl_flag` (u8)
* **Stop Tracking (`cmd_id=0x02`)**
  * **Payload:** 1 byte (`0x00`).

### 2.2 Point of Interest (Hotpoint)
Handled by the Flight Controller (`cmd_set=0x03`).

* **Configure Hotpoint (`cmd_id=0x46`)**
  * **Payload Structure (34 bytes):**
    * `lat_rad` (f64 LE): Center point latitude in radians.
    * `lon_rad` (f64 LE): Center point longitude in radians.
    * `alt_m` (f64 LE): Orbit altitude in meters.
    * `radius_m` (f32 LE): Orbit radius in meters.
    * `velocity_ms` (f32 LE): Orbit velocity in m/s.
    * `direction` (u8): 0 = CW, 1 = CCW.
    * `heading` (u8): 0 = Center, 1 = Forward, 2 = Backward, 3 = Free.
* **Hotpoint Action (`cmd_id=0x47`)**
  * **Payload:** 1 byte indicating action (0 = Start, 1 = Stop, 2 = Pause, 3 = Resume).

### 2.3 QuickShot
Handled by the Vision/Eye subsystem (`cmd_set=0x09`).

* **Start QuickShot (`cmd_id=0x25`)**
  * **Payload Structure (8 bytes):**
    * `sub_mode` (u8) (1 = Dronie, 2 = Circle, 3 = Helix, 4 = Rocket, 5 = Boomerang, 6 = Asteroid).
    * `target_x` (u16 LE, normalized 0-10000)
    * `target_y` (u16 LE, normalized 0-10000)
    * `distance_m` (u16 LE)
    * `flag` (u8, typically set to 1)
* **Stop QuickShot (`cmd_id=0x26`)**
  * **Payload:** 1 byte (`0x00`).

### 2.4 Waypoint Missions
Can be implemented in two distinct ways depending on the required reliability and hardware limits:

* **Hardware Execution:** Handled by the Flight Controller (`cmd_set=0x03`).
  * **UploadWayPointMission (`cmd_id=0x10`)**
    * Submits a 74+ byte payload defining coordinates, speed limits, gimbal positioning, and automated actions (e.g., photo capture). The drone's FC handles execution autonomously once uploaded.
* **Software-level Execution (P-Controller):**
  * Continuously transmits `Joystick` inputs (`cmd_set=0x03, cmd_id=0x06`) over a high-frequency (e.g., 10 Hz) loop based on current telemetry (from `0x09/0x43` OSD push messages).
  * This allows overcoming hardware constraints on the maximum number of waypoints but requires an uninterrupted telemetry link.
