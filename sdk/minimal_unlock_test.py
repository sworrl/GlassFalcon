#!/usr/bin/env python3
"""
Minimal unlock test — standalone 30 m novice-cap unlock.

Wire sequence (GO4 parity):
  1. 0x11/0x15 enrollment frame exactly once.
  2. 0x03/0xDA authorization burst (three captured GO4 frames) once.
  3. 0x11/0x43 signed auth frames at ~1 Hz.
  4. 0x03/0x20 mobile-GPS stream, first at connect+4.68 s then every 5 s.
  5. 0x03/0xDA keepalive every ~5 s.
NO config-table writes (0x03/0xf9 / 0x03/0xe3) — those re-lock the 30 m cap.

Usage:
  python minimal_unlock_test.py --port /dev/ttyUSB0
  python minimal_unlock_test.py --host 192.168.2.1 --port 10000
"""

import argparse
import sys
import time
from pathlib import Path

# Make the in-repo package importable without installing it first.
sys.path.insert(0, str(Path(__file__).parent / "python" / "src"))

from glassfalcon.duml import DUMLConnection
from glassfalcon.duml_cmds import (
    Mavic2Auth,
    UNLOCK_0XDA_BURST,
    UNLOCK_0XDA_KEEPALIVE,
    flyc_send_gps,
)

# First-burst offsets, anchored at transport connect (DJI GO 4 capture timing).
DA_BURST_DELAY_S = 4.38
GPS_INITIAL_DELAY_S = 4.68
GPS_INTERVAL_S = 5.0
DA_KEEPALIVE_INTERVAL_S = 5.0


def real_fix():
    """Return a REAL GPS fix (lat, lon) or None. Replace with your own source:
    Android phone GPS, gpsd, a USB GNSS receiver, etc. Never stream 0,0 or a
    hardcoded constant — the FC treats a bogus fix as untrusted and keeps the
    30 m cap.
    """
    # TODO: wire this to a real GPS source on the machine running the test.
    return None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--serial", help="serial port, e.g. /dev/ttyUSB0")
    ap.add_argument("--host", help="TCP host, e.g. 192.168.2.1")
    ap.add_argument("--tcp-port", type=int, default=10000)
    args = ap.parse_args()

    if args.serial:
        conn = DUMLConnection.open_serial(args.serial)
    elif args.host:
        conn = DUMLConnection.open_tcp(args.host, args.tcp_port)
    else:
        ap.error("pass --serial or --host")

    print("[*] DUML link open")
    t0 = time.time()

    try:
        # 1. Enrollment (once)
        print("[*] sending 0x11/0x15 enrollment frame")
        conn.send_cmd((0x11, 0x15, Mavic2Auth.get_initialization_frame()))

        burst_sent = False
        gps_first_sent = False
        last_gps_s = 0.0
        last_keepalive_s = 0.0

        while True:
            now = time.time()
            elapsed = now - t0

            # 2. 0x03/0xDA authorization burst (once, at GO4's connect+4.38 s)
            if not burst_sent and elapsed >= DA_BURST_DELAY_S:
                for cmd in UNLOCK_0XDA_BURST:
                    conn.send_cmd(cmd)
                    time.sleep(0.06)
                burst_sent = True
                last_keepalive_s = now
                print(f"[{elapsed:.2f}s] sent 0x03/0xDA unlock burst (3 frames)")

            # 3. 0x11/0x43 auth heartbeat (~1 Hz)
            conn.send_cmd((0x11, 0x43, Mavic2Auth.generate_frame()))

            # 4. 0x03/0x20 mobile-GPS stream (first at connect+4.68 s, then 5 s)
            fix = real_fix()
            if fix is not None and elapsed >= GPS_INITIAL_DELAY_S:
                if not gps_first_sent:
                    gps_first_sent = True
                    last_gps_s = now
                    conn.send_cmd(flyc_send_gps(fix[0], fix[1], int(now)))
                    print(f"[{elapsed:.2f}s] sent first mobile-GPS frame")
                elif now - last_gps_s >= GPS_INTERVAL_S:
                    last_gps_s = now
                    conn.send_cmd(flyc_send_gps(fix[0], fix[1], int(now)))
                    print(f"[{elapsed:.2f}s] sent periodic mobile-GPS frame")
            elif fix is None and elapsed >= GPS_INITIAL_DELAY_S:
                print(f"[{elapsed:.2f}s] WARNING: no real GPS fix available — 30 m cap will hold until one is provided")

            # 5. 0x03/0xDA keepalive every ~5 s after the burst
            if burst_sent and now - last_keepalive_s >= DA_KEEPALIVE_INTERVAL_S:
                last_keepalive_s = now
                conn.send_cmd(UNLOCK_0XDA_KEEPALIVE)
                print(f"[{elapsed:.2f}s] sent 0x03/0xDA keepalive")

            time.sleep(1.0)
    except KeyboardInterrupt:
        print("\n[*] closing session")
    finally:
        conn.disconnect()


if __name__ == "__main__":
    main()
