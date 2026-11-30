#!/bin/sh
# runs tsf_tests.js for each map id given (server must be up with the maps in plugins/McmRace/imported); output to $OUT/<id>.txt
export NODE_PATH=${NODE_PATH:-../../../../../tools/bot-harness/node_modules}
for m in "$@"; do
  echo "mcm stop" >> "$TSFBASE/cmd.txt"; sleep 4
  MAPID=$m timeout 500 node tsf_tests.js 2>&1 | grep --line-buffered -av "^    at \|PartialRead" > "${OUT:-.}/$m.txt"
done
