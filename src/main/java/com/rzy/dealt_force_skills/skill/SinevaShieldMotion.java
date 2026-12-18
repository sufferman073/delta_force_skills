package com.rzy.dealt_force_skills.skill;

import com.rzy.dealt_force_skills.network.NetworkHandler;
import com.rzy.dealt_force_skills.network.S2C_SkillModelVisual;
import net.minecraft.server.level.ServerPlayer;

public enum SinevaShieldMotion {
    EQUIP(0x200), BASH(0x201), CHARGE(0x202), READY(0x203), BASH_REVERSE(0x204);

    private static final java.util.Map<ServerPlayer, Boolean> BASH_SIDE = new java.util.WeakHashMap<>();

    private final int wireId;
    SinevaShieldMotion(int wireId) { this.wireId = wireId; }

    public void send(ServerPlayer player, int ticks) {
        boolean reverse = this == BASH && BASH_SIDE.compute(player, (key, previous) -> previous != null && !previous);
        NetworkHandler.sendToTrackingAndSelf(new S2C_SkillModelVisual(player.getId(), reverse ? BASH_REVERSE.wireId : wireId, ticks), player);
    }

    public static SinevaShieldMotion byId(int id) {
        return switch (id) {
            case 0x200 -> EQUIP;
            case 0x201 -> BASH;
            case 0x202 -> CHARGE;
            case 0x203 -> READY;
            case 0x204 -> BASH_REVERSE;
            default -> null;
        };
    }
}
