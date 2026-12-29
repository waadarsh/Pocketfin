#!/bin/sh
# Makes the update patch for a release from the previous release's APK, and the checksum file of the new APK.
# Usage: tools/make-patch.sh OLD.apk NEW.apk OUTDIR     (run with bash or Git Bash; needs a JDK 17 or newer)
#
# Upload to the release:  NEW.apk  NEW.apk.sha256  NEW-from-OLDVERSION.patch
# Do not add a .sha256 for the patch: Pocketfin 1.3.0 takes any asset ending in .sha256 for the APK's checksum.
# The phone checks the APK it rebuilds against NEW.apk.sha256, so the patch needs no checksum of its own.
set -e
OLD=$1; NEW=$2; OUT=$3
[ -f "$OLD" ] && [ -f "$NEW" ] && [ -n "$OUT" ] || { echo "usage: $0 OLD.apk NEW.apk OUTDIR"; exit 1; }
OLDVERSION=$(basename "$OLD" | sed -n 's/^Pocketfin-v\([0-9][0-9.]*\(-beta\.[0-9]*\)\{0,1\}\)-.*\.apk$/\1/p')
[ -n "$OLDVERSION" ] || { echo "cannot read the version from the name of $OLD"; exit 1; }
HERE=$(dirname "$0")
NAME=$(basename "$NEW")
mkdir -p "$OUT"
PATCH="$OUT/${NAME%.apk}-from-$OLDVERSION.patch"
java -Xmx3g "$HERE/patchgen/PatchGen.java" "$OLD" "$NEW" "$PATCH"
# Rebuild and compare before anything is published
java -Xmx3g "$HERE/patchgen/PatchGen.java" apply "$OLD" "$PATCH" "$OUT/.rebuilt.apk"
cmp "$OUT/.rebuilt.apk" "$NEW"
rm -f "$OUT/.rebuilt.apk"
(cd "$(dirname "$NEW")" && sha256sum "$NAME") > "$OUT/$NAME.sha256"
ls -l "$PATCH" "$OUT/$NAME.sha256"
