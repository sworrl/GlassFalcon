# Glass Falcon SDK — Firmware Tooling

The firmware side of the SDK: fetch, unpack, analyse, patch, and reflash wm240
(Mavic 2 Pro / Zoom) firmware. The heavy lifting is done by the vendored
[`dji-firmware-tools`](../../research/dji-firmware-tools) (o-gs) and the repo's
own fetch/patch scripts; this page ties them into one documented workflow.

> wm240 firmware is **IMaH v2** format: a `.tar.gz` of per-module `.sig` files,
> each AES-encrypted and signed. Do not mix with wm220/wm331 — keys differ.

## 1. Fetch

```bash
python3 tools/fw_fetch.py          # tries DJI's CDN for every known wm240 release
```

Firmware lands in `firmware/wm240/` (gitignored). DJI has largely stopped
serving old wm240 builds publicly; if the CDN 404s, source the `.bin`/`.tar.gz`
from the offline `firm_cache/` mirrors under `research/`.

## 2. Unpack & decrypt (IMaH)

```bash
cd research/dji-firmware-tools
python3 dji_imah_fwsig.py -vv -u -i wm240_0900_v01.00.0797_....sig
```

`dji_imah_fwsig.py` splits and decrypts the IMaH container into its component
modules. Per-module unpackers then apply:

| Tool | Module |
|---|---|
| `amba_fwpak.py` | Ambarella camera (`0801`) system image |
| `dji_mvfc_fwpak.py` | Flight-controller firmware blob |
| `dji_flyc_param_ed.py` | Extract / edit the FC **parameter table** |
| `dji_flyc_hardcoder.py` | Patch hard-coded FC limits |
| `amba_sys_hardcoder.py` | Patch camera-side restrictions |

## 3. Analyse FC parameters

```bash
python3 dji_flyc_param_ed.py -vv -x -i FC_module.bin   # dump params to JSON
```

The SDK ships the captured wm240 catalogue; load and diff it from Python:

```python
from glassfalcon import load_csv
params = load_csv("research/firm_cache/wm240_fc_params.csv")
print(len(params), "parameters")
```

## 4. Patch (FCC power, no-limit, etc.)

- [`research/DJI_FC_Patcher/patcher.py`](../../research/DJI_FC_Patcher) — FC
  patch sequences (dummy-verify and og-verify variants).
- [`research/jkson_fcc_mod`](../../research/jkson_fcc_mod) — FCC/booster region
  unlock via ADB.

Re-seal a modified module back into a flashable `.sig` with the `-p` (pack)
mode of `dji_imah_fwsig.py`.

## 5. Flash

Reflash over DUML (USB) — the SDK's `duml` transport carries the firmware
upgrade command set. **This is the dangerous step; a bad FC image can brick the
aircraft.** Verify checksums, keep a known-good image, and only flash firmware
you have unpacked and understood.

## Safety

This tooling is for research on hardware **you own**. Modifying flight-control
limits can make an aircraft unsafe or illegal to fly in your jurisdiction. You
are responsible for what you flash.
