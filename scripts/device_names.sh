#!/usr/bin/env bash
# Builds the app's device-name table from Google Play's public device list.
#
#   bash scripts/device_names.sh <supported_devices.csv> <device_names.tsv>
#
# The list is UTF-16 CSV; the table is UTF-8 "model<TAB>name" lines that
# DeviceNames.kt reads. CI runs this on every build (the list is downloaded on
# GitHub, never on the owner's own connection) and reports a few known models
# as notices, so a change in Google's format shows on the run page.
set -euo pipefail

input="$1"
output="$2"
here="$(cd "$(dirname "$0")" && pwd)"

command -v gawk >/dev/null || sudo apt-get install -y -qq gawk >/dev/null

iconv -f UTF-16LE -t UTF-8 "$input" \
    | sed '1s/^\xEF\xBB\xBF//' \
    | tr -d '\r' \
    | gawk -v FPAT='([^,]*)|("([^"]|"")*")' -f "$here/device_names.awk" \
    > "$output"

count=$(wc -l < "$output")
size=$(du -k "$output" | cut -f1)
samples=""
for model in SM-A546E SM-G973F SM-S918B 2201117TG; do
    found=$(grep -i -m1 "^${model}"$'\t' "$output" | cut -f2 || true)
    samples="${samples} ${model}=${found:-?};"
done
echo "::notice title=Device names::${count} models, ${size} KB:${samples}"

if [ "$count" -lt 1000 ]; then
    echo "::warning title=Device names::only ${count} models; Google's list may have changed format"
fi
