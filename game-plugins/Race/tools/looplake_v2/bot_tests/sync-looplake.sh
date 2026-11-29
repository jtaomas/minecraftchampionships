#!/bin/sh
SP="/c/Users/LeonS/AppData/Local/Temp/claude/3ce71e194a20101d/adb21d58-93cf-493d-abe5-7c5a160bc899/scratchpad"
T="$SP/looplake_test"; R="/c/Users/LeonS/Desktop/Mcc/game-plugins/Race"
cp "$R/target/McmRace.jar" "$T/plugins/McmRace.jar"
mkdir -p "$T/plugins/McmRace/imported/looplake"
cp "$R/maps/looplake_v2/map.yml" "$R/maps/looplake_v2/blocks.mcmi.gz" "$T/plugins/McmRace/imported/looplake/"
echo synced
