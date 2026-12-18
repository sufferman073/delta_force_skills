package com.rzy.dealt_force_skills.character.philosopher;

import com.rzy.dealt_force_skills.network.NetworkHandler;
import com.rzy.dealt_force_skills.network.S2C_PhilosopherState;
import com.rzy.dealt_force_skills.skill.SkillCooldownHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import java.util.Map;

public final class PhilosopherAudio {
    public static final Map<String, Integer> DURATIONS = Map.ofEntries(
            Map.entry("pounce", 13),
            Map.entry("express", 8),
            Map.entry("powerbomb", 30),
            Map.entry("billy_recovery", 26),
            Map.entry("van_bind", 23),
            Map.entry("manan_dive", 17),
            Map.entry("kazuya_combo", 36),
            Map.entry("manan_rescue", 33),
            Map.entry("heavy_impact", 8),
            Map.entry("banana_spin", 47),
            Map.entry("banana_rhythm", 26),
            Map.entry("switch_billy", 23),
            Map.entry("switch_van", 28),
            Map.entry("switch_bacon", 29),
            Map.entry("switch_manan", 24),
            Map.entry("switch_kazuya", 29),
            Map.entry("switch_banana", 24),
            Map.entry("switch_gosaku", 17),
            Map.entry("switch_ginkaku", 21),
            Map.entry("unlock", 26),
            Map.entry("enlightenment", 28),
            Map.entry("grip", 8),
            Map.entry("grip_fail", 12),
            Map.entry("carry", 23),
            Map.entry("exert", 8),
            Map.entry("release", 15),
            Map.entry("release_end", 22),
            Map.entry("stamina_empty", 25),
            Map.entry("heavy_punch", 6),
            Map.entry("uppercut", 16),
            Map.entry("low_kick", 9),
            Map.entry("whirlwind_palm", 19),
            Map.entry("charged_strike", 15),
            Map.entry("high_jump", 11),
            Map.entry("air_jump", 10),
            Map.entry("atalang", 43),
            Map.entry("manan_realm", 17),
            Map.entry("wall_kick", 9),
            Map.entry("breakfall", 12),
            Map.entry("hang", 9),
            Map.entry("dash_elbow", 10),
            Map.entry("slide_sweep", 17),
            Map.entry("flying_knee", 12),
            Map.entry("roll_counter", 11),
            Map.entry("diving_slam", 18),
            Map.entry("slam", 15),
            Map.entry("suplex", 22),
            Map.entry("choke", 16),
            Map.entry("throw", 15),
            Map.entry("wall_slam", 11),
            Map.entry("piledriver", 25),
            Map.entry("storm_lift", 40),
            Map.entry("storm_land", 19),
            Map.entry("block", 9),
            Map.entry("parry", 23),
            Map.entry("reversal", 14),
            Map.entry("escape", 25),
            Map.entry("hurt_1", 13),
            Map.entry("hurt_2", 13),
            Map.entry("hurt_heavy", 19),
            Map.entry("billy_wrestle", 48),
            Map.entry("billy_peak", 35),
            Map.entry("van_fantasy", 43),
            Map.entry("van_domain", 22),
            Map.entry("bacon_punch", 17),
            Map.entry("bacon_quake", 12),
            Map.entry("kazuya_step", 8),
            Map.entry("gosaku_anchor", 20),
            Map.entry("gosaku_press", 32),
            Map.entry("ginkaku_break", 13),
            Map.entry("ginkaku_return", 25),
            Map.entry("manan_peak", 47),
            Map.entry("knockdown", 24),
            Map.entry("kill_mob", 28),
            Map.entry("death", 28),
            Map.entry("van_unlock", 86),
            Map.entry("van_counter", 20));

    private PhilosopherAudio() { }

    static void kill(ServerPlayer speaker) {
        long tick = SkillCooldownHelper.now(speaker);
        CompoundTag data = Insight.data(speaker);
        if (data.contains("LastKill") && data.getLong("LastKill") == tick) return;
        data.putLong("LastKill", tick);
        play(speaker, "kill_mob");
    }

    static void play(ServerPlayer speaker, String clip) {
        if (!DURATIONS.containsKey(clip)) return;
        CompoundTag tag = new CompoundTag();
        tag.putString("voice", clip);
        tag.putUUID("speaker", speaker.getUUID());
        tag.putDouble("x", speaker.getX());
        tag.putDouble("y", speaker.getY());
        tag.putDouble("z", speaker.getZ());
        S2C_PhilosopherState packet = new S2C_PhilosopherState(tag);
        if (speaker.connection != null) NetworkHandler.sendToPlayer(packet, speaker);
        for (ServerPlayer listener : speaker.serverLevel().players()) {
            if (listener != speaker && listener.distanceToSqr(speaker) <= 32 * 32) NetworkHandler.sendToPlayer(packet, listener);
        }
    }
}
