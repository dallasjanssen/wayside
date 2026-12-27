#!/usr/bin/env bash
# Turns the source of the app this is a fork of into this app's names, in the current folder.
set -euo pipefail
O=Layby; o=layby; N=Wayside; n=wayside; U=${O^^}; V=${N^^}
for d in main test; do [ -d "app/src/$d/java/app/$o" ] && mv "app/src/$d/java/app/$o" "app/src/$d/java/app/$n"; done
find app/src -name "*$O*" | while read -r f; do mv "$f" "$(dirname "$f")/$(basename "$f" | sed "s/$O/$N/g")"; done
grep -rlIE "$O|$o|$U" . --exclude-dir=.git --exclude-dir=build --exclude=LICENSE --exclude='NOTICE*' --exclude=rename.sh --exclude=upstream.sh \
  | while read -r f; do [ "$f" = ./README.md ] || sed -i "s/$O/$N/g; s/$o/$n/g; s/$U/$V/g" "$f"; done
