#!/usr/bin/env python3
"""Audit the Launcher native stack and the Player's two ARM packages."""
import argparse
import pathlib
import re
import struct
import subprocess
import sys
import tempfile
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
ABIS = {"arm64-v8a": 183, "armeabi-v7a": 40}
PLATFORM = {
    "libandroid.so", "libaaudio.so", "libc.so", "libdl.so", "libEGL.so", "libGLESv2.so", "libGLESv3.so",
    "libjnigraphics.so", "liblog.so", "libm.so", "libmediandk.so", "libOpenSLES.so", "libvulkan.so", "libz.so",
}
MPV = {
    "libavcodec.so", "libavdevice.so", "libavfilter.so", "libavformat.so", "libavutil.so",
    "libmpv.so", "libplayer.so", "libswresample.so", "libswscale.so",
}
COMPONENTS = MPV | {
    "libasskt.so", "libc++_shared.so", "libdovi_bridge.so", "libember_surface.so", "libffmpegJNI.so",
    "libgav1JNI.so", "libiamfJNI.so", "libmedia3_exoplayer_jni.so", "libmpeghJNI.so",
}


def dump(file, *flags):
    return subprocess.check_output(["readelf", *flags, str(file)], text=True)


def audit(apk):
    with zipfile.ZipFile(apk) as archive, tempfile.TemporaryDirectory() as directory:
        native = [entry for entry in archive.namelist() if entry.startswith("lib/") and entry.endswith(".so")]
        assert len(native) == len(set(native)), "Duplicate library paths"
        assert {entry.split("/")[1] for entry in native} == set(ABIS), "APK ABI inventory changed"
        for abi, cpu in ABIS.items():
            entries = {entry.split("/")[-1]: entry for entry in native if entry.startswith(f"lib/{abi}/")}
            assert COMPONENTS <= entries.keys(), (abi, "Missing native modules", COMPONENTS - entries.keys())
            assert not {"libiamf.so", "libmedia3ext.so", "libemv.so"} & entries.keys(), (abi, "Old or unaligned stack")
            libraries = {}
            for name, entry in entries.items():
                data = archive.read(entry)
                assert data[:4] == b"\x7fELF" and data[5] == 1 and struct.unpack_from("<H", data, 18)[0] == cpu, entry
                file = pathlib.Path(directory) / name
                file.write_bytes(data)
                needed = set(re.findall(r"\(NEEDED\).*\[(.*?)\]", dump(file, "-d")))
                assert needed <= entries.keys() | PLATFORM, (abi, name, needed - entries.keys() - PLATFORM)
                if name == "libffmpegJNI.so":
                    assert needed.isdisjoint(MPV), (abi, "Media3 audio linked against mpv FFmpeg")
                if abi == "arm64-v8a" and name in COMPONENTS:
                    for line in dump(file, "-lW").splitlines():
                        if line.strip().startswith("LOAD"):
                            assert int(line.split()[-1], 16) >= 16384, (name, "16 KiB alignment")
                if name == "libplayer.so":
                    assert b"[%s:%s] %s\0" not in data and b"[%s:%s] **\0" in data, (abi, "mpv logging")
                if name == "libdovi_bridge.so":
                    assert "dovi_parse_rpu" in dump(file, "-Ws") or b"dovi_parse_rpu" in data, (abi, "libdovi linked")
                exports, imports = set(), set()
                for line in dump(file, "--dyn-syms", "--wide").splitlines():
                    fields = line.split()
                    if len(fields) < 8 or not fields[0].endswith(":"):
                        continue
                    symbol = fields[7].replace("@@", "@")
                    if fields[6] != "UND":
                        exports.update((symbol, symbol.split("@")[0]))
                    elif fields[4] == "GLOBAL" and (symbol.startswith("_Z") or re.search(r"@LIB(?:AV|SW)", symbol)):
                        imports.add(symbol)
                libraries[name] = needed, exports, imports
            for name, (_, _, imports) in libraries.items():
                pending, seen, available = [name], set(), set()
                while pending:
                    child = pending.pop()
                    if child in seen or child not in libraries:
                        continue
                    seen.add(child)
                    deps, exports, _ = libraries[child]
                    available.update(exports)
                    pending.extend(deps)
                assert imports <= available, (abi, name, "Unresolved native symbols", sorted(imports - available))
            print(f"{abi}: expected engines, JNI logging, linkage and ELF alignment verified")


if __name__ == "__main__":
    options = argparse.ArgumentParser()
    options.add_argument("--apk", required=True, type=pathlib.Path)
    args = options.parse_args()
    for check in ("verify-iamf-native.py", "verify-hdr-surface.py", "verify-mpegh-native.py"):
        subprocess.run([sys.executable, str(ROOT / "scripts" / check)], check=True)
    audit(args.apk)
