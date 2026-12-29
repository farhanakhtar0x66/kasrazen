#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
base=docs/production-readiness/athlete/athlete-v2.blend
out=build/motion
mkdir -p "$out"
for name in vertical_row one_leg_deadlift scapular_pull dead_hang; do
    blender -b --factory-startup "$base" -t 5 --python-exit-code 1 -P tools/motion/strength.py -- "$name" > "$out/$name.log" 2>&1
    ffmpeg -v error -y -framerate 60 -start_number 1 -i "$out/$name/f%04d.png" -pix_fmt yuv420p -c:v libx264 -crf 15 -g 60 -movflags +faststart "$out/${name}_form.mp4"
    cwebp -quiet -q 90 -resize 256 0 "$out/$name/f0091.png" -o "$out/${name}_demo.webp"
    ffprobe -v error -select_streams v:0 -show_entries stream=r_frame_rate,width,height,nb_frames -of csv=p=0 "$out/${name}_form.mp4"
done
