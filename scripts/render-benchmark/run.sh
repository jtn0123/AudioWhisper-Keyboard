#!/bin/bash
# Use the returned agent-device command, or "adb" for an isolated harness-only replay.
set -euo pipefail
cd "$(dirname "$0")/../.."
agent="${1:?usage: run.sh AGENT_DEVICE_COMMAND-or-adb compose-rust-or-hybrid}"
steady="$PWD/scripts/render-benchmark/device_steady.py"
if [ "$agent" = adb ]; then
    agent="$PWD/scripts/render-benchmark/adb-input.sh"
elif [ "$agent" != "$steady" ]; then
    # Every call then rides out agent-device's own failures, retried only when that is safe
    # (device_steady.py, E30 and E35).
    export AGENT_DEVICE="$agent"
    agent="$steady"
fi
renderer="${2:?renderer required}"
case "$renderer" in compose|rust|hybrid) ;; *) echo "Expected compose, rust or hybrid" >&2; exit 1 ;; esac
: "${ANDROID_SERIAL:?Set ANDROID_SERIAL to the device_open emulator serial}"
output="${3:-$PWD/build/stage3a-evidence}"
mkdir -p "$output"
# Reject an unfocused/configuration-recreated editor before sending a trial.
adb shell dumpsys input_method | grep -q 'mInputShown=true'
adb shell run-as com.jtn0123.renderprobe cat files/digest.json > "$output/$renderer-initial-digest.json"
python3 -I - "$output/$renderer-initial-digest.json" <<'CHECK'
import json, sys
if json.load(open(sys.argv[1]))["utf16_units"] != 0:
    raise SystemExit("Clear the benchmark editor before running a trial")
CHECK
# `cmd media_session volume --set` reports success but changes nothing on the android-36 AVD;
# set through AudioService and stop unless the readback matches. Alarm (4) has a minimum of 1.
mute_stream() {
    adb shell cmd audio set-volume "$1" "$2" >> "$output/host-muting.log" 2>&1
    local level
    level=$(adb shell cmd audio get-stream-volume "$1" | tr -d '\r' | sed -n 's/.*-> *//p')
    echo "stream $1 level $level" >> "$output/host-muting.log"
    [ "$level" = "$2" ] || { echo "Stream $1 is at ${level:-unknown}, not $2" >&2; exit 1; }
}
: > "$output/host-muting.log"
for stream in 1 2 3 5; do mute_stream "$stream" 0; done
mute_stream 4 1
# The probe's edit trace times each unit's arrival in the field (numbers only, never the text), so
# typing_verdict.py can tell a tap typed as a long press from a wrong key (E29).
edit_trace() {
    local request
    request=$(python3 -I -c 'import uuid; print(uuid.uuid4().hex)')
    adb shell am broadcast -a com.jtn0123.renderprobe.EDITS -p com.jtn0123.renderprobe \
        --es operation "$1" --es request "$request" > /dev/null
    for _ in $(seq 50); do
        if adb shell run-as com.jtn0123.renderprobe cat files/edits.json > "$2" 2> /dev/null \
            && grep -q "\"request\":\"$request\"" "$2"; then return 0; fi
        sleep 0.2
    done
    echo "The probe did not answer the edit trace request" >&2
    exit 1
}
edit_trace clear "$output/$renderer-cleared-edits.json"
adb logcat -d -s AndroidRuntime:E > "$output/$renderer-before-runtime.log"
adb logcat -c
# Stream the trial's log rather than dump it afterwards: aw_keyboard's main buffer is 256 KiB, and
# other processes' lines filled it until a dump kept ~100 of a trial's ~900 frames. The typing has
# a stream of its own, because typing_verdict.py needs every press's stamp and no other.
tags=(aw-render:D aw-compose:D aw-profile:D AndroidRuntime:E)
adb logcat -s "${tags[@]}" > "$output/$renderer-timing.log" &
whole=$!
adb logcat -s "${tags[@]}" > "$output/$renderer-typing-timing.log" &
typing=$!
trap 'kill "$whole" "$typing" 2> /dev/null || true' EXIT
# Stop a stream once it holds the buffer's last line, so no line still on its way is lost.
stop_stream() {
    local last
    last=$(adb logcat -d -s "${tags[@]}" | tail -1)
    for _ in $(seq 50); do
        if grep -qxF -- "$last" "$2"; then break; fi
        sleep 0.2
    done
    kill "$1"
    wait "$1" 2> /dev/null || true
}
positions=("60 1750" "165 1750" "275 1750" "380 1750" "110 1900" "215 1900" "325 1900" "435 1900" "220 2060" "325 2060" "435 2060" "540 2060")
batch=0
for position in "${positions[@]}"; do
    adb shell dumpsys gfxinfo com.jtn0123.audiowhisper.keyboard reset > /dev/null
    read -r x y <<< "$position"
    "$agent" press "$x" "$y" --count 25 --hold-ms 35 --interval-ms 85 > "$output/$renderer-actions-$batch.txt"
    adb shell dumpsys gfxinfo com.jtn0123.audiowhisper.keyboard framestats > "$output/$renderer-gfx-$batch.txt"
    batch=$((batch + 1))
done
adb shell run-as com.jtn0123.renderprobe cat files/digest.json > "$output/$renderer-typing-digest.json"
stop_stream "$typing" "$output/$renderer-typing-timing.log"
edit_trace publish "$output/$renderer-typing-edits.json"
adb shell dumpsys gfxinfo com.jtn0123.audiowhisper.keyboard reset > /dev/null
for _ in 1 2 3 4 5 6 7 8; do
    "$agent" longpress 275 1750 500 > /dev/null
done
adb shell dumpsys gfxinfo com.jtn0123.audiowhisper.keyboard framestats > "$output/$renderer-gfx-popup.txt"
adb shell run-as com.jtn0123.renderprobe cat files/digest.json > "$output/$renderer-popup-final-digest.json"
if [ "${4:-}" = glide ]; then
    adb shell dumpsys gfxinfo com.jtn0123.audiowhisper.keyboard reset > /dev/null
    python3 -I scripts/render-benchmark/gestures.py "$agent" "$output/glide" --glide-only
    adb shell dumpsys gfxinfo com.jtn0123.audiowhisper.keyboard framestats > "$output/$renderer-gfx-glide.txt"
fi
stop_stream "$whole" "$output/$renderer-timing.log"
if grep -Eq 'FATAL|AndroidRuntime|draw_error|post_error|hybrid_draw_error' "$output/$renderer-timing.log"; then
    echo "Runtime failure; inspect $output/$renderer-timing.log" >&2
    exit 1
fi
# Exits 3 when the digests differ only by stalled touches (E29), 1 for a wrong key or anything else;
# either way the reason is in $renderer-typing-verdict.json.
python3 -I -B scripts/render-benchmark/typing_verdict.py "$output" "$renderer"
printf 'Recorded %s: 300 key presses and 8 popup holds.\n' "$renderer"
