package com.rzy.dealt_force_skills.character.philosopher;

import com.rzy.dealt_force_skills.network.NetworkHandler;
import com.rzy.dealt_force_skills.network.S2C_PhilosopherState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;

final class SoloMotion {
    private final Philosopher state;
    private final ServerPlayer player;
    private String clip = "";
    private UUID id;
    private long start;
    private int duration;
    private boolean looping;

    SoloMotion(Philosopher state) {
        this.state = state;
        player = state.player;
    }

    CompoundTag snapshot() {
        if (id == null) return null;
        long age = Math.max(0, state.now() - start);
        if (!looping && age >= duration) return null;
        CompoundTag tag = new CompoundTag();
        tag.putUUID("motion", id);
        tag.putUUID("actor", player.getUUID());
        tag.putString("clip", clip);
        tag.putBoolean("solo", true);
        tag.putInt("style", state.form());
        tag.putBoolean("loop", looping);
        tag.putInt("duration", duration);
        tag.putInt("elapsed", (int)(age % duration));
        return tag;
    }

    void tracking(ServerPlayer observer) {
        CompoundTag tag = snapshot();
        if (tag != null && observer.connection != null && observer.level() == player.level()
                && observer.distanceToSqr(player) <= 96 * 96)
            NetworkHandler.sendToPlayer(new S2C_PhilosopherState(tag), observer);
    }

    private void broadcast(CompoundTag tag) {
        if (tag == null) return;
        var message = new S2C_PhilosopherState(tag);
        for (ServerPlayer observer : player.serverLevel().players()) {
            if (!observer.isRemoved() && observer.connection != null && observer.distanceToSqr(player) <= 96 * 96)
                NetworkHandler.sendToPlayer(message, observer);
        }
    }

    private long lastImpact = -10;

    void impact(net.minecraft.world.entity.LivingEntity target, boolean heavy) {
        if (state.now() - lastImpact < 2) return;
        lastImpact = state.now();
        CompoundTag tag = new CompoundTag();
        tag.putInt("impact", target.getId());
        tag.putInt("style", state.form());
        tag.putInt("source", player.getId());
        tag.putBoolean("heavy", heavy);
        broadcast(tag);
    }

    void clear() {
        if (id == null) return;
        CompoundTag tag = new CompoundTag();
        tag.putUUID("motion", id);
        tag.putString("clip", "stop");
        broadcast(tag);
        id = null;
        clip = "";
    }

    private boolean suppressed() {
        return !player.isAlive() || player.isRemoved() || player.isSpectator() || state.switching >= 0
                || Philosopher.HELD.containsKey(player) || state.grapple.target != null || state.locked();
    }

    void once(String name, int ticks) {
        if (!suppressed()) start(name, ticks, false);
    }

    private void start(String name, int ticks, boolean loop) {
        id = UUID.randomUUID();
        clip = name;
        duration = ticks;
        looping = loop;
        start = state.now();
        broadcast(snapshot());
    }

    void tick() {
        if (suppressed()) { clear(); return; }
        if (id != null && !looping) {
            boolean cancelStart = clip.equals("exert_start") && (state.exertStart < 0 || state.guardStart >= 0
                    || state.workshop.busy() || state.engineering.busy());
            if (state.now() - start < duration && !cancelStart) return;
            clear();
        }
        String next = state.workshop.busy() ? state.workshop.motion() : state.engineering.busy()
                ? state.engineering.motion() : state.wall.active() ? "" : state.moves.motion();
        if (next.isEmpty()) clear();
        else if (!next.equals(clip)) start(next, switch (next) {
            case "palm", "cyclone" -> 10;
            case "build", "express", "hang_build" -> 12;
            case "guard", "exert", "anchor", "charge" -> 24;
            default -> 18;
        }, true);
        else if ((state.now() - start) % 12 == 0) broadcast(snapshot());
    }
}
