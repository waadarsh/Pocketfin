#!/usr/bin/env python3
"""Fails if native code in an APK cannot be loaded on a device with 16 KB memory pages.

Usage: check-16kb.py <apk> ...

Every 64-bit ELF file is checked, whatever its name or place: the libraries and programs in lib/
(programs are packed as lib*.so), those under assets/, and those inside the server runtime
(assets/jellyfin-bootstrap.tar.NNN.xz). Each loadable segment must be aligned to 16 KB. A library
stored uncompressed in lib/ must also start on a 16 KB boundary of the APK. 32-bit files are only
counted: 16 KB pages are a 64-bit matter. Files that are not ELF, such as shell scripts, are skipped.

Some runtime pieces use the ARM64 filter of xz. That needs xz 5.4 or newer, either built into Python
or as the xz command (Git Bash has it); without one the check fails.
"""
import io
import lzma
import struct
import subprocess
import sys
import tarfile
import zipfile

PAGE = 16 * 1024
RUNTIME = "assets/jellyfin-bootstrap.tar."


def load_problem(data):
    """Why this 64-bit ELF file cannot be mapped with 16 KB pages, or None."""
    order = "<" if data[5] == 1 else ">"
    table = struct.unpack_from(order + "Q", data, 32)[0]
    size, count = struct.unpack_from(order + "HH", data, 54)
    for number in range(count):
        kind, _, offset, address, _, _, _, align = struct.unpack_from(order + "IIQQQQQQ", data, table + number * size)
        if kind != 1:  # PT_LOAD
            continue
        if align < PAGE or align & (align - 1):
            return "a LOAD segment is aligned to 0x%x" % align
        if (address - offset) % PAGE:
            return "a LOAD segment has address 0x%x at file offset 0x%x" % (address, offset)
    return None


class Report:
    def __init__(self):
        self.checked = self.skipped32 = 0
        self.bad = []

    def add(self, name, stream):
        head = stream.read(5)
        if head[:4] != b"\x7fELF":
            return
        if head[4] != 2:  # ELFCLASS64
            self.skipped32 += 1
            return
        try:
            problem = load_problem(head + stream.read())
        except (struct.error, IndexError):
            problem = "its ELF headers cannot be read"
        self.checked += 1
        if problem:
            self.bad.append("%s: %s" % (name, problem))


def unpack(piece):
    """One runtime piece, unpacked whole. Every piece is a complete .xz file of its own."""
    try:
        return lzma.decompress(piece)
    except lzma.LZMAError as error:
        try:
            return subprocess.run(["xz", "--decompress", "--stdout"], input=piece, capture_output=True,
                                  check=True).stdout
        except (OSError, subprocess.CalledProcessError):
            sys.exit("cannot unpack the runtime (%s): xz 5.4 or newer is needed" % error)


def data_offset(apk, entry):
    """Where the bytes of a zip entry start: after its local header, name and extra field."""
    apk.fp.seek(entry.header_offset + 26)
    name, extra = struct.unpack("<HH", apk.fp.read(4))
    return entry.header_offset + 30 + name + extra


def check(path):
    packed, runtime = Report(), Report()
    with zipfile.ZipFile(path) as apk:
        pieces = []
        for entry in apk.infolist():
            if entry.filename.startswith(RUNTIME):
                pieces.append(entry.filename)
                continue
            with apk.open(entry) as stream:
                packed.add(entry.filename, stream)
            if (entry.filename.startswith("lib/") and entry.filename.endswith(".so")
                    and entry.compress_type == zipfile.ZIP_STORED and data_offset(apk, entry) % PAGE):
                packed.bad.append("%s: stored uncompressed, but not on a 16 KB boundary of the APK" % entry.filename)
        if pieces:
            # Not one LZMAFile over the joined pieces: it silently stops at a stream it cannot read
            joined = io.BytesIO(b"".join(unpack(apk.read(name)) for name in sorted(pieces)))
            with tarfile.open(fileobj=joined, mode="r:") as tar:
                for member in tar:
                    if member.isfile():
                        runtime.add("runtime: " + member.name, tar.extractfile(member))

    print(path)
    for label, report in (("APK entries", packed), ("runtime (%d pieces)" % len(pieces), runtime)):
        print("  %s: %d 64-bit ELF files checked, %d 32-bit skipped, %d problems"
              % (label, report.checked, report.skipped32, len(report.bad)))
    for line in packed.bad + runtime.bad:
        print("  FAIL " + line)
    # Finding nothing to check means the APK is not what this script expects, so it must not pass
    for label, report in (("the APK", packed), ("the runtime", runtime)):
        if not report.checked:
            print("  FAIL no 64-bit ELF file found in " + label)
    return bool(packed.checked and runtime.checked and not packed.bad and not runtime.bad)


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    results = [check(path) for path in sys.argv[1:]]
    sys.exit(0 if all(results) else 1)
