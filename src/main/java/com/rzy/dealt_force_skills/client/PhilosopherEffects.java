package com.rzy.dealt_force_skills.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

final class PhilosopherEffects {
    private static final DustParticleOptions[] TINT = java.util.Arrays.stream(PhilosopherGuide.STYLES).map(style -> {
        int rgb = style.color();
        return new DustParticleOptions(new Vector3f((rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F,
                (rgb & 255) / 255F), 0.74F);
    }).toArray(DustParticleOptions[]::new);
    private static int contact = -10;
    private static float strength;
    private static java.util.UUID owner;

    static float impulse(AbstractClientPlayer player, float partial) {
        float age = player.tickCount - contact + partial;
        if (age < 0 || age >= 5 || !player.getUUID().equals(owner)) return 0;
        return strength * Mth.sin(age * 1.42F) * (1 - age / 5);
    }

    static void hit(Minecraft game, CompoundTag data) {
        if (game.level == null || game.player == null) return;
        var target = game.level.getEntity(data.getInt("impact"));
        if (target == null || game.player.distanceToSqr(target) > 1024) return;
        boolean heavy = data.getBoolean("heavy");
        if (game.player.getId() == data.getInt("source")) {
            owner = game.player.getUUID();
            contact = game.player.tickCount;
            strength = heavy ? 1.35F : 0.68F;
        }
        int style = Mth.clamp(data.getInt("style"), 0, 7);
        Vec3 center = target.getBoundingBox().getCenter();
        for (int index = 0; index < (heavy ? 18 : 9); index++) {
            double angle = index * 2.4;
            double side = Math.cos(angle), forward = Math.sin(angle);
            game.level.addParticle(index % 3 == 0 ? ParticleTypes.CRIT : TINT[style], center.x + side * 0.27,
                    center.y + (index % 5 - 2) * 0.12, center.z + forward * 0.27, side * 0.33, 0.14, forward * 0.33);
        }
        if (heavy) ring(game.player, target.position(), style, 1.25);
    }

    private static void ring(AbstractClientPlayer player, Vec3 center, int style, double radius) {
        for (int index = 0; index < 24; index++) {
            double angle = index * Math.PI / 12;
            double side = Math.cos(angle), forward = Math.sin(angle);
            player.level().addParticle(index % 4 == 0 ? ParticleTypes.CLOUD : TINT[style], center.x + side * radius,
                    center.y + 0.12, center.z + forward * radius, side * 0.22, 0.025, forward * 0.22);
        }
    }

    static void trail(AbstractClientPlayer player, String clip, int style, float phase) {
        Vec3 origin = player.position();
        Vec3 ahead = player.getLookAngle();
        Vec3 across = ahead.cross(new Vec3(0, 1, 0)).normalize();
        switch (clip) {
            case "anchor", "dance", "ensemble", "realm", "guard", "charge" -> {
                if (player.tickCount % 3 != 0) return;
                if (clip.equals("anchor") || clip.equals("dance") || clip.equals("ensemble")) {
                    for (int corner = 0; corner < 4; corner++) {
                        double angle = (corner + 0.5) * Math.PI / 2 + (style == 6 ? 0 : phase * 2 * Math.PI);
                        double radius = style == 6 ? 0.64 : 0.8 + 0.15 * Math.cos(phase * 4 * Math.PI);
                        player.level().addParticle(TINT[style], origin.x + radius * Math.cos(angle), origin.y + 0.07,
                                origin.z + radius * Math.sin(angle), 0, 0.03, 0);
                    }
                } else if (clip.equals("realm") || style == 7 && clip.equals("guard") || style == 2 && clip.equals("charge")) {
                    Vec3 point = origin.add(0, 1.1, 0).add(ahead.scale(0.8)).add(across.scale(0.44 * Math.cos(phase * 6.28)));
                    player.level().addParticle(TINT[style], point.x, point.y, point.z, 0, 0.02, 0);
                }
            }
            case "quake", "pressure", "crush", "drop" -> {
                if (phase >= 0.4F && phase < 0.71F) ring(player, origin, style, 0.75 + (phase - 0.4) * 6);
            }
            case "sidestep", "roll", "royal_roll", "exit", "express", "knee" -> {
                Vec3 ghost = origin.subtract(player.position().subtract(player.xo, player.yo, player.zo).scale(1.4));
                for (int index = 0; index < 9; index++) {
                    Vec3 point = ghost.add(across.scale(index % 2 == 0 ? 0.26 : -0.26)).add(0, 0.2 + index * 0.17, 0);
                    player.level().addParticle(style == 3 && index % 3 == 0 ? ParticleTypes.SPLASH : TINT[style], point.x, point.y, point.z, 0, 0, 0);
                }
            }
            case "punch", "heavy", "elbow", "uppercut", "parry", "break", "return", "palm", "cyclone", "sweep" -> {
                boolean spin = clip.equals("palm") || clip.equals("cyclone");
                if (!spin && (phase < 0.22F || phase > 0.72F)) return;
                for (int index = 0; index < 9; index++) {
                    double angle = (phase + index / 42.0) * (spin ? 2 * Math.PI : 3.4) - 1.8;
                    Vec3 ray = ahead.scale(Math.cos(angle)).add(across.scale(Math.sin(angle)));
                    Vec3 point = origin.add(0, clip.equals("sweep") ? 0.35 : 1.18 + angle * 0.1, 0).add(ray.scale(spin ? 1.5 : 1.15));
                    player.level().addParticle(index == 4 && !spin ? ParticleTypes.POOF : TINT[style], point.x, point.y,
                            point.z, ray.x * 0.18, 0.01, ray.z * 0.18);
                }
            }
            default -> { }
        }
    }
}
