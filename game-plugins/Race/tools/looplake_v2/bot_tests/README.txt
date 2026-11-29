Private-server bot tests for Loop Lake rev 2 (mineflayer, port 25573, offline mode). Not part of the plugin.
Server dir layout expected next to the scripts: ../looplake_test (paper.jar + libraries, plugins/MinecraftMondayCore.jar, plugins/McmRace.jar,
plugins/McmRace/imported/looplake/{map.yml,blocks.mcmi.gz}); run-looplake.ps1 starts it and forwards cmd.txt lines to the console.
node ll2_tests.js <stage[,stage]>   stages: cp respawn norev traps wheel collide finish markers   (MAPID=looplake_cc runs the boat-collision control map)
Paths inside the scripts point at the original scratch location of the test run; adjust SP / BASE in ll2_lib.js.
