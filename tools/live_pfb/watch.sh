#!/usr/bin/env bash
# Live /pfb watcher for Claude's Monitor tool. Never misses a message across watcher restarts:
# prints every message newer than the cursor (last handled id), then follows the file.
# Mark a message handled with:  tools/live_pfb/watch.sh --done <id>
D=/c/Users/LeonS/Desktop/Mcc/plugins/MinecraftMondayCore/feedback
F="$D/to_claude.jsonl"; C="$D/claude-cursor.txt"
if [ "$1" = "--done" ]; then
  cur=$(cat "$C" 2>/dev/null || echo 0); [ "$2" -gt "$cur" ] && echo "$2" > "$C"; exit 0
fi
touch "$F"; [ -f "$C" ] || echo 0 > "$C"
cur=$(cat "$C")
n=$(wc -l < "$F")
head -n "$n" "$F" | python -c "
import sys,json
c=int(sys.argv[1])
for l in sys.stdin:
    l=l.strip()
    if not l: continue
    try: i=json.loads(l).get('id',0)
    except Exception: continue
    if i>c: print('[missed]', l)
" "$cur"
exec tail -n +$((n+1)) -F "$F" 2>/dev/null | grep --line-buffered .
