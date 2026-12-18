package com.rzy.dealt_force_skills.client;

import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.rzy.dealt_force_skills.character.sineva.SinevaKnockdownState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import java.io.IOException;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class PhilosopherPose {
    private record Clips(Map<String, float[][]> storm, Map<String, float[][]> driver,
                         Map<String, float[][]> van_bind, Map<String, float[][]> van_fantasy,
                         Map<String, float[][]> clinch, Map<String, float[][]> carry, Map<String, float[][]> choke,
                         Map<String, float[][]> slam, Map<String, float[][]> heavy_slam, Map<String, float[][]> suplex,
                         Map<String, float[][]> toss, Map<String, float[][]> wall_slam, Map<String, float[][]> powerbomb) { }
    private static final Map<UUID, Motion> ACTIVE = new HashMap<>();
    private static ClientLevel world;
    private static Clips clips;
    private static Map<String, float[][]> fairy;

    private static Map<String, float[][]> fairyTracks() {
        if (fairy != null) return fairy;
        var file = ResourceLocation.tryBuild("dealt_force_skills", "philosopher/fairy_motion.json");
        var resource = Minecraft.getInstance().getResourceManager().getResource(file);
        if (resource.isEmpty()) return null;
        try (var reader = resource.get().openAsReader()) {
            var type = new com.google.gson.reflect.TypeToken<Map<String, float[][]>>() { }.getType();
            fairy = new Gson().fromJson(reader, type);
            return fairy;
        } catch (RuntimeException | IOException ignored) { return null; }
    }
    private PhilosopherPose() { }

    private record Motion(UUID id, long start, long expires, boolean loop, int duration, float yaw, float radius,
                          String role, Map<String, float[][]> tracks, String clip, int style, Motion blend) {
        boolean solo() { return !tracks.containsKey("pair"); }
        float frame(float partial) {
            float age = Math.max(0, world.getGameTime() - start + partial);
            return loop ? age % duration * 48 / duration : Mth.clamp(age * 48 / duration, 0, 48);
        }
        float sample(String bone, int axis, float frame) {
            float[][] values = tracks.get(bone);
            int index = Math.min(47, (int)frame);
            float value = Mth.lerp(frame - index, values[index][axis], values[index + 1][axis]);
            if (blend == null || world.getGameTime() - start >= 2 || frame * duration >= 96 || !blend.tracks.containsKey(bone)) return value;
            float weight = Mth.clamp(frame * duration / 96, 0, 1);
            float from = blend.sample(bone, axis, blend.frame(0));
            float delta = bone.endsWith("offset") ? value - from : Mth.wrapDegrees(value - from);
            return from + delta * weight * weight * (3 - 2 * weight);
        }
        void rotate(ModelPart part, String bone, float frame) {
            String key = role + bone;
            part.setRotation(-sample(key, 0, frame) * Mth.DEG_TO_RAD, -sample(key, 1, frame) * Mth.DEG_TO_RAD,
                    sample(key, 2, frame) * Mth.DEG_TO_RAD);
        }
    }

    private static boolean valid(Map<String, float[][]> tracks) {
        if (tracks == null || tracks.size() != 15 || !tracks.containsKey("pair")) return false;
        for (String role : new String[]{"actor", "target"}) {
            for (String bone : new String[]{"_root", "_root_offset", "_head", "_arm_right", "_arm_left", "_leg_right", "_leg_left"}) {
                if (!tracks.containsKey(role + bone)) return false;
            }
        }
        for (float[][] samples : tracks.values()) {
            if (samples == null || samples.length != 49) return false;
            for (float[] sample : samples) {
                if (sample == null || sample.length != 3) return false;
                for (float value : sample) if (!Float.isFinite(value) || Math.abs(value) > 720) return false;
            }
        }
        return true;
    }

    private static Map<String, Map<String, float[][]>> soloClips;

    static Map<String, float[][]> preview(String clip) {
        if (soloClips == null) {
            var file = ResourceLocation.tryBuild("dealt_force_skills", "philosopher/solo_motion.json");
            var resource = Minecraft.getInstance().getResourceManager().getResource(file);
            if (resource.isEmpty()) return null;
            try (var reader = resource.get().openAsReader()) {
                var type = new com.google.gson.reflect.TypeToken<Map<String, Map<String, float[][]>>>() { }.getType();
                soloClips = new Gson().fromJson(reader, type);
            } catch (RuntimeException | IOException ignored) { return null; }
        }
        var tracks = soloClips == null ? null : soloClips.get(clip);
        if (tracks == null || tracks.size() != 7) return null;
        for (String bone : new String[]{"actor_root", "actor_root_offset", "actor_head", "actor_arm_right",
                "actor_arm_left", "actor_leg_right", "actor_leg_left"}) {
            var samples = tracks.get(bone);
            if (samples == null || samples.length != 49) return null;
            for (float[] values : samples) {
                if (values == null || values.length != 3) return null;
                for (float value : values) if (!Float.isFinite(value) || Math.abs(value) > (bone.endsWith("offset") ? 8 : 540)) return null;
            }
        }
        return tracks;
    }

    private static void receiveSolo(CompoundTag tag, String clip, UUID id) {
        int duration = tag.getInt("duration");
        if (duration < 1 || duration > 40 || !tag.hasUUID("actor")) return;
        UUID actor = tag.getUUID("actor");
        Motion previous = ACTIVE.get(actor);
        if (previous != null && !previous.solo()) return;
        var tracks = preview(clip);
        if (tracks == null) return;
        boolean loop = tag.getBoolean("loop");
        long start = world.getGameTime() - Mth.clamp(tag.getInt("elapsed"), 0, duration - 1);
        long expires = loop ? world.getGameTime() + 28 : start + duration;
        if (previous != null && previous.id.equals(id)) previous = null;
        else if (previous != null) previous = new Motion(previous.id, previous.start, previous.expires, previous.loop,
                previous.duration, 0, 0, "actor", previous.tracks, previous.clip, previous.style, null);
        ACTIVE.put(actor, new Motion(id, start, expires, loop, duration, 0, 0, "actor", tracks, clip,
                Mth.clamp(tag.getInt("style"), 0, 7), previous));
    }

    static void tick(ClientLevel level) {
        if (level != world) { ACTIVE.clear(); soloClips = null; fairy = null; clips = null; world = level; }
        if (level == null || ACTIVE.isEmpty()) return;
        ACTIVE.values().removeIf(motion -> level.getGameTime() >= motion.expires);
        if (Minecraft.getInstance().player == null) return;
        for (var player : level.players()) {
            Motion motion = ACTIVE.get(player.getUUID());
            if (motion != null && motion.solo() && player.distanceToSqr(Minecraft.getInstance().player) < 1024)
                PhilosopherEffects.trail(player, motion.clip, motion.style, motion.frame(0) / 48);
        }
    }

    static void receive(ClientLevel level, CompoundTag tag) {
        if (level != world) tick(level);
        if (level == null) return;
        UUID id = tag.getUUID("motion");
        String clip = tag.getString("clip");
        if (clip.equals("stop") || clip.equals("release")) {
            ACTIVE.values().removeIf(motion -> motion.id.equals(id));
            return;
        }
        if (tag.getBoolean("solo")) { receiveSolo(tag, clip, id); return; }
        if (clips == null) {
            var file = ResourceLocation.tryBuild("dealt_force_skills", "philosopher/pair_motion.json");
            var resource = Minecraft.getInstance().getResourceManager().getResource(file);
            if (resource.isEmpty()) return;
            try (var reader = resource.get().openAsReader()) {
                Clips loaded = new Gson().fromJson(reader, Clips.class);
                if (loaded == null || !valid(loaded.storm) || !valid(loaded.driver)) return;
                clips = loaded;
            } catch (IOException | com.google.gson.JsonParseException exception) {
                com.mojang.logging.LogUtils.getLogger().warn("Cannot load paired philosopher poses", exception);
                return;
            }
        }
        int duration = tag.getInt("duration");
        if (duration <= 0 || duration > 24 || clips == null) return;
        var tracks = switch (clip) {
            case "fairy_chain" -> fairyTracks();
            case "storm" -> clips.storm;
            case "driver" -> clips.driver;
            case "clinch" -> clips.clinch;
            case "carry" -> clips.carry;
            case "choke" -> clips.choke;
            case "van_bind" -> clips.van_bind;
            case "van_fantasy" -> clips.van_fantasy;
            case "slam" -> clips.slam;
            case "heavy_slam" -> clips.heavy_slam;
            case "suplex" -> clips.suplex;
            case "toss" -> clips.toss;
            case "wall_slam" -> clips.wall_slam;
            case "powerbomb" -> clips.powerbomb;
            default -> null;
        };
        if (!valid(tracks)) return;
        boolean loop = clip.equals("clinch") || clip.equals("carry") || clip.equals("choke") || clip.equals("van_bind");
        long start = level.getGameTime() - Mth.clamp(tag.getInt("elapsed"), 0, duration - 1);
        long expires = loop ? level.getGameTime() + 24 : start + duration;
        for (String role : new String[]{"actor", "target"}) {
            ACTIVE.put(tag.getUUID(role), new Motion(id, start, expires, loop, duration, tag.getFloat("yaw"),
                    tag.getFloat("radius"), role, tracks, clip, 0, null));
        }
    }

    public static boolean active(LivingEntity entity) {
        return !ACTIVE.isEmpty() && entity.level() == world && ACTIVE.containsKey(entity.getUUID())
                && entity.isAlive() && !SinevaKnockdownState.active(entity);
    }

    public static boolean firstPerson(net.minecraft.client.player.AbstractClientPlayer player,
                                      net.minecraft.world.InteractionHand hand, PoseStack stack, float partial) {
        if (player != Minecraft.getInstance().player || !active(player) || !PhilosopherClient.selected()
                || player.isSpectator() || player.isUsingItem() || player.isScoping()) return false;
        Motion motion = ACTIVE.get(player.getUUID());
        if (!motion.solo() && !motion.role.equals("actor")) return false;
        boolean main = hand == net.minecraft.world.InteractionHand.MAIN_HAND;
        boolean right = main == (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT);
        String bone = main ? "actor_arm_right" : "actor_arm_left";
        float frame = motion.frame(Mth.clamp(partial, 0, 1));
        float sign = right ? 1 : -1;
        float lift = Mth.clamp(motion.sample(bone, 0, frame) / 100, -0.45F, 1.15F);
        float cross = Mth.clamp(motion.sample(bone, 1, frame) / 70, -1, 1);
        float tilt = Mth.clamp(motion.sample(bone, 2, frame) / 80, -1, 1);
        float lean = Mth.clamp(motion.sample("actor_root", 0, frame) / 50, -1, 1);
        float age = Math.max(0, world.getGameTime() - motion.start + partial);
        float fade = Math.min(1, age / 1.5F);
        if (!motion.loop) fade *= Mth.clamp((motion.duration - age) / 1.5F, 0, 1);
        float weight = fade * (player.getItemInHand(hand).isEmpty() ? 1 : 0.6F);
        float phase = frame / 48;
        float arc = Mth.sin(phase * Mth.PI);
        float drive = switch (motion.clip) {
            case "punch", "elbow", "uppercut", "heavy", "crush", "break", "return", "roll_counter" ->
                    Mth.clamp((lift - 0.48F) * 2, 0, 1) * arc;
            case "guard", "clinch", "choke", "van_bind" -> 0.54F;
            case "charge" -> 0.15F + 0.08F * arc;
            default -> 0;
        };
        if (main && player.getMainHandItem().isEmpty()) {
            float turn = motion.sample("actor_root", 1, frame);
            float shift = Mth.sin(turn * Mth.DEG_TO_RAD) * 0.08F;
            float sway = Mth.sin(phase * 2 * Mth.PI);
            float bias = switch (motion.style) {
                case 1 -> -0.055F;
                case 2 -> 0.085F * (1 - drive);
                case 3 -> 0.045F * sway;
                case 4 -> -0.12F * arc;
                case 5 -> 0.095F * sway;
                case 6 -> 0.065F;
                case 7 -> -0.09F;
                default -> 0;
            };
            float reach = Mth.clamp(lift, 0, 1);
            float rise = motion.style == 7 ? 0.06F : motion.style == 6 ? -0.035F : 0.015F;
            stack.translate(sign * (bias - shift - 0.105F * reach - 0.055F * drive) * weight,
                    (rise * reach - 0.035F * drive - 0.04F * lean) * weight, (0.025F * reach + 0.035F * drive) * weight);
            stack.mulPose(Axis.YP.rotationDegrees(sign * (cross * 8 + drive * 7 + reach * 3) * weight));
            stack.mulPose(Axis.XP.rotationDegrees((lift * 6 - lean * 3) * weight));
            stack.mulPose(Axis.ZP.rotationDegrees(sign * (tilt * 8 + bias * 35 - drive * 4) * weight));
            return true;
        }
        stack.translate(sign * (-0.14 * lift + 0.09 * cross) * weight,
                (0.17 * lift - 0.05 * lean) * weight, (-0.24 * lift + 0.04 * lean) * weight);
        stack.mulPose(Axis.XP.rotationDegrees((lift * 10 - lean * 4) * weight));
        stack.mulPose(Axis.YP.rotationDegrees((cross * 12 + lift * 6) * sign * weight));
        stack.mulPose(Axis.ZP.rotationDegrees(tilt * 14 * (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1) * weight));
        return true;
    }

    public static boolean root(LivingEntity entity, PoseStack stack, float partial, float scale) {
        if (!active(entity) || !(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity)
                instanceof LivingEntityRenderer<?, ?> renderer) || !(renderer.getModel() instanceof HumanoidModel<?>)) return false;
        Motion motion = ACTIVE.get(entity.getUUID());
        float frame = motion.frame(partial);
        if (motion.solo()) {
            float height = entity.getBbHeight() * 0.5F / scale;
            stack.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot)));
            stack.translate(motion.sample("actor_root_offset", 0, frame) / 16,
                    height + motion.sample("actor_root_offset", 1, frame) / 16, motion.sample("actor_root_offset", 2, frame) / 16);
            stack.mulPose(Axis.ZP.rotationDegrees(motion.sample("actor_root", 2, frame)));
            stack.mulPose(Axis.YP.rotationDegrees(motion.sample("actor_root", 1, frame)));
            stack.mulPose(Axis.XP.rotationDegrees(motion.sample("actor_root", 0, frame)));
            stack.translate(0, -height, 0);
            return true;
        }
        float radius = motion.radius / scale;
        stack.mulPose(Axis.YP.rotationDegrees(180 - motion.yaw + (motion.role.equals("target") ? 180 : 0)));
        stack.translate(0, entity.getBbHeight() * 0.5 / scale, -radius);
        stack.mulPose(Axis.YP.rotationDegrees(motion.sample("pair", 1, frame)));
        String offset = motion.role + "_root_offset";
        stack.translate(0, motion.sample(offset, 1, frame) / 16, radius + motion.sample(offset, 2, frame) / 16);
        stack.mulPose(Axis.XP.rotationDegrees(motion.sample(motion.role + "_root", 0, frame)));
        stack.translate(0, -entity.getBbHeight() * 0.5 / scale, 0);
        return true;
    }

    public static void apply(HumanoidModel<?> model, LivingEntity entity, float age) {
        if (!active(entity)) return;
        Motion motion = ACTIVE.get(entity.getUUID());
        float frame = motion.frame(Mth.clamp(age - entity.tickCount, 0, 1));
        motion.rotate(model.head, "_head", frame);
        motion.rotate(model.rightArm, "_arm_right", frame);
        motion.rotate(model.leftArm, "_arm_left", frame);
        motion.rotate(model.rightLeg, "_leg_right", frame);
        motion.rotate(model.leftLeg, "_leg_left", frame);
        model.hat.copyFrom(model.head);
        if (model instanceof PlayerModel<?> player) {
            model.body.loadPose(model.body.getInitialPose());
            player.jacket.copyFrom(model.body);
            player.leftSleeve.copyFrom(model.leftArm);
            player.rightSleeve.copyFrom(model.rightArm);
            player.leftPants.copyFrom(model.leftLeg);
            player.rightPants.copyFrom(model.rightLeg);
        }
    }
}
