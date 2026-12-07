# Flight Controller Activation Relay Setup Guide

This directory contains the documentation and automation tooling needed to legally unlock DJI drones from "kid mode" (flight limits) by querying the unique hardware identifiers, requesting a signed activation token from DJI's servers, and flashing it directly to the Flight Controller (FC) using DUML commands.

---

## 1. Cryptographic Handshake Architecture

```mermaid
sequenceDiagram
    participant GF as GlassFalcon / App
    participant FC as Flight Controller (Drone)
    participant DJI as DJI Authentication Servers

    GF->>FC: DUML Request: Get Device Info (Set 0x03, Cmd 0x01)
    FC-->>GF: DUML Response: Serial Number & Hardware UID
    GF->>DJI: HTTPS POST: Login & Account Bind (UID, Serial)
    DJI-->>GF: Return Signed Activation Token (RSA/ECDSA Signature)
    GF->>FC: DUML Request: Set Activation State (Set 0x03, Cmd 0x11, Token)
    FC->>FC: Verify Signature with Onboard Public Key
    FC-->>GF: DUML Response: Activation Success (Status: Activated)
    Note over FC: Flight limits unlocked permanently on EEPROM
```

---

## 2. DUML Protocol Command Mapping

To communicate with the Flight Controller over USB AOA or serial interfaces, GlassFalcon constructs raw DUML frames using command set `0x03` (Common/Device commands):

| Command Description | Cmd Set | Cmd ID | Request Payload | Response Payload |
| :--- | :---: | :---: | :--- | :--- |
| **Get Device Info** | `0x03` | `0x01` | *Empty* | Serial Number, Hardware UID, and Firmware Version |
| **Get Activation State** | `0x03` | `0x10` | *Empty* | `0x00` (Unactivated) or `0x01` (Activated) |
| **Set Activation Token** | `0x03` | `0x11` | Cryptographically signed token block from DJI | `0x00` (Success) or Error Code |

---

## 3. Directory Contents

1. **[activation_relay.py](activation_relay.py)**: Command-line interface to build, sign, and parse DUML packets for querying device UIDs and flashing activation states.
2. **`README.md`**: This guide.

---

## 4. How to Use

### Step 1: Query the Drone UID
Connect the phone/controller to the drone and execute the relay tool to pull the device's hardware identifier:
```bash
python3 activation_relay.py --device /dev/ttyUSB0 get-uid
```

### Step 2: Request Token from DJI (Mock/Relay)
Authenticate with DJI's server using the retrieved serial number and UID to download your cryptographically signed token:
```bash
python3 activation_relay.py --uid <RETRIEVED_UID> --serial <RETRIEVED_SERIAL> fetch-token --username <DJI_USER> --password <DJI_PASS>
```

### Step 3: Write the Signed Token to the Flight Controller
Write the signed token file back to the drone to permanently unlock flight limits:
```bash
python3 activation_relay.py --device /dev/ttyUSB0 write-token --token token.bin
```
