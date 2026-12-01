package com.mcm.games.gridrunners;

import com.mcm.api.McmFx;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.Collection;

/**
 * Grid Runners sound cues, shared by {@code gridrunners15} and the replica. Each cue plays a sound of the server
 * resource pack ({@code plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip}, {@code assets/minecraft/sounds.json},
 * keys {@code mcc.*}) to players whose client has the pack ({@link McmFx#hasPack}), and a vanilla fallback to the rest.
 * Pack sounds are played at the listener (they are UI/event sounds in MCC, not world sounds).
 */
public enum GrSounds {
    /** A room's objective is done (the MCC "ROOM COMPLETED" jingle). */
    ROOM_COMPLETE("mcc.room_complete", Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f),
    /** One step of an objective: target hit, lamp lit, correct colour/digit, plate held, ingredient added. */
    ACTION("mcc.gr.glyph_solve", Sound.BLOCK_NOTE_BLOCK_CHIME, 1.4f),
    /** A bigger part of the objective: wave defeated, painting matched, code round correct, booth finished. */
    STEP_DONE("mcc.gr.glyph_complete", Sound.ENTITY_PLAYER_LEVELUP, 1.3f),
    /** Wrong input: wrong colour, wrong digit, wrong player. */
    WRONG("mcc.sot.chest_wrong", Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f),
    /** A key / code unlocks something (the last correct digit, the code accepted). */
    KEY_USED("mcc.sot.key_vault", Sound.BLOCK_IRON_DOOR_OPEN, 1f),
    /** A door of the team's lane opens. */
    DOOR_OPEN("mcc.gate_open", Sound.BLOCK_PISTON_CONTRACT, 1f),
    /** Start countdown "3, 2, 1" (the pack file covers all three numbers: play it once at 3). */
    COUNTDOWN("mcc.countdown", Sound.BLOCK_NOTE_BLOCK_PLING, 1f),
    /** Start gun. */
    GO("mcc.go", Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1f),
    /** The whole team crossed the finish line. */
    COURSE_COMPLETE("mcc.finish", Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f),
    /** One player crossed the finish line (waiting for the team). */
    CROSSED("mcc.checkpoint", Sound.ENTITY_PLAYER_LEVELUP, 1f),
    /** First teammate walks into a new room. */
    ROOM_ENTER("mcc.checkpoint", Sound.BLOCK_NOTE_BLOCK_PLING, 1.2f),
    /** Teleport between rooms (transit). */
    TELEPORT("mcc.pad.teleport", Sound.ENTITY_ENDERMAN_TELEPORT, 1f),
    /** Speed pad / start launch. */
    LAUNCH("mcc.pad.launch", Sound.ENTITY_BREEZE_WIND_BURST, 1.2f),
    /** Paint pot dip / paint brush shot (Copy the Painting). */
    PAINTPOT("mcc.gr.paintpot", Sound.ITEM_BUCKET_FILL, 1f),
    PAINTBRUSH("mcc.gr.paintbrush", Sound.ENTITY_SNOWBALL_THROW, 1f),
    /** Cake room: an ingredient went in / a cake is baked. */
    INGREDIENT("mcc.gr.food_correct", Sound.ENTITY_ITEM_PICKUP, 1f),
    CAKE_BAKED("mcc.gr.cake_complete", Sound.ENTITY_PLAYER_LEVELUP, 1f),
    /** UI click (a plate pressed, a booth switch). */
    CLICK("mcc.ui.click", Sound.UI_BUTTON_CLICK, 1f);

    public final String pack;
    public final Sound fallback;
    public final float fallbackPitch;

    GrSounds(String pack, Sound fallback, float fallbackPitch) {
        this.pack = pack;
        this.fallback = fallback;
        this.fallbackPitch = fallbackPitch;
    }

    /** Plays the cue to one player (pack sound if the client has the pack, vanilla fallback otherwise). */
    public void play(Player p) { play(p, 1f, 1f); }

    /** Plays the cue with a pitch (the pitch is applied to the pack sound and multiplied into the fallback's own pitch). */
    public void play(Player p, float volume, float pitch) {
        if (p == null || !p.isOnline()) return;
        if (!McmFx.packSound(p, pack, volume, pitch)) p.playSound(p.getLocation(), fallback, volume, Math.min(2f, fallbackPitch * pitch));
    }

    public void play(Collection<? extends Player> players) { play(players, 1f, 1f); }

    public void play(Collection<? extends Player> players, float volume, float pitch) {
        if (players == null) return;
        for (Player p : players) play(p, volume, pitch);
    }
}
