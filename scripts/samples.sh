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

# Two audio tracks, subtitles and chapters for the engine tests.
extras=$(mktemp -d)
trap 'rm -rf "$extras"' EXIT
printf '1\n00:00:01,000 --> 00:00:11,000\nKadr\n' > "$extras/text.srt"
printf ';FFMETADATA1\n[CHAPTER]\nTIMEBASE=1/1\nSTART=0\nEND=5\ntitle=One\n[CHAPTER]\nTIMEBASE=1/1\nSTART=5\nEND=12\ntitle=Two\n' \
    > "$extras/chapters.txt"
ffmpeg -loglevel error -y \
    -f lavfi -i testsrc2=size=128x96:rate=8:duration=12 \
    -f lavfi -i sine=frequency=440:duration=12 -f lavfi -i sine=frequency=880:duration=12 \
    -i "$extras/text.srt" -i "$extras/chapters.txt" \
    -map 0:v -map 1:a -map 2:a -map 3:s -map_chapters 4 \
    -c:v libx264 -g 8 -threads 1 -pix_fmt yuv420p -c:a aac -b:a 32k -c:s srt \
    -metadata:s:a:0 language=eng -metadata:s:a:1 language=deu -metadata:s:s:0 language=deu \
    "$dest/tracks.mkv"
