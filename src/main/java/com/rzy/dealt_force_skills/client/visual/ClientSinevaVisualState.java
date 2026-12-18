package com.rzy.dealt_force_skills.client.visual;

import com.rzy.dealt_force_skills.skill.SinevaShieldMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;

public final class ClientSinevaVisualState {
    private record Action(SinevaShieldMotion motion, long start, int ticks, float startPhase) {
        int retentionTicks() { return ticks + (motion == SinevaShieldMotion.EQUIP ? 5 : 0); }
    }
    private static final Map<Integer, Action> ACTIONS = new HashMap<>();
    private ClientSinevaVisualState() {}

    public static void receive(int entityId, SinevaShieldMotion motion, int ticks) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        if (ticks <= 0) {
            ACTIONS.computeIfPresent(entityId, (id, previous) -> {
                if (previous.motion != motion) return previous;
                if (previous.startPhase > 0) return previous;
                long elapsed = level.getGameTime() - previous.start;
                if (elapsed >= previous.ticks) return null;
                float phase = sample(previous, elapsed).progress();
                return motion == SinevaShieldMotion.CHARGE && phase < .98F
                        ? new Action(motion, level.getGameTime(), Math.max(2, Math.round(5 * (1-phase))), Math.max(.001F, phase)) : null;
            });
        } else {
            ACTIONS.put(entityId, new Action(motion, level.getGameTime(), ticks, 0));
        }
    }

    public static void clear(int id) { ACTIONS.remove(id); }
    public static void reset() { ACTIONS.clear(); }
    public static void tick(Minecraft minecraft) {
        var level = minecraft.level;
        if (level == null) reset();
        else ACTIONS.entrySet().removeIf(entry -> level.getGameTime() - entry.getValue().start >= entry.getValue().retentionTicks()
                || !(level.getEntity(entry.getKey()) instanceof Player player) || !player.isAlive());
    }

    static Frame frame(Player player, float partial) {
        if (player == null) return Frame.IDLE;
        Action action = ACTIONS.get(player.getId());
        if (action == null || !player.isAlive()) return Frame.IDLE;
        if (action.motion == SinevaShieldMotion.EQUIP && com.rzy.dealt_force_skills.client.character.ClientSinevaRenderState.isShieldDeployed(player)) return Frame.IDLE;
        return sample(action, player.level().getGameTime() - action.start + partial);
    }

    private static Frame sample(Action action, float elapsed) {
        if (elapsed >= action.retentionTicks()) return Frame.IDLE;
        float progress = Mth.lerp(Mth.clamp(elapsed / action.ticks, 0, 1), action.startPhase, 1);
        return new Frame(action.motion, progress);
    }

    record Travel(float forward, float right, float up, float yaw, float pitch, float roll) {
        static final Travel GUARD = new Travel(0,0,0,0,0,0);
        static final Travel LOAD = new Travel(-.052F,-.018F,-.014F,3.5F,-4,1.4F);
        static final Travel DRIVE = new Travel(.085F,.004F,.004F,1,1,0);
        static final Travel LOWER_EDGE = new Travel(.085F,.012F,.027F,3.5F,5.5F,2);
        static final Travel BASH = new Travel(.43F,-.065F,.042F,-14,-5,-3);
        static final Travel RETURN_BASH = new Travel(.44F,.075F,.035F,15,-4,3);

        Travel toward(Travel end, float weight) {
            return new Travel(Mth.lerp(weight,forward,end.forward), Mth.lerp(weight,right,end.right),
                    Mth.lerp(weight,up,end.up), Mth.lerp(weight,yaw,end.yaw),
                    Mth.lerp(weight,pitch,end.pitch), Mth.lerp(weight,roll,end.roll));
        }
    }

    record Frame(SinevaShieldMotion motion, float progress) {
        static final Frame IDLE = new Frame(null, 0);
        boolean equipping() { return motion == SinevaShieldMotion.EQUIP; }
        float phase(float from, float to) {
            float weight = Mth.clamp((progress-from)/(to-from),0,1);
            return weight*weight*(3-2*weight);
        }
        float lift() { return equipping() ? phase(.70F,.99F) : motion == SinevaShieldMotion.READY ? phase(0,.94F) : 1; }
        float gather() { return phase(.02F,.29F); }
        float overhead() { return phase(.29F,.58F); }
        float seat() { return phase(.55F,.69F); }
        float handover(boolean right) { return right ? phase(.65F,.81F) : phase(.69F,.89F); }
        Travel travel() {
            if (motion == SinevaShieldMotion.CHARGE) {
                if (progress < .24F) return Travel.GUARD.toward(Travel.LOAD, phase(0,.20F));
                if (progress < .68F) return Travel.LOAD.toward(Travel.DRIVE, phase(.24F,.57F))
                        .toward(Travel.LOWER_EDGE, phase(.43F,.64F));
                return Travel.LOWER_EDGE.toward(Travel.GUARD, phase(.68F,1));
            }
            if (motion != SinevaShieldMotion.BASH && motion != SinevaShieldMotion.BASH_REVERSE) return Travel.GUARD;
            Travel hit = motion == SinevaShieldMotion.BASH ? Travel.BASH : Travel.RETURN_BASH;
            return progress < .48F ? Travel.GUARD.toward(hit, phase(0,.31F)) : hit.toward(Travel.GUARD,phase(.48F,1));
        }
    }

    public static void poseArms(Player player, PlayerModel<?> model, float partial, float headYaw) {
        Frame frame = frame(player, partial);
        if (!frame.equipping() && !com.rzy.dealt_force_skills.client.character.ClientSinevaRenderState.isShieldDeployed(player)) return;
        var mount = new com.mojang.blaze3d.vertex.PoseStack();
        SinevaPlaceholderVisuals.playerShieldMount(mount, model, headYaw, frame);
        SinevaSuitChoreography.aimArm(player, model.rightArm, frame, mount.last().pose(), true);
        SinevaSuitChoreography.aimArm(player, model.leftArm, frame, mount.last().pose(), false);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        if (!frame.equipping()) SinevaSuitChoreography.keepStrideBehindShield(model, mount.last().pose());
    }
}
