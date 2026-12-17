package com.mcm;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Handles authentic Minecraft Monday Team & Holistic Split Scoring:
 * - Supports team sizes 1 (1v1/Solo Teams), 2 (Duos), 3 (Trios), 4 (Squads)
 * - Tracks both Individual Points and Holistic Team Totals
 * - Implements MCM Split Scoring: team survival & win bonuses split evenly across living teammates,
 *   or go 100% to a solo surviving clutch teammate!
 */
public class TeamScoring {

    public static final String[] TEAM_NAMES = {
            "Red", "Orange", "Yellow", "Lime", "Green",
            "Cyan", "Aqua", "Blue", "Purple", "Pink"
    };
    public static final Material[] TEAM_WOOLS = {
            Material.RED_WOOL, Material.ORANGE_WOOL, Material.YELLOW_WOOL, Material.LIME_WOOL, Material.GREEN_WOOL,
            Material.CYAN_WOOL, Material.LIGHT_BLUE_WOOL, Material.BLUE_WOOL, Material.PURPLE_WOOL, Material.PINK_WOOL
    };

    private int maxTeamSize = 4;
    /** How many of the {@link #TEAM_NAMES} are in use (team pads, menu slots, auto-balance). */
    private int activeTeams = 8;
    /** Registered team members (online or offline) by player; persisted to teams.yml. */
    private final Map<UUID, String> playerTeams = new HashMap<>();
    private final Map<UUID, Integer> playerPoints = new HashMap<>();
    /** Coins each team earned, credited to the team the player was on WHEN they earned them (a player who switches
     *  teams mid-event leaves their earlier coins with the old team). */
    private final Map<String, Integer> teamBank = new HashMap<>();
    /** Fraction of a coin owed to each player (multiplied awards such as 3 x 1.5 = 4.5). */
    private final Map<UUID, Double> coinCarry = new HashMap<>();
    /**
     * owner 2026-12-09: each player's RAW coins - what they earned before any team boost (short-team or manual) and the ELO-cap
     * nerf. Every individual leaderboard (top players this game, lobby boards, end of event) and the ELO rating use these;
     * team totals, team placements and the Dodgebolt qualification use the credited coins ({@link #playerPoints}, team bank).
     */
    private final Map<UUID, Integer> rawPoints = new HashMap<>();
    private final Map<UUID, Double> rawCarry = new HashMap<>();
    /**
     * owner 2026-12-16: BASE coins - raw coins without the game multiplier (later games pay x1.5, x2...), for the plaza
     * top-10 only. Kept beside the raw count; nothing else reads it. {@link #gameMultiplier} is set by the core only for
     * the duration of one game award.
     */
    private final Map<UUID, Integer> basePoints = new HashMap<>();
    private final Map<UUID, Double> baseCarry = new HashMap<>();
    private double gameMultiplier = 1.0;
    /** Last known names of registered players, so offline members can be listed. */
    private final Map<UUID, String> knownNames = new HashMap<>();
    /** Players marked as spectators/staff with /mcm spectate (persisted). */
    private final Set<UUID> spectators = new LinkedHashSet<>();
    /** Website-imported players who never joined yet: lower-case name -> team; applied on join (persisted as "pending"). */
    private final Map<String, String> pendingTeams = new java.util.LinkedHashMap<>();
    /** Registered players per team at the start of the current game (null = use the live count). */
    private final Map<String, Integer> sizeSnapshot = new HashMap<>();
    /** Players who are quitting right now (still listed online during the quit event). */
    private final Set<UUID> leaving = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Head-to-head pairing: team -> its opposing team (both directions), see {@link #setOpponents}. */
    private final Map<String, String> opponents = new HashMap<>();
    private boolean shortTeamBonus = true;
    /** owner 2026-12-07: ELO-cap coin nerf. Team -> how far its average ELO was over the cap (website, lock time); persisted. */
    private final Map<String, Integer> eloOver = new HashMap<>();
    /** owner 2026-12-07: admin-set short-team boost per team (/mcm boost), used instead of teams.size / size while the team is short. */
    private final Map<String, Double> boostOverride = new HashMap<>();
    /**
     * owner 2026-12-17 (Pink Parrots get 6 players): website-imported teams bigger than {@code teams.size} keep their size
     * (team -> imported size, at most {@link #MAX_IMPORTED_TEAM_SIZE}); persisted. Manual joins and auto-balance still stop
     * at {@code teams.size}; only a team-size change no longer trims these teams below their imported size.
     */
    private final Map<String, Integer> sizeAllowance = new HashMap<>();
    /** Largest team the website import may place (owner 2026-12-17: 6 for Pink, every other team stays at teams.size). */
    public static final int MAX_IMPORTED_TEAM_SIZE = 6;
    private boolean eloNerfEnabled = true;
    private int eloNerfPer100 = 5, eloNerfMax = 25;
    /** Players that never count as a side (staff, unteamed spectators): hidden from standings. */
    private java.util.function.Predicate<UUID> excluded = id -> false;
    private java.io.File file;
    /** Results log hook: told every whole-coin change of a player's score (see ChampionshipResults). */
    /**
     * {@code coins}: whole coins credited (with boost and nerf); {@code raw}: whole raw coins of the same credit (without them);
     * {@code boost}: the team boost applied (short-team or manual, 1.0 = none); {@code nerf}: the ELO-cap factor (1.0 = none, 0.9 = -10%).
     */
    public interface CoinListener { void onCoins(UUID id, int coins, int raw, String reason, double boost, double nerf); }
    private volatile CoinListener coinListener;
    public void setCoinListener(CoinListener l) { coinListener = l; }

    // ------------------------------------------------------------------ configuration / persistence

    /** Applies config (teams.size, teams.count, coins.short-team-bonus); does not move any registered player. */
    public void configure(int size, int count, boolean bonus) {
        maxTeamSize = Math.max(1, Math.min(5, size));
        activeTeams = Math.max(1, Math.min(TEAM_NAMES.length, count));
        shortTeamBonus = bonus;
    }

    /** Config coins.elo-cap-nerf: nerf = perHundred % per started 100 ELO over the cap, at most maxPercent %. */
    public void configureEloNerf(boolean enabled, int perHundred, int maxPercent) {
        eloNerfEnabled = enabled;
        eloNerfPer100 = Math.max(0, perHundred);
        eloNerfMax = Math.max(0, Math.min(100, maxPercent));
    }

    /** Replaces every team's "ELO over the cap" (team name -> points over; entries <= 0 are dropped) and saves. */
    public void setEloOver(Map<String, Integer> over) {
        eloOver.clear();
        if (over != null) for (Map.Entry<String, Integer> e : over.entrySet()) if (e.getValue() != null && e.getValue() > 0 && teamIndex(e.getKey()) >= 0) eloOver.put(e.getKey(), e.getValue());
        save();
    }

    public int eloOverOf(String team) { Integer o = team == null ? null : eloOver.get(team); return o == null ? 0 : o; }

    /** Coin nerf of a team in percent (0 = none): perHundred * ceil(over / 100), at most the max; 1-100 over = 5%, 101-200 = 10%. */
    public int eloNerfPercent(String team) {
        int over = eloOverOf(team);
        if (!eloNerfEnabled || over <= 0) return 0;
        return Math.min(eloNerfMax, eloNerfPer100 * (int) Math.ceil(over / 100.0));
    }

    /** Multiplier of every coin this player earns because of the ELO cap (1.0 = none, 0.9 = -10%). Not part of {@link #teamCoinFactor}. */
    public double teamNerfFactor(UUID id) {
        if (id == null) return 1.0;
        int pct = eloNerfPercent(playerTeams.get(id));
        return pct <= 0 ? 1.0 : (100 - pct) / 100.0;
    }

    public int getActiveTeams() { return activeTeams; }

    public void setActiveTeams(int n) { activeTeams = Math.max(1, Math.min(TEAM_NAMES.length, n)); }

    public boolean isTeamActive(String team) {
        for (int i = 0; i < activeTeams; i++) if (TEAM_NAMES[i].equals(team)) return true;
        return false;
    }

    public int teamIndex(String team) {
        for (int i = 0; i < TEAM_NAMES.length; i++) if (TEAM_NAMES[i].equals(team)) return i;
        return -1;
    }

    public void setExcluded(java.util.function.Predicate<UUID> excluded) {
        this.excluded = excluded == null ? id -> false : excluded;
    }

    public boolean isExcluded(UUID id) { return excluded.test(id); }

    /** owner 2026-12-15: online team members who sit out the running game (not playing it): left out of the live team size only. */
    private java.util.function.Predicate<UUID> sittingOut = id -> false;
    public void setSittingOut(java.util.function.Predicate<UUID> p) { this.sittingOut = p == null ? id -> false : p; }

    /** Loads plugin-data/teams.yml (teams, last known names, spectators). */
    public void load(java.io.File f) {
        file = f;
        playerTeams.clear();
        knownNames.clear();
        spectators.clear();
        pendingTeams.clear();
        eloOver.clear();
        boostOverride.clear();
        sizeAllowance.clear();
        if (f == null || !f.exists()) return;
        org.bukkit.configuration.file.YamlConfiguration y = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(f);
        org.bukkit.configuration.ConfigurationSection t = y.getConfigurationSection("teams");
        if (t != null) {
            for (String k : t.getKeys(false)) {
                try {
                    String team = t.getString(k);
                    if (team != null && teamIndex(team) >= 0) playerTeams.put(UUID.fromString(k), team);
                } catch (IllegalArgumentException ignored) { }
            }
        }
        org.bukkit.configuration.ConfigurationSection n = y.getConfigurationSection("names");
        if (n != null) {
            for (String k : n.getKeys(false)) {
                try { knownNames.put(UUID.fromString(k), n.getString(k, "")); } catch (IllegalArgumentException ignored) { }
            }
        }
        for (String s : y.getStringList("spectators")) {
            try { spectators.add(UUID.fromString(s)); } catch (IllegalArgumentException ignored) { }
        }
        org.bukkit.configuration.ConfigurationSection eo = y.getConfigurationSection("elo-over");
        if (eo != null) for (String k : eo.getKeys(false)) if (teamIndex(k) >= 0 && eo.getInt(k) > 0) eloOver.put(k, eo.getInt(k));
        org.bukkit.configuration.ConfigurationSection bo = y.getConfigurationSection("boost-override");
        if (bo != null) for (String k : bo.getKeys(false)) if (teamIndex(k) >= 0 && bo.getDouble(k) > 0) boostOverride.put(k, clampBoost(bo.getDouble(k)));
        org.bukkit.configuration.ConfigurationSection sa = y.getConfigurationSection("size-allowance");
        if (sa != null) for (String k : sa.getKeys(false)) if (teamIndex(k) >= 0 && sa.getInt(k) > 0) sizeAllowance.put(k, Math.min(MAX_IMPORTED_TEAM_SIZE, sa.getInt(k)));
        org.bukkit.configuration.ConfigurationSection pe = y.getConfigurationSection("pending");
        if (pe != null) {
            for (String k : pe.getKeys(false)) {
                String team = pe.getString(k);
                if (team != null && teamIndex(team) >= 0) pendingTeams.put(k.toLowerCase(java.util.Locale.ROOT), team);
            }
        }
    }

    /** Pending (never joined) website-import assignments, lower-case name -> team. */
    public Map<String, String> pendingTeams() { return new java.util.LinkedHashMap<>(pendingTeams); }

    public void setPending(String name, String team) {
        if (name == null || name.isBlank() || team == null) return;
        pendingTeams.put(name.toLowerCase(java.util.Locale.ROOT), team);
        save();
    }

    public void clearPending() {
        if (!pendingTeams.isEmpty()) { pendingTeams.clear(); save(); }
    }

    /** Removes and returns the pending team of this name (case-insensitive), or null. */
    public String claimPending(String name) {
        if (name == null) return null;
        String t = pendingTeams.remove(name.toLowerCase(java.util.Locale.ROOT));
        if (t != null) save();
        return t;
    }

    /** Unregisters every team member except marked spectators; returns who lost a team. */
    public List<UUID> clearNonSpectatorTeams() {
        List<UUID> removed = new ArrayList<>();
        for (UUID u : new ArrayList<>(playerTeams.keySet())) if (!spectators.contains(u)) { playerTeams.remove(u); removed.add(u); }
        save();
        return removed;
    }

    public void save() {
        if (file == null) return;
        org.bukkit.configuration.file.YamlConfiguration y = new org.bukkit.configuration.file.YamlConfiguration();
        for (Map.Entry<UUID, String> e : playerTeams.entrySet()) y.set("teams." + e.getKey(), e.getValue());
        for (Map.Entry<UUID, String> e : knownNames.entrySet()) {
            if (playerTeams.containsKey(e.getKey()) || spectators.contains(e.getKey())) y.set("names." + e.getKey(), e.getValue());
        }
        List<String> sp = new ArrayList<>();
        for (UUID u : spectators) sp.add(u.toString());
        y.set("spectators", sp);
        for (Map.Entry<String, String> e : pendingTeams.entrySet()) y.set("pending." + e.getKey(), e.getValue());
        for (Map.Entry<String, Integer> e : eloOver.entrySet()) y.set("elo-over." + e.getKey(), e.getValue());
        for (Map.Entry<String, Double> e : boostOverride.entrySet()) y.set("boost-override." + e.getKey(), e.getValue());
        for (Map.Entry<String, Integer> e : sizeAllowance.entrySet()) y.set("size-allowance." + e.getKey(), e.getValue());
        try {
            file.getParentFile().mkdirs();
            y.save(file);
        } catch (java.io.IOException ex) {
            Bukkit.getLogger().warning("[MCM] could not save " + file + ": " + ex);
        }
    }

    public void rememberName(UUID id, String name) {
        if (name == null || name.isBlank()) return;
        if (!name.equals(knownNames.put(id, name)) && (playerTeams.containsKey(id) || spectators.contains(id))) save();
    }

    public boolean isMarkedSpectator(UUID id) { return spectators.contains(id); }

    public void setMarkedSpectator(UUID id, boolean on) {
        if (on ? spectators.add(id) : spectators.remove(id)) save();
    }

    public int getMaxTeamSize() {
        return maxTeamSize;
    }

    public void setMaxTeamSize(int size) {
        maxTeamSize = Math.max(1, Math.min(5, size));
        for (String tName : TEAM_NAMES) {
            List<UUID> members = registeredMembers(tName);
            if (members.size() <= capacityOf(tName)) continue;   // owner 2026-12-17: an imported big team keeps its size
            // offline members go first, so online players keep their team as long as possible
            members.sort(Comparator.comparing((UUID u) -> Bukkit.getServer() != null && Bukkit.getPlayer(u) != null));
            while (members.size() > capacityOf(tName)) {
                UUID removed = members.remove(0);
                playerTeams.remove(removed);
                Player rp = Bukkit.getServer() == null ? null : Bukkit.getPlayer(removed);
                if (rp != null) {
                    rp.sendMessage(ChatColor.YELLOW + "Moved to Solo because team size was reduced to " + maxTeamSize + ".");
                }
            }
        }
        save();
    }

    /** Most players this team may hold: {@code teams.size}, or its imported size when the website gave it more (max 6). */
    public int capacityOf(String team) {
        Integer a = team == null ? null : sizeAllowance.get(team);
        return a == null ? maxTeamSize : Math.max(maxTeamSize, a);
    }

    /**
     * owner 2026-12-17: the website import's team sizes (team -> players, placed and pending). Teams above {@code teams.size}
     * keep that size (capped at {@link #MAX_IMPORTED_TEAM_SIZE}); every other allowance is dropped. Saves.
     */
    public void setSizeAllowances(Map<String, Integer> importedSizes) {
        sizeAllowance.clear();
        if (importedSizes != null) for (Map.Entry<String, Integer> e : importedSizes.entrySet()) {
            Integer n = e.getValue();
            if (n != null && n > maxTeamSize && teamIndex(e.getKey()) >= 0) sizeAllowance.put(e.getKey(), Math.min(MAX_IMPORTED_TEAM_SIZE, n));
        }
        save();
    }

    // ------------------------------------------------------------------ registered membership

    /** Registered members of a team, online or not. */
    public List<UUID> registeredMembers(String team) {
        List<UUID> out = new ArrayList<>();
        for (Map.Entry<UUID, String> e : playerTeams.entrySet()) if (team.equals(e.getValue())) out.add(e.getKey());
        return out;
    }

    public int registeredTotal() { return playerTeams.size(); }

    /** Copy of every registered player -> team (online or not). */
    public Map<UUID, String> registeredTeams() { return new HashMap<>(playerTeams); }

    public int registeredCount(String team) {
        int n = 0;
        for (String t : playerTeams.values()) if (team.equals(t)) n++;
        return n;
    }

    /** True if {@code id} cannot join {@code team}: it already holds {@code teams.size} other registered members. */
    public boolean isFullFor(UUID id, String team) {
        if (id != null && team.equals(playerTeams.get(id))) return false;   // owner 2026-12-17: a member of a 6-player team keeps his place
        int n = 0;
        for (Map.Entry<UUID, String> e : playerTeams.entrySet()) if (team.equals(e.getValue()) && !e.getKey().equals(id)) n++;
        return n >= maxTeamSize;
    }

    /** Joins a team unless it is full (registered members, online or not). Returns false if refused. */
    public boolean trySetTeam(UUID id, String team) {
        if (team != null && isFullFor(id, team)) return false;
        setTeam(id, team);
        return true;
    }

    /**
     * Team a new/unassigned player should fill: among the active teams with room, the one with the most free slots
     * (fewest registered members, online or not), first in {@link #TEAM_NAMES} order on a tie. Never a team outside
     * {@code teams.count}, never a ninth team while one of the eight has room. Null when every active team is full.
     */
    public String bestTeamFor(UUID id) {
        String best = null;
        int bestCount = Integer.MAX_VALUE;
        for (int i = 0; i < activeTeams; i++) {
            String t = TEAM_NAMES[i];
            if (id != null && t.equals(playerTeams.get(id))) continue;
            int n = registeredCount(t);
            if (n >= maxTeamSize) continue;
            if (n < bestCount) { best = t; bestCount = n; }
        }
        return best;
    }

    /** Puts an unteamed player on {@link #bestTeamFor} its best team; returns the team, the existing one, or null. */
    public String placeInBestTeam(UUID id) {
        String current = playerTeams.get(id);
        if (current != null) return current;
        String team = bestTeamFor(id);
        if (team != null) setTeam(id, team);
        return team;
    }

    /** Online player, registered player or cached offline player with that name; null if unknown. */
    public UUID findByName(String name) {
        if (name == null) return null;
        Player p = Bukkit.getPlayerExact(name);
        if (p != null) return p.getUniqueId();
        for (Map.Entry<UUID, String> e : knownNames.entrySet()) if (e.getValue().equalsIgnoreCase(name)) return e.getKey();
        OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(name);
        return op == null ? null : op.getUniqueId();
    }

    /** Name of a registered or known player ("Player" if never seen). */
    public String nameOf(UUID id) {
        Player p = Bukkit.getServer() == null ? null : Bukkit.getPlayer(id);
        if (p != null) return p.getName();
        String k = knownNames.get(id);
        if (k != null && !k.isBlank()) return k;
        return playerName(id);
    }

    /**
     * Auto-balance: re-registers the given online players across the first {@link #getActiveTeams()} teams as evenly as
     * possible (teams of size N and N-1, never above {@code teams.size}). Players registered but offline stay where they
     * are and count towards their team's size. Players who do not fit stay unteamed; returns how many.
     */
    public int autoBalance(Collection<? extends Player> eligible) {
        List<Player> list = new ArrayList<>(eligible);
        Set<UUID> ids = new HashSet<>();
        for (Player p : list) ids.add(p.getUniqueId());
        playerTeams.keySet().removeAll(ids);
        Collections.shuffle(list);
        int[] count = new int[activeTeams];
        for (String t : playerTeams.values()) {
            int i = teamIndex(t);
            if (i >= 0 && i < activeTeams) count[i]++;
        }
        int left = 0;
        for (Player p : list) {
            int best = -1;
            for (int i = 0; i < activeTeams; i++) {
                if (count[i] < maxTeamSize && (best < 0 || count[i] < count[best])) best = i;
            }
            if (best < 0) { left++; continue; }
            count[best]++;
            playerTeams.put(p.getUniqueId(), TEAM_NAMES[best]);
            rememberNameQuiet(p.getUniqueId(), p.getName());
        }
        save();
        return left;
    }

    private void rememberNameQuiet(UUID id, String name) { if (name != null) knownNames.put(id, name); }

    // ------------------------------------------------------------------ short-team coin bonus

    /** Records how many players each team has registered; call when a game or event starts. */
    public void snapshotTeamSizes() {
        sizeSnapshot.clear();
        for (String t : playerTeams.values()) sizeSnapshot.merge(t, 1, Integer::sum);
    }

    public void clearTeamSizeSnapshot() { sizeSnapshot.clear(); }

    public boolean isShortTeamBonus() { return shortTeamBonus; }

    /** Registered size of a team for the current game (snapshot taken at its start, else live). */
    public int teamSizeNow(String team) {
        if (team == null) return 0;
        Integer s = sizeSnapshot.get(team);
        return s != null ? s : registeredCount(team);
    }

    /** Registered players of a side: team size for "TEAM:x", 1 for "SOLO:x". */
    public int registeredSizeOfSide(String sideKey) {
        if (sideKey == null) return 0;
        if (sideKey.startsWith("TEAM:")) return teamSizeNow(sideKey.substring(5));
        return 1;
    }

    /** Lowest / highest manual team boost (/mcm boost): x0.1 (a 90% cut) to x10. */
    public static final double MIN_BOOST = 0.1, MAX_BOOST = 10.0;

    static double clampBoost(double f) { return Math.max(MIN_BOOST, Math.min(MAX_BOOST, f)); }

    /**
     * Team boost of a player's coins. owner 2026-12-09: an admin boost (/mcm boost) applies to ANY team, short or full, and may
     * be below x1 (a cut for a team that is too strong); it replaces the automatic short-team factor. Without one: the
     * automatic factor {@code teams.size / registered team size} (a trio on a team size of 4 = x4/3, a duo x2), 1.0 for a full
     * team, a solo player or when {@code coins.short-team-bonus} is off. owner 2026-12-15: no automatic factor at all while a
     * head-to-head game has pairings (Battle Box, Parkour Tag): those games pay per player and play uneven matches even.
     */
    public double teamCoinFactor(UUID id) {
        if (id == null) return 1.0;
        String t = playerTeams.get(id);
        if (t == null) return 1.0;
        Double o = boostOverride.get(t);
        if (o != null) return o;
        return autoCoinFactor(t);
    }

    /**
     * The automatic factor of a team including the head-to-head rule (what applies without an admin boost).
     * owner 2026-12-15: in a head-to-head game (any pairing active, see {@link #setOpponents}) there is no automatic short-team
     * factor for anyone: those games already make an uneven match even (the bigger side benches players) and pay every
     * player the per-member share, so a trio's players earn what a full team's players earn for the same result. The old
     * rule (both sides get the larger factor, x4/3 or x2 every match) paid a short team far more per player. A manual
     * /mcm boost still applies (it is read before this).
     */
    private double autoCoinFactor(String t) {
        if (!shortTeamBonus || t == null) return 1.0;
        // owner 2026-12-15: head-to-head games too, but only the short team's own factor (a duo x2, a trio x4/3) - never the
        // opponent's. Battle Box pays every player who played, so this puts back the missing members' shares; the bigger side's
        // benched players get a bench share instead (BattleBoxGame), so both sides of an even match earn the same.
        return autoTeamFactor(t);
    }

    /**
     * Factor for credits that are already split per member (a team pool paid as pool / living members): the split itself
     * already makes up for a short team, so only the difference an admin boost makes is applied (1.0 without one).
     */
    private double splitCoinFactor(UUID id) {
        String t = id == null ? null : playerTeams.get(id);
        Double o = t == null ? null : boostOverride.get(t);
        if (o == null) return 1.0;
        return o / Math.max(1e-9, autoCoinFactor(t));
    }

    /**
     * The automatic short-team factor of a team right now (ignores any override). Never below 1.0: owner 2026-12-17, a team
     * bigger than {@code teams.size} (Pink with 6 on a size of 4) gets x1, no coin deduction; a trio x4/3, a duo x2.
     */
    public double autoTeamFactor(String team) {
        if (!shortTeamBonus || team == null) return 1.0;
        int n = teamSizeLive(team);
        return n <= 0 ? 1.0 : Math.max(1.0, maxTeamSize / (double) n);
    }

    /** Admin boost of a team, short or not (null = automatic), x0.1 - x10. Saved in teams.yml. */
    public void setBoostOverride(String team, Double factor) {
        if (team == null) return;
        if (factor == null) boostOverride.remove(team); else boostOverride.put(team, clampBoost(factor));
        save();
    }

    public Double boostOverrideOf(String team) { return team == null ? null : boostOverride.get(team); }

    public void clearBoostOverrides() { if (!boostOverride.isEmpty()) { boostOverride.clear(); save(); } }

    /**
     * Effective size of a team right now: the smaller of its registered size (snapshot at game start) and the number of
     * its members who are online and take part (not staff, not an unteamed spectator). A team with nobody online counts
     * as 0 (factor 1.0). A member who rejoins counts again at once.
     */
    public int teamSizeLive(String team) {
        int reg = teamSizeNow(team);
        if (reg <= 0) return 0;
        if (Bukkit.getServer() == null) return reg;   // unit tests without a server
        int online = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID u = p.getUniqueId();
            if (leaving.contains(u) || !team.equals(playerTeams.get(u)) || excluded.test(u) || sittingOut.test(u)) continue;
            online++;
        }
        return Math.min(reg, online);
    }

    /** Called from the quit event: the player is still in Bukkit's online list there, but must not count any more. */
    public void markLeaving(UUID id) { if (id != null) leaving.add(id); }

    /** Called from the join event. */
    public void markJoined(UUID id) { if (id != null) leaving.remove(id); }

    /**
     * Head-to-head pairing. owner 2026-12-15: while any pairing is active, no team gets the automatic short-team factor
     * (see {@link #autoCoinFactor}); manual boosts still apply. Was: both teams used the larger of the two factors. Accepts "TEAM:Red" or "Red"; anything that is not a registered
     * team (solo squads) or two identical teams is ignored.
     */
    public void setOpponents(String a, String b) {
        a = teamName(a); b = teamName(b);
        if (a == null || b == null || a.equals(b) || teamIndex(a) < 0 || teamIndex(b) < 0) return;
        opponents.put(a, b);
        opponents.put(b, a);
    }

    /** Ends the pairing of these two teams (only if they are still paired with each other). */
    public void clearOpponents(String a, String b) {
        a = teamName(a); b = teamName(b);
        if (a == null || b == null) return;
        if (b.equals(opponents.get(a))) opponents.remove(a);
        if (a.equals(opponents.get(b))) opponents.remove(b);
    }

    public void clearOpponents() { opponents.clear(); }

    private static String teamName(String key) {
        if (key == null) return null;
        if (key.startsWith("TEAM:")) return key.substring(5);
        if (key.contains(":")) return null;
        return key;
    }

    /** "x1.33", "x2", "x1.5". */
    public static String formatFactor(double f) {
        double r = Math.round(f * 100.0) / 100.0;
        String s = String.format(Locale.ROOT, "%.2f", r);
        if (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
        return "x" + s;
    }

    public String getTeamSizeLabel() {
        return switch (maxTeamSize) {
            case 1 -> "1 (1v1 / Solo Teams)";
            case 2 -> "2 (Duos)";
            case 3 -> "3 (Trios)";
            case 4 -> "4 (Squads)";
            default -> "5 (5-Player Teams)";
        };
    }

    public String getTeam(UUID id) {
        return playerTeams.get(id);
    }

    /** Registers (or, with null, unregisters) a player; saved to teams.yml. Does not check the team size, see {@link #trySetTeam}. */
    public void setTeam(UUID id, String team) {
        if (team == null) playerTeams.remove(id);
        else {
            playerTeams.put(id, team);
            Player p = Bukkit.getServer() == null ? null : Bukkit.getPlayer(id);
            if (p != null) knownNames.put(id, p.getName());
        }
        save();
    }

    /** Forgets every registered team member (new event). */
    public void clearTeams() {
        playerTeams.clear();
        save();
    }

    public boolean areTeammates(UUID a, UUID b) {
        if (a.equals(b)) return true;
        String ta = playerTeams.get(a);
        String tb = playerTeams.get(b);
        return ta != null && ta.equals(tb);
    }

    /** Returns side key ("TEAM:Red", "TEAM:Blue", or player's UUID string if Solo/unassigned). */
    public String getSideKey(UUID id) {
        String t = playerTeams.get(id);
        return t != null ? "TEAM:" + t : "SOLO:" + id;
    }

    public boolean hasActiveTeams() {
        return !playerTeams.isEmpty();
    }

    public List<String> getOnlineMembers(String team) {
        List<String> list = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (team.equals(playerTeams.get(p.getUniqueId()))) list.add(p.getName());
        }
        return list;
    }

    public int getTeamPoints(String team) {
        return team == null ? 0 : teamBank.getOrDefault(team, 0);
    }

    /** owner 2026-12-15: every team that holds credited coins (a team's coins stay with it when a member is moved). */
    public Set<String> bankedTeams() {
        return new HashSet<>(teamBank.keySet());
    }

    private void bank(UUID id, int delta) {
        if (delta == 0) return;
        String t = playerTeams.get(id);
        if (t != null) teamBank.merge(t, delta, Integer::sum);
    }

    public void ensurePlayer(UUID id) {
        playerPoints.putIfAbsent(id, 0);
        rawPoints.putIfAbsent(id, 0);
        basePoints.putIfAbsent(id, 0);
    }

    public void resetScores() {
        playerPoints.clear();
        teamBank.clear();
        coinCarry.clear();
        rawPoints.clear();
        rawCarry.clear();
        basePoints.clear();
        baseCarry.clear();
    }

    /** owner 2026-12-16: the multiplier of the award being paid right now (1 outside a game award). */
    public void setGameMultiplier(double m) { gameMultiplier = m > 0 && !Double.isNaN(m) && !Double.isInfinite(m) ? m : 1.0; }

    /** owner 2026-12-16: raw coins without the game multiplier (plaza top 10). */
    public int getBasePoints(UUID id) { return basePoints.getOrDefault(id, 0); }

    /** owner 2026-12-16: players by base coins, highest first (plaza top 10). */
    public List<Map.Entry<UUID, Integer>> getBaseStandings() {
        Set<UUID> ids = new HashSet<>(playerPoints.keySet());
        ids.addAll(basePoints.keySet());
        return ids.stream()
                .filter(u -> !excluded.test(u))
                .map(u -> Map.entry(u, basePoints.getOrDefault(u, 0)))
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .collect(Collectors.toList());
    }

    private void addBase(UUID id, double coins) {
        double exact = baseCarry.getOrDefault(id, 0.0) + coins / gameMultiplier;
        int whole = com.mcm.api.McmCoins.whole(exact);
        baseCarry.put(id, exact - whole);
        basePoints.put(id, Math.max(0, basePoints.getOrDefault(id, 0) + whole));
    }

    /** Coins credited to the player's team from this player (with boosts and nerf): team maths only. */
    public int getPlayerPoints(UUID id) {
        return playerPoints.getOrDefault(id, 0);
    }

    /** owner 2026-12-09: the player's own coins without any team boost or ELO nerf - for every individual leaderboard. */
    public int getRawPoints(UUID id) {
        return rawPoints.getOrDefault(id, 0);
    }

    /** Adds raw coins (fraction carried); returns the whole raw coins added. */
    private int addRaw(UUID id, double coins) {
        double exact = rawCarry.getOrDefault(id, 0.0) + coins;
        int whole = com.mcm.api.McmCoins.whole(exact);
        rawCarry.put(id, exact - whole);
        int before = rawPoints.getOrDefault(id, 0);
        int after = Math.max(0, before + whole);
        rawPoints.put(id, after);
        return after - before;
    }

    /**
     * Awards MCC coins that are already multiplied (may be fractional or negative). Fractions are carried per
     * player so nothing is lost to rounding (two awards of 7.5 credit 15); a player's total never drops below 0.
     * Prints the MCC chat line "[+N coin] reason" ("[-N coin]" for negatives) and plays the ding (see CoinFeedback).
     * Returns the whole coins credited now.
     */
    public int addCoins(UUID id, double coins, String reason) {
        return addCoins(id, coins, reason, true);
    }

    /**
     * Same as {@link #addCoins(UUID, double, String)}; {@code teamBonus} false skips the short-team factor, for awards
     * that are already split per member (a team pool paid as pool / online members, side points).
     */
    public int addCoins(UUID id, double coins, String reason, boolean teamBonus) {
        return addCoins(id, coins, reason, teamBonus, true);
    }

    /**
     * {@code countRaw} false: team-only coins (Battle Box bench share, owner 2026-12-15) that count for the team total but not
     * for the player's individual coin count.
     */
    public int addCoins(UUID id, double coins, String reason, boolean teamBonus, boolean countRaw) {
        if (coins == 0 || Double.isNaN(coins) || Double.isInfinite(coins)) return 0;
        int rawWhole = countRaw ? addRaw(id, coins) : 0;
        if (countRaw) addBase(id, coins);   // owner 2026-12-16: plaza top 10 without the game multiplier                     // owner 2026-12-09: individual skill, before boost and nerf
        double boost = coins > 0 ? (teamBonus ? teamCoinFactor(id) : splitCoinFactor(id)) : 1.0;
        double nerf = teamNerfFactor(id);   // owner 2026-12-07 ELO-cap nerf; 2026-12-15: losses shrink by the same % (a freeze + thaw cancel out)
        coins *= boost * nerf;
        double exact = coinCarry.getOrDefault(id, 0.0) + coins;
        int whole = com.mcm.api.McmCoins.whole(exact);
        coinCarry.put(id, exact - whole);
        int before = playerPoints.getOrDefault(id, 0);
        int after = Math.max(0, before + whole);
        playerPoints.put(id, after);
        bank(id, after - before);
        Player p = Bukkit.getServer() == null ? null : Bukkit.getPlayer(id);
        if (p != null) CoinFeedback.award(p, coins, reason);
        CoinListener cl = coinListener;
        if (cl != null && (after != before || rawWhole != 0)) cl.onCoins(id, after - before, rawWhole, reason, boost, nerf);
        return after - before;
    }

    /** Awards individual points (automatically rolls into that player's team total!). */
    public void addIndividualPoints(UUID id, int pts, String reason) {
        addIndividualPoints(id, pts, reason, true);
    }

    public void addIndividualPoints(UUID id, int pts, String reason, boolean teamBonus) {
        if (pts <= 0) return;
        if ((teamBonus ? teamCoinFactor(id) : splitCoinFactor(id)) != 1.0 || teamNerfFactor(id) != 1.0) { addCoins(id, pts, reason, teamBonus); return; }
        playerPoints.merge(id, pts, Integer::sum);
        int raw = addRaw(id, pts);
        bank(id, pts);
        Player p = Bukkit.getServer() == null ? null : Bukkit.getPlayer(id);
        if (p != null) CoinFeedback.award(p, pts, reason);
        CoinListener cl = coinListener;
        if (cl != null) cl.onCoins(id, pts, raw, reason, 1.0, 1.0);
    }

    /**
     * Authentic Minecraft Monday Split Scoring:
     * Awards a team-level bonus (survival tick or round win) split evenly among living teammates.
     * If only 1 teammate is alive (clutch!), they receive the full bonus.
     */
    public void awardSplitTeamBonus(Set<UUID> alivePlayers, int teamPts, String reason) {
        Map<String, List<UUID>> aliveBySide = new LinkedHashMap<>();
        for (UUID u : alivePlayers) {
            aliveBySide.computeIfAbsent(getSideKey(u), k -> new ArrayList<>()).add(u);
        }
        for (Map.Entry<String, List<UUID>> entry : aliveBySide.entrySet()) {
            List<UUID> living = entry.getValue();
            int perPlayer = Math.max(1, teamPts / living.size());
            int remainder = Math.max(0, teamPts - (perPlayer * living.size()));
            for (int i = 0; i < living.size(); i++) {
                int share = perPlayer + (i == 0 ? remainder : 0);
                addIndividualPoints(living.get(i), share, reason, false);   // already split per living teammate
            }
        }
    }

    /** Holistic Team Standings: maps Display Name -> Total Team Points (sum of all members). */
    public List<Map.Entry<String, Integer>> getStandings() {
        Map<String, Integer> map = new HashMap<>();
        Set<UUID> allIds = new HashSet<>(playerPoints.keySet());
        for (Player p : Bukkit.getOnlinePlayers()) allIds.add(p.getUniqueId());
        allIds.removeIf(excluded);

        if (hasActiveTeams()) {
            Set<String> teams = new HashSet<>(teamBank.keySet());
            for (UUID id : allIds) {
                String t = playerTeams.get(id);
                if (t != null) teams.add(t);
                else map.merge(ChatColor.WHITE + playerName(id), playerPoints.getOrDefault(id, 0), Integer::sum);
            }
            for (String t : teams) map.put(teamColor(t) + t + " Team", teamBank.getOrDefault(t, 0));
        } else {
            for (UUID id : allIds) {
                map.put(ChatColor.WHITE + playerName(id), playerPoints.getOrDefault(id, 0));
            }
        }
        return map.entrySet().stream()
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .collect(Collectors.toList());
    }

    /** Coins each player credited to their team (with boosts / nerf), highest first: for team sums only. */
    public List<Map.Entry<UUID, Integer>> getIndividualStandings() {
        return playerPoints.entrySet().stream()
                .filter(e -> !excluded.test(e.getKey()))
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .collect(Collectors.toList());
    }

    /** owner 2026-12-09: players by RAW coins (no team boost, no ELO nerf), highest first - the individual leaderboards. */
    public List<Map.Entry<UUID, Integer>> getRawStandings() {
        Set<UUID> ids = new HashSet<>(playerPoints.keySet());
        ids.addAll(rawPoints.keySet());
        return ids.stream()
                .filter(u -> !excluded.test(u))
                .map(u -> Map.entry(u, rawPoints.getOrDefault(u, 0)))
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .collect(Collectors.toList());
    }

    public boolean isOneSideRemaining(Set<UUID> alivePlayers) {
        if (alivePlayers.size() <= 1) return true;
        Set<String> sides = new HashSet<>();
        for (UUID u : alivePlayers) sides.add(getSideKey(u));
        return sides.size() <= 1;
    }

    public void applyTabNames() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            String t = playerTeams.get(p.getUniqueId());
            // owner 2026-12-15: the same name the HUD sets every other tick (McmHud.tabName: icon + name in the team colour),
            // so the two no longer flip between "[Red] name" and the icon form
            int i = McmHud.teamIndex(t);
            net.kyori.adventure.text.format.TextColor col = McmHud.color(teamColor(t));
            p.playerListName(McmHud.icon(i < 0 ? McmHud.PLAYER : (char) (McmHud.TEAM_BASE + i), true, "\u25A0", col)
                    .append(net.kyori.adventure.text.Component.space()).append(net.kyori.adventure.text.Component.text(p.getName(), col)));
        }
    }

    public String playerName(UUID id) {
        String k = knownNames.get(id);
        if (k != null && !k.isBlank()) return k;
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        return op.getName() != null ? op.getName() : "Player";
    }

    public ChatColor teamColor(String t) {
        if (t == null) return ChatColor.WHITE;
        return switch (t) {
            case "Red" -> ChatColor.RED;
            case "Orange" -> ChatColor.GOLD;
            case "Yellow" -> ChatColor.YELLOW;
            case "Lime" -> ChatColor.GREEN;
            case "Green" -> ChatColor.DARK_GREEN;
            case "Cyan" -> ChatColor.DARK_AQUA;
            case "Aqua" -> ChatColor.AQUA;
            case "Blue" -> ChatColor.BLUE;
            case "Purple" -> ChatColor.DARK_PURPLE;
            case "Pink" -> ChatColor.LIGHT_PURPLE;
            default -> ChatColor.WHITE;
        };
    }

    public Material teamWool(String t) {
        if (t == null) return Material.WHITE_WOOL;
        for (int i = 0; i < TEAM_NAMES.length; i++) {
            if (TEAM_NAMES[i].equals(t)) return TEAM_WOOLS[i];
        }
        return Material.WHITE_WOOL;
    }
}
