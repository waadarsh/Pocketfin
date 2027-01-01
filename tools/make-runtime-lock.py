#!/usr/bin/env python3
"""Writes runtime/runtime.lock for a folder of runtime pieces (the output of pack-bootstrap.py).

Usage: make-runtime-lock.py <folder with jellyfin-bootstrap.tar.NNN.xz> <release tag> <out file>

The lock pins every piece by SHA-256. The app build (fetchRuntime in app/build.gradle) downloads the
pieces from the release of that tag on waadarsh/Pocketfin and refuses any file that differs.

The Jellyfin and FFmpeg versions in the lock are read from the files inside the pieces, and the README's
badges show them. The build does not use them. Needs xz 5.4 or newer.
"""
import hashlib
import io
import json
import os
import re
import subprocess
import sys
import tarfile

REPOSITORY = "waadarsh/Pocketfin"


def versions(folder, names):
    """The versions the packed server and FFmpeg give for themselves."""
    tar = b"".join(subprocess.run(["xz", "--decompress", "--stdout", os.path.join(folder, name)],
                                  capture_output=True, check=True).stdout for name in names)
    wanted = {
        "jellyfin": ("jellyfin.deps.json", rb"Jellyfin\.Common/(\d+(?:\.\d+)+)"),
        "ffmpeg": ("ffmpeg", rb"(?<![\w.])n?(\d+(?:\.\d+)+)-Jellyfin"),
    }
    found = {}
    with tarfile.open(fileobj=io.BytesIO(tar)) as archive:
        for member in archive:
            for key, (file, pattern) in wanted.items():
                if member.isfile() and os.path.basename(member.name) == file:
                    match = re.search(pattern, archive.extractfile(member).read())
                    if match:
                        found[key] = match.group(1).decode()
    missing = sorted(set(wanted) - set(found))
    if missing:
        sys.exit("no version found for " + ", ".join(missing))
    return found


def main(folder, tag, out):
    names = sorted(n for n in os.listdir(folder) if n.startswith("jellyfin-bootstrap.tar.") and n.endswith(".xz"))
    if not names:
        sys.exit("no pieces in " + folder)
    pieces = []
    for name in names:
        data = open(os.path.join(folder, name), "rb").read()
        pieces.append({"name": name, "size": len(data), "sha256": hashlib.sha256(data).hexdigest()})
    lock = {
        "tag": tag,
        "url": "https://github.com/%s/releases/download/%s/" % (REPOSITORY, tag),
        **versions(folder, names),
        "pieces": pieces,
    }
    with open(out, "w", newline="\n") as stream:
        json.dump(lock, stream, indent=2)
        stream.write("\n")
    print("%d pieces, %.1f MB" % (len(pieces), sum(p["size"] for p in pieces) / 1e6))


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    main(*sys.argv[1:])
