Private-server bot tests for Loop Lake rev 2 (mineflayer, port 25573, offline mode). Not part of the plugin.
Server dir layout expected next to the scripts: ../looplake_test (paper.jar + libraries, plugins/MinecraftMondayCore.jar, plugins/McmRace.jar,
plugins/McmRace/imported/looplake/{map.yml,blocks.mcmi.gz}); run-looplake.ps1 starts it and forwards cmd.txt lines to the console.
node ll2_tests.js <stage[,stage]>   stages: cp respawn norev traps wheel collide finish markers   (MAPID=looplake_cc runs the boat-collision control map)
Paths inside the scripts point at the original scratch location of the test run; adjust SP / BASE in ll2_lib.js.

ll3_tests.js (rev 2.1): CLIENT-DRIVEN boat tests. The bot owns its boat position and sends vehicle_move packets like a real client (server
velocity / entity teleports of that boat are ignored; only player position packets are obeyed). Stages: movers (all 29 movers: visible,
moving, hit effect seen by the client), respawn (every checkpoint spawn: boat y, client yaw, no death cycle), laneguard (put-back yaw along
the course), arrows. Run:  NODE_PATH=<repo>/tools/bot-harness/node_modules OUT=result.txt node ll3_tests.js movers,respawn,laneguard,arrows
Server dir: env LLBASE (default = the scratch looplake_test). Offline obstruction sweep (no server): python -I ../ll_sweep.py ../../../maps/looplake_v2
