#!/bin/sh
# Checks the 3D athlete against every distinct demo, in every body in bodies.txt, and lists the exercises that come out
# clean for all of them. The others keep the outline figure. Takes about half an hour. Needs JAVA_HOME and Blender.
set -eu
cd "$(dirname "$0")/../.."
poses=figure/build/pose-check
results=build/motion/ready
rm -rf "$results"
mkdir -p "$results"
jobs=${JOBS:-8}
while read -r body; do
    name=${body%%:*}
    MOTIONS=all BODIES=$body ./gradlew -q :figure:test --rerun --tests '*ExportPoseCheck*' < /dev/null
    k=0
    while [ "$k" -lt "$jobs" ]; do
        QUIET=1 STRIDE=1 PART=$k/$jobs RESULTS=$results/$name.$k.txt blender -b --factory-startup --python-exit-code 1 \
            -P tools/motion/contacts.py < /dev/null > "$results/$name.$k.log" 2>&1 &
        k=$((k + 1))
    done
    wait
    echo "$name: $(cat "$results/$name".*.txt | grep -c '^fail' || true) of $(cat "$results/$name".*.txt | wc -l | tr -d ' ') demos need work"
done < tools/motion/bodies.txt
python3 -I tools/motion/ready.py "$poses" "$results"
