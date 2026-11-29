#!/bin/sh
cd "$(dirname "$0")"
: > ll2_final3.out
for g in markers cp,respawn,norev traps wheel,collide finish; do
  echo "mcm stop" >> ../looplake_test/cmd.txt; sleep 4
  echo "=== stage $g" >> ll2_final3.out
  timeout 400 node ll2_tests.js $g 2>&1 | grep -v "^    at \|PartialReadError" >> ll2_final3.out
done
echo "=== control map (boat-collision: true)" >> ll2_final3.out
echo "mcm stop" >> ../looplake_test/cmd.txt; sleep 4
MAPID=looplake_cc timeout 200 node ll2_tests.js collide 2>&1 | grep -v "^    at \|PartialReadError" >> ll2_final3.out
echo "mcm stop" >> ../looplake_test/cmd.txt
echo DONE >> ll2_final3.out
