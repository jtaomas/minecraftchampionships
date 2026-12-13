# Applies the practice-mode hooks to the practice copy of MinecraftMondayPlugin.java (exact, single-match replacements).
$ErrorActionPreference = 'Stop'
$f = 'C:\Users\duoka\mcnetwork\mcc-src\plugin-src\com\mcm\MinecraftMondayPlugin.java'
$script:t = [IO.File]::ReadAllText($f)
$script:n = 0
function Set-Once([string]$old, [string]$new) {
    $old = $old -replace "`r`n", "`n"; $new = $new -replace "`r`n", "`n"
    $txt = $script:t -replace "`r`n", "`n"
    $count = ([regex]::Matches($txt, [regex]::Escape($old))).Count
    if ($count -ne 1) { throw "expected 1 match, found $count for: $($old.Substring(0, [Math]::Min(80, $old.Length)))" }
    $script:t = $txt.Replace($old, $new); $script:n++
}
if ($script:t.Contains('PracticeMode practice;')) { "already patched"; return }

Set-Once '    private McmGame activeExternal;' @'
    private McmGame activeExternal;
    /** Practice server mode (config practice.enabled); null-safe helpers below. */
    PracticeMode practice;
    private boolean practiceLobby(Player p) { return practice != null && practice.excludes(p); }
    private boolean inLobby(Player p) { return currentGame == GameType.LOBBY || practiceLobby(p); }
    // ---- bridge for PracticeMode
    boolean practiceGameRunning() { return currentGame != GameType.LOBBY; }
    String practiceRunningName() { return currentDisplay(); }
    boolean practiceStart(String id) { championshipMode = false; return startById(id); }
    void practiceStop(String msg) { championshipMode = false; returnToLobby(msg); }
    TeamScoring practiceScoring() { return scoring; }
'@

Set-Once '        results = new ChampionshipResults(this, scoring);' @'
        results = new ChampionshipResults(this, scoring);
        practice = new PracticeMode(this);
        getServer().getPluginManager().registerEvents(practice, this);
        if (getCommand("practice") != null) getCommand("practice").setExecutor(practice);
        if (practice.enabled()) getLogger().info("[practice] PRACTICE MODE: championships off, anyone can start a game from the compass.");
'@

Set-Once '        return p != null && !isStaff(p) && !(championshipMode && scoring.getTeam(p.getUniqueId()) == null);' `
         '        return p != null && !isStaff(p) && !practiceLobby(p) && !(championshipMode && scoring.getTeam(p.getUniqueId()) == null);'

Set-Once @'
    private void startChampionship(boolean mcc) {
        playlist.clear();
'@ @'
    private void startChampionship(boolean mcc) {
        if (practice != null && practice.enabled()) { getLogger().warning("[practice] championships are off on the practice server"); return; }
        playlist.clear();
'@

# startExternal: players outside the practice roster stay in the lobby, untouched
Set-Once @'
        for (Player p : Bukkit.getOnlinePlayers()) {
            scoring.ensurePlayer(p.getUniqueId());
            if (!isEventPlayer(p)) {
'@ @'
        for (Player p : Bukkit.getOnlinePlayers()) {
            scoring.ensurePlayer(p.getUniqueId());
            if (practiceLobby(p)) continue;
            if (!isEventPlayer(p)) {
'@
Set-Once @'
        McmFx.titleCard(Bukkit.getOnlinePlayers(), ChatColor.GOLD + "" + ChatColor.BOLD + g.displayName(), cardSub);
        McmFx.sound(Bukkit.getOnlinePlayers(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.4f, 1.3f);
        McmFx.sound(Bukkit.getOnlinePlayers(), Sound.BLOCK_BELL_USE, 0.9f, 0.8f);
'@ @'
        Collection<? extends Player> startAudience = practice != null ? practice.audience() : Bukkit.getOnlinePlayers();
        McmFx.titleCard(startAudience, ChatColor.GOLD + "" + ChatColor.BOLD + g.displayName(), cardSub);
        McmFx.sound(startAudience, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.4f, 1.3f);
        McmFx.sound(startAudience, Sound.BLOCK_BELL_USE, 0.9f, 0.8f);
'@

# returnToLobby: only the game's players are reset; lobby players keep what they are doing
Set-Once @'
        for (Player p : Bukkit.getOnlinePlayers()) {
            resetPlayer(p, GameMode.ADVENTURE);
            p.teleport(lobby);
            giveLobbyItems(p);
        }
    }
'@ @'
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (practiceLobby(p)) continue;
            resetPlayer(p, GameMode.ADVENTURE);
            p.teleport(lobby);
            giveLobbyItems(p);
        }
        if (practice != null) practice.onGameEnded();
    }
'@

# onJoin: in practice a joiner always lands in the lobby (the running game belongs to its roster)
Set-Once @'
        final String rejoinTeam = scoring.getTeam(p.getUniqueId());
        if (currentGame == GameType.LOBBY) {
'@ @'
        final String rejoinTeam = scoring.getTeam(p.getUniqueId());
        if (currentGame == GameType.LOBBY || (practice != null && practice.enabled())) {
'@

# lobby players keep lobby rules while a practice game runs
Set-Once @'
        if (currentGame == GameType.EXTERNAL) return; // external games handle their own rules
        if (e.getHand() != EquipmentSlot.HAND) return;
'@ @'
        if (currentGame == GameType.EXTERNAL && !practiceLobby(e.getPlayer())) return; // external games handle their own rules
        if (e.getHand() != EquipmentSlot.HAND) return;
'@
Set-Once @'
        ItemStack item = e.getItem();
        if (item == null) return;

        if (currentGame == GameType.LOBBY) {
'@ @'
        ItemStack item = e.getItem();
        if (item == null) return;

        if (inLobby(p)) {
'@
Set-Once @'
            if (currentGame == GameType.LOBBY && p.getGameMode() != GameMode.CREATIVE) {
                e.setCancelled(true);
            }
            return;
'@ @'
            if (inLobby(p) && p.getGameMode() != GameMode.CREATIVE) {
                e.setCancelled(true);
            }
            return;
'@
Set-Once @'
    public void onDropItem(PlayerDropItemEvent e) {
        if (currentGame == GameType.EXTERNAL) return; // external games handle their own rules
        if (currentGame == GameType.LOBBY && e.getPlayer().getGameMode() != GameMode.CREATIVE) {
'@ @'
    public void onDropItem(PlayerDropItemEvent e) {
        if (currentGame == GameType.EXTERNAL && !practiceLobby(e.getPlayer())) return; // external games handle their own rules
        if (inLobby(e.getPlayer()) && e.getPlayer().getGameMode() != GameMode.CREATIVE) {
'@
Set-Once @'
    public void onMove(PlayerMoveEvent e) {
        if (currentGame == GameType.EXTERNAL) return; // external games handle their own rules
        Location to = e.getTo();
        if (to == null) return;
        Player p = e.getPlayer();

        if (currentGame == GameType.LOBBY) {
'@ @'
    public void onMove(PlayerMoveEvent e) {
        if (currentGame == GameType.EXTERNAL && !practiceLobby(e.getPlayer())) return; // external games handle their own rules
        Location to = e.getTo();
        if (to == null) return;
        Player p = e.getPlayer();

        if (inLobby(p)) {
'@
Set-Once @'
    public void onDamage(EntityDamageEvent e) {
        if (currentGame == GameType.EXTERNAL) return; // external games handle their own rules
        if (!(e.getEntity() instanceof Player p)) return;
        if (currentGame == GameType.LOBBY || currentGame == GameType.PARKOUR || startFreezeTicks > 0) {
'@ @'
    public void onDamage(EntityDamageEvent e) {
        if (currentGame == GameType.EXTERNAL && !(e.getEntity() instanceof Player lp && practiceLobby(lp))) return; // external games handle their own rules
        if (!(e.getEntity() instanceof Player p)) return;
        if (inLobby(p) || currentGame == GameType.PARKOUR || startFreezeTicks > 0) {
'@
Set-Once @'
    public void onBlockBreak(BlockBreakEvent e) {
        if (currentGame == GameType.EXTERNAL) return; // external games handle their own rules
'@ @'
    public void onBlockBreak(BlockBreakEvent e) {
        if (practiceLobby(e.getPlayer())) { if (e.getPlayer().getGameMode() != GameMode.CREATIVE) e.setCancelled(true); return; }
        if (currentGame == GameType.EXTERNAL) return; // external games handle their own rules
'@
Set-Once @'
    public void onBlockPlace(BlockPlaceEvent e) {
        if (currentGame == GameType.EXTERNAL) return; // external games handle their own rules
'@ @'
    public void onBlockPlace(BlockPlaceEvent e) {
        if (practiceLobby(e.getPlayer())) { if (e.getPlayer().getGameMode() != GameMode.CREATIVE) e.setCancelled(true); return; }
        if (currentGame == GameType.EXTERNAL) return; // external games handle their own rules
'@
Set-Once @'
    public void onFood(FoodLevelChangeEvent e) {
        if (currentGame == GameType.EXTERNAL) return; // external games handle their own rules
'@ @'
    public void onFood(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player fp && practiceLobby(fp)) { e.setCancelled(true); return; }
        if (currentGame == GameType.EXTERNAL) return; // external games handle their own rules
'@
Set-Once @'
    private void joinTeamFromPad(Player p, Integer idx) {
        if (currentGame != GameType.LOBBY || idx == null
'@ @'
    private void joinTeamFromPad(Player p, Integer idx) {
        if (!inLobby(p) || idx == null
'@

# MCC compass list: in practice everyone sets up a game; no championship button
Set-Once @'
            lore.add(op ? ChatColor.GREEN + "▶ Click to play" : ChatColor.DARK_GRAY + "Minecraft Championships game");
            games.add(new MenuEntry(makeItem(g.icon(), ChatColor.AQUA + "" + ChatColor.BOLD + g.displayName(), lore.toArray(new String[0])),
                    op ? () -> pickMapThenStart(p, g.id()) : null));
        }
        MenuEntry header = op
'@ @'
            boolean prac = practice != null && practice.enabled();
            lore.add(prac ? practice.statusLine(g) : op ? ChatColor.GREEN + "▶ Click to play" : ChatColor.DARK_GRAY + "Minecraft Championships game");
            games.add(new MenuEntry(makeItem(g.icon(), ChatColor.AQUA + "" + ChatColor.BOLD + g.displayName(), lore.toArray(new String[0])),
                    prac ? () -> { p.closeInventory(); practice.openSetup(p, g); } : op ? () -> pickMapThenStart(p, g.id()) : null));
        }
        if (practice != null && practice.enabled()) op = false; // practice: no championship start, no admin row here (ops use /mcm)
        MenuEntry header = op
'@

# game context: practice options
Set-Once @'
        ExternalContext(McmGame game) { this.game = game; }
'@ @'
        ExternalContext(McmGame game) { this.game = game; }

        @Override public boolean practice() { return practice != null && practice.session() != null; }
        @Override public int practiceRounds(int configured) {
            PracticeMode.Session s = practice == null ? null : practice.session();
            return s != null && s.rounds() > 0 ? s.rounds() : configured;
        }
        @Override public List<String> practiceMaps() {
            PracticeMode.Session s = practice == null ? null : practice.session();
            return s == null ? List.of() : s.maps();
        }
'@

[IO.File]::WriteAllText($f, $script:t, (New-Object Text.UTF8Encoding $false))
"applied $script:n replacements"
