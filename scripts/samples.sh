#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
dest=app/src/androidTest/assets
mkdir -p "$dest"
make_clip() {
    ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=128x96:rate=8 -t 10 \
        -c:v "$2" -threads 1 -pix_fmt yuv420p "$dest/clip.$1"
}
make_clip mp4 libx264
make_clip mkv libx265
make_clip avi mpeg4
make_clip webm libvpx-vp9
make_clip mov libx264
make_clip mpg mpeg2video
make_clip ts libx264
make_clip flv flv
make_clip wmv wmv2
make_clip 3gp mpeg4
