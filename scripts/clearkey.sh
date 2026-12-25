#!/usr/bin/env bash
# Recreates the encrypted sample of the Media3 study. The key is part of the test, not a secret.
# The byte ranges in clearkey.mpd have to be adapted afterwards.
set -euo pipefail
cd "$(dirname "$0")/../app/src/androidTest/assets"
ffmpeg -y -f lavfi -i testsrc2=size=160x90:rate=12:duration=12 -c:v libx264 -profile:v baseline \
    -g 24 -b:v 40k -pix_fmt yuv420p \
    -movflags +frag_keyframe+empty_moov+default_base_moof+dash \
    -encryption_scheme cenc-aes-ctr -encryption_key 00112233445566778899aabbccddeeff \
    -encryption_kid a7e61c373e219033c21091fa607bf3b8 clearkey.mp4
