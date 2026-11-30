# Prompt for the mini PC (paste into Claude Code there)

Copy everything in the box below into Claude Code on the mini PC, opened in the server folder.

```text
You are setting up and updating the Minecraft Championships server on this PC from GitHub.
Repo: https://github.com/jtaomas/minecraftchampionships (branch main). I am a contributor with push access.

Goal: this PC ends up with exactly the server that is on GitHub (code, plugin jars, configs and map/world files),
it starts cleanly, and after a championship the results get pushed so the website
https://jtaomas.github.io/minecraftchampionships/ updates.

1. Find the repo folder (the one with paper.jar, start-mcm-server.bat and plugins/). If it does not exist yet,
   clone it: git clone https://github.com/jtaomas/minecraftchampionships.git Mcc. It is a few GB, so let it finish.
2. Make sure the Minecraft server is NOT running before touching files (check for a java process listening on
   port 25580; if one is running, ask me before stopping it — a running server rewrites world files and breaks the pull).
3. Check `git status`. Local changes to world region files (*.mca, level.dat, playerdata, stats, advancements),
   logs, cache or crash reports are just server runtime noise: discard them with `git restore` / `git checkout -- <path>`
   so GitHub's version wins. If there are local changes to code, configs or anything else I may have edited on
   purpose, show them to me and ask before discarding — offer to commit them on a branch first.
   Never run `git clean -fdx` (it would delete untracked worlds and the plugins/update folder).
4. Pull: `git fetch origin` then `git pull --rebase origin main`. If it fails because of local files, repeat step 3
   for the files it names. Do not force-push and do not rewrite history.
5. Check the jars: everything should already be in plugins/ (the main PC builds and commits them). If
   plugins/update/ has jars in it, that is fine; Paper installs them on the next start.
6. Java: the server needs Java 21. `start-mcm-server.bat` uses ..\java\bin\java.exe if it exists, otherwise `java`
   on PATH. Run `java -version`; if it is not 21, tell me to install Eclipse Temurin 21 (do not download it yourself
   without asking).
7. Ports on THIS PC (different from the main PC; GitHub's files use 25580 and 25581). After every pull, set:
   - server.properties: server-port=25565
   - plugins/MinecraftMondayCore/config.yml: resource-pack: port: 25582
   Never commit these two changes. Port 25565 (game) and 25582 (resource pack) are the ones forwarded on my router.
   Stop any other server on this PC (e.g. isolated-server) first so nothing else uses 25565 or 25582.
8. Start the server with start-mcm-server.bat (in its own window) and watch logs/latest.log until it prints
   "Done (". Report any ERROR lines or plugins that failed to enable. Then tell me it is ready.

Rules while the server is used on this PC:
- Do NOT commit world/region files, logs or playerdata from this PC; the main PC owns those. Only commit what
  I ask for. Before any push: `git pull --rebase --autostash origin main`, then push. If the push is rejected,
  pull --rebase again and retry; never use --force.
- If the main PC pushes again, stop the server first, then repeat steps 3-8.

After a championship (results for the website):
- The core writes the results itself after a real event (at least 24 players on teams) into
  plugins/MinecraftMondayCore/results/ (mcc<N>.json and index.html, maybe a photos/ folder).
- Commit ONLY that folder: `git add plugins/MinecraftMondayCore/results/` then
  `git commit -m "MCC results"`, `git pull --rebase --autostash origin main`, `git push origin main`.
- That push starts the GitHub Action "Results page" (.github/workflows/results-pages.yml), which republishes the
  website in about a minute. Check https://github.com/jtaomas/minecraftchampionships/actions for a green run and
  then open the website to confirm the new event shows. If the Action fails with a permissions error, tell me —
  the repo owner must allow "Read and write permissions" for workflows (Settings → Actions → General).
- If git asks for a login on push, use GitHub's sign-in (browser / Git Credential Manager) with my own account;
  never paste a password or token into chat.
```

## Notes for the owner

- The website updates from **any** push by a contributor that changes `plugins/MinecraftMondayCore/results/`. Your friend doesn't need anything else. Pages is already on and serves the `gh-pages` branch.
- Only one PC should run the event and write results. If both PCs commit results with the same MCC number, the second push will conflict. Pull first.
