package com.rzy.dealt_force_skills.character.philosopher;

import com.rzy.dealt_force_skills.character.philosopher.Philosopher.Link;

import com.rzy.dealt_force_skills.character.CharacterSelectionManager;
import com.rzy.dealt_force_skills.character.ModCharacters;
import com.rzy.dealt_force_skills.network.NetworkHandler;
import com.rzy.dealt_force_skills.network.S2C_PhilosopherState;
import com.rzy.dealt_force_skills.registry.ModEffects;
import com.rzy.dealt_force_skills.registry.ModGameRules;
import com.rzy.dealt_force_skills.skill.SkillCooldownHelper;
import com.rzy.dealt_force_skills.skill.SkillDamageHelper;
import com.rzy.dealt_force_skills.stamina.StaminaManager;
import com.rzy.dealt_force_skills.stamina.StaminaRules;
import com.rzy.dealt_force_skills.util.TargetingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import com.rzy.dealt_force_skills.entity.GrappleHookEntity;
import static com.rzy.dealt_force_skills.character.philosopher.Philosopher.*;

final class Grapple {
    private static final int HOLD_SILENCE_TICKS = 4;
    private final Philosopher state;
    private final ServerPlayer player;
    LivingEntity target;
    private MobEffectInstance holdSilence;
    private int silenceExpires;
    private boolean wasNoAi;
    private boolean hostile, credited, choking;
    private long started, deadline, chokeAt;
    private Vec3 carryStart, anchor, start, landing;
    private int frame, duration;
    private UUID motionId;
    private Throw winding;
    private String clipName;
    private final Set<ServerPlayer> audience = new HashSet<>();
    private boolean storm, bombing, dragging, chokeHit;
    private long useSince = -1, fairyUntil;
    private Throw inFlight;
    private final Map<Animal, Vec3> passengers = new LinkedHashMap<>();
    private Vec3 flightDirection, ownerAnchor;
    private double flightLeft;
    void bomb() {
        if (!validate() || !enemy() || animating() || state.remaining("Bomb") > 0) return;
        paid = state.spend(2);
        if (paid < 0) return;
        state.cool("Bomb", 140);
        bombing = true;
        beginThrow("powerbomb", target instanceof Player ? 8 : 14);
        state.sound("powerbomb");
        Techniques.push(player, new Vec3(0, -1.2, 0));
    }
    private double paid;

    Grapple(Philosopher state) {
        this.state = state;
        this.player = state.player;
    }

    boolean choking() { return choking; }
    boolean animating() { return duration > 0 || bombing || inFlight != null; }
    boolean enemy() { return target != null && hostile; }
    double carryCost(double amount) { return amount * (state.form() == 1 ? 0.75 : 1); }
    boolean permitted(LivingEntity victim) { return permitted(victim, false); }
    boolean permitted(LivingEntity victim, boolean express) {
        if (victim == null || victim == player || !victim.isAlive() || victim.isRemoved() || victim.isSpectator()
                || Philosopher.enclosed(victim) || victim.isPassenger() || victim.isVehicle() || victim.isSleeping() || HELD.containsKey(victim)
                || victim instanceof net.minecraft.world.entity.decoration.ArmorStand
                || victim instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon) return false;
        if (victim instanceof Player other && (other.isCreative() || (!state.moves.hostile(other) && !other.isShiftKeyDown())
                || state.moves.hostile(other) && Insight.data(other).getLong("Protected") > state.now())) return false;
        if (ACTIVE.containsKey(victim) && ACTIVE.get(victim).grapple.target != null) return false;
        double strength = 1 + 0.1 * (state.insight.extra(1) + state.insight.extra(2));
        if (state.form() == 1) strength *= state.rank(2, 3, 4, 5, 6, 8) * (state.level() == 6 ? 1.5 : 1);
        if (state.form() == 1 && express) strength *= state.rank(2, 2.2, 2.4, 2.6, 3, 4);
        if (state.form() == 1 && state.remaining("Fantasy") > 0) strength *= 1.5;
        return victim.getBbWidth() * victim.getBbHeight() <= 3.5 * strength && (state.moves.hostile(victim)
                || victim instanceof Animal || victim instanceof Player || victim instanceof net.minecraft.world.entity.npc.Villager);
    }

    void start() {
        if (state.remaining("Grip") > 0) return;
        LivingEntity aimed = state.moves.aim(4);
        if (state.moves.reverse(aimed) || state.moves.tryInteraction(aimed)) return;
        grip(aimed);
    }

    void catchAfterHit(LivingEntity victim) {
        if (state.remaining("Grip") == 0 && state.moves.hostile(victim) && permitted(victim)
                && state.moves.aim(4) == victim && player.hasLineOfSight(victim)) grip(victim);
    }

    private void grip(LivingEntity aimed) {
        if (!permitted(aimed) || holdPoint(aimed) == null) {
            double loss = state.upkeep(carryCost(0.3));
            if (loss >= 0) {
                state.heart(loss, false);
                if (state.now() - state.lastFail >= 40) {
                    state.sound("grip_fail");
                    state.lastFail = state.now();
                }
                state.cool("Grip", 8);
            }
            return;
        }
        double loss = state.spend(carryCost(0.6));
        if (loss < 0) return;
        state.cool("Grip", 8);
        take(aimed);
        if (!hold()) { free(); state.heart(loss, false); return; }
        state.heart(loss, true);
        if (aimed instanceof Animal animal && player.isShiftKeyDown()) gather(animal);
        state.sound(hostile ? "grip" : "carry");
    }

    private int convoyLimit() {
        int rank = state.workshop.proficiency(1);
        return rank == 0 ? 1 : 2 * rank;
    }

    private void gather(Animal leader) {
        int limit = convoyLimit();
        if (limit <= 1) return;
        List<Animal> candidates = player.level().getEntitiesOfClass(Animal.class, leader.getBoundingBox().inflate(Physique.reach(3)),
                animal -> animal.getType() == leader.getType() && player.distanceToSqr(animal) <= Physique.reachSquared(4)
                        && permitted(animal) && player.hasLineOfSight(animal) && !animal.isLeashed()
                        && !(animal instanceof net.minecraft.world.entity.TamableAnimal pet && pet.isTame() && !pet.isOwnedBy(player)));
        candidates.sort(Comparator.comparingDouble(leader::distanceToSqr));
        for (Animal animal : candidates) {
            if (passengers.size() + 1 >= limit) break;
            Vec3 point = convoyPoint(passengers.size() + 1);
            if (!reachable(animal, point)) continue;
            if (state.spend(carryCost(0.6)) < 0) break;
            if (!place(animal, point)) continue;
            animal.getNavigation().stop();
            passengers.put(animal, animal.position());
            HELD.put(animal, this);
        }
    }

    private Vec3 convoyPoint(int index) {
        double gap = target.getBbWidth() + 0.3;
        Vec3 forward = state.moves.forward();
        int column = index % 3;
        double side = column == 0 ? 0 : column == 1 ? gap : -gap;
        return player.position().add(forward.scale(0.75 + target.getBbWidth() * 0.5 + (index / 3) * gap))
                .add(forward.yRot((float)Math.PI / 2).scale(side));
    }

    private void moveConvoy() {
        int index = 1;
        for (var entry : List.copyOf(passengers.entrySet())) {
            Animal animal = entry.getKey();
            if (!animal.isAlive() || animal.isRemoved() || animal.level() != player.level() || animal.isPassenger()
                    || animal.isVehicle() || animal.isLeashed() || animal.position().distanceToSqr(entry.getValue()) > 2.25
                    || HELD.get(animal) != this || index >= convoyLimit() || !place(animal, convoyPoint(index))) {
                passengers.remove(animal);
                HELD.remove(animal, this);
                continue;
            }
            animal.getNavigation().stop();
            entry.setValue(animal.position());
            index++;
        }
    }

    void take(LivingEntity victim) {
        state.solo.clear();
        Philosopher controlled = Philosopher.ACTIVE.get(victim);
        if (controlled != null) controlled.solo.clear();
        target = victim;
        hostile = state.moves.hostile(victim);
        started = state.now();
        credited = false;
        deadline = !hostile ? Long.MAX_VALUE : started + (state.form() == 1 && !(target instanceof Player)
                ? (int)state.rank(80, 100, 120, 140, 160, 200) : 60);
        anchor = victim.position();
        ownerAnchor = carryStart = player.position();
        HELD.put(target, this);
        wasNoAi = victim instanceof Mob mob && mob.isNoAi() && !victim.hasEffect(ModEffects.STUN.get());
        maintainSilence();
        if (victim instanceof Mob mob) mob.getNavigation().stop();
        if (victim instanceof Player) victim.stopUsingItem();
        state.guardStart = -1;
    }

    private void maintainSilence() {
        if (!enemy()) return;
        var stun = ModEffects.STUN.get();
        MobEffectInstance current = target.getEffect(stun);
        if (current != null && (current.isInfiniteDuration() || current.getDuration() > 1 || current.getAmplifier() != 0)) return;
        if (target.addEffect(new MobEffectInstance(stun, HOLD_SILENCE_TICKS, 0, false, false, true), player)) {
            holdSilence = target.getEffect(stun);
            silenceExpires = target.tickCount + HOLD_SILENCE_TICKS;
            if (holdSilence != null && target instanceof Mob mob) mob.setNoAi(true);
        }
    }

    private void releaseSilence(LivingEntity victim) {
        if (holdSilence == null) return;
        var stun = ModEffects.STUN.get();
        if (victim.getEffect(stun) == holdSilence && holdSilence.getAmplifier() == 0
                && !holdSilence.isInfiniteDuration() && holdSilence.getDuration() <= silenceExpires - victim.tickCount) {
            victim.removeEffect(stun);
        }
        holdSilence = null;
        if (victim instanceof Mob mob && !mob.hasEffect(stun)) mob.setNoAi(wasNoAi);
    }

    void free() {
        LivingEntity victim = target;
        if (victim == null) return;
        HELD.remove(victim, this);
        releaseSilence(victim);
        for (Animal animal : passengers.keySet()) HELD.remove(animal, this);
        passengers.clear();
        if (victim instanceof Player other && hostile) Insight.data(other).putLong("Protected", state.now() + 60);
        if (animating()) {
            player.fallDistance = 0;
            victim.fallDistance = 0;
        }
        stopControl();
        if (motionId != null) motion(false);
        target = null;
        duration = frame = 0;
        inFlight = winding = null;
        clipName = null;
        useSince = -1;
        fairyUntil = 0;
        dragging = bombing = choking = chokeHit = false;
    }

    boolean escape() {
        if (state.remaining("Escape") > 0 || !state.afford(1.5)) return false;
        Grapple source = HELD.get(player);
        if (source != null) source.free();
        else if (player.level().getEntitiesOfClass(GrappleHookEntity.class, player.getBoundingBox().inflate(Physique.reach(6)))
                .stream().noneMatch(hook -> hook.releaseCaptured(player))) return false;
        state.spend(1.5);
        state.cool("Escape", state.form() == 7 ? (7 - state.level()) * 20 : 60);
        for (MobEffectInstance effect : List.copyOf(player.getActiveEffects())) {
            if (!effect.getEffect().isBeneficial()) player.removeEffect(effect.getEffect());
        }
        Techniques.push(player, state.moves.forward().scale(-0.45).add(0, 0.2, 0));
        state.sound("escape");
        return true;
    }

    long controlDeadline() {
        return hostile && state.form() == 1 && target instanceof Player ? Math.min(deadline, started + 120) : deadline;
    }

    boolean validate() {
        if (target == null) return false;
        if (!player.isAlive() || player.isRemoved() || player.isPassenger() || player.isSpectator()
                || !target.isAlive() || target.isRemoved() || player.level() != target.level() || target.isSpectator()
                || target.position().distanceToSqr(anchor) > 2.25 || player.position().distanceToSqr(ownerAnchor) > 16
                || inFlight == null && player.distanceToSqr(target) > Physique.reachSquared(5) || target.isPassenger() || target.isVehicle()
                || target.isSleeping() || HELD.get(target) != this || state.now() >= controlDeadline()
                || hostile != state.moves.hostile(target) || target instanceof Player other && (other.isCreative()
                || !hostile && !other.isShiftKeyDown())) {
            free();
            return false;
        }
        return true;
    }

    private record Throw(String move, String group, double cost, int cooldown, double damage, int stun) { }

    private Throw choose(int action) {
        if (!enemy() || choking || animating()) return null;
        boolean force = state.exert();
        boolean sneak = player.isShiftKeyDown();
        if (fairy()) {
            if (action == ATTACK) return new Throw("billy_wrestle", "Slam", 1.6, 60, 20, 8);
            if (action == USE) return new Throw("throw", "Slam", 1.6, 60, 8 + 0.08 * state.momentum, 8);
            if (action == JUMP) return new Throw("retreat", "Slam", 1.6, 60, 0, 0);
        }
        if (action == ATTACK) {
            if ((state.direction & 2) != 0) return new Throw("suplex", "Suplex", 1.4, 80, 12, 8);
            if (force && state.moves.wall(2) != null) return new Throw("wall_slam", "WallSlam", 1.6, 100, 12,
                    16 + (state.form() == 6 ? (int)state.rank(0, 2, 4, 6, 8, 12) : 0));
            return new Throw("slam", "Slam", force ? 1.6 : 1.2, 60, force ? 10 : 8, 8);
        }
        if (action == USE) {
            if (force && sneak && state.has(1, 4) && state.liberated())
                return new Throw("van_fantasy", "Choke", 2.5, 150, 24, 20);
            if (force) return new Throw("choke", "Choke", 0, 160, 2, 0);
            return toss();
        }
        return null;
    }

    private Throw toss() { return new Throw("throw", "Throw", 2, 60, 8 + 0.08 * state.momentum, 8); }
    private boolean fairy() {
        return enemy() && !animating() && !choking && useSince < 0 && state.has(0, 2) && state.exert()
                && state.freeHand() && player.isShiftKeyDown() && state.direction == 0
                && (player.onGround() && player.getDeltaMovement().horizontalDistanceSqr() < 0.01 || state.now() < fairyUntil);
    }
    private boolean room() {
        for (double rise = 0.25; rise <= 3; rise += 0.25) {
            if (!safe(player, player.position().add(0, rise, 0)) || !safe(target, target.position().add(0, rise, 0))) return false;
        }
        return true;
    }
    private int liftTicks() { return target instanceof Player ? 12 : 24; }
    private boolean ready(Throw move) {
        return move != null && state.remaining(move.group) == 0 && state.afford(move.cost)
                && (!move.move.equals("throw") || state.remaining("Throw") == 0 && controlDeadline() - state.now() > Math.ceil(range()));
    }

    private boolean stormReady(long left) {
        return player.onGround() && state.storm && state.liberated() && state.afford(3.5) && left > liftTicks() && room();
    }

    Link link() {
        if (!enemy() || animating() || choking || useSince >= 0 || !state.moves.hostile(target)) return null;
        long left = controlDeadline() - state.now();
        if (!player.onGround()) return state.remaining("Bomb") == 0 && state.afford(2) ? Link.BOMB : null;
        if (stormReady(left)) return Link.STORM;
        if (fairy()) return ready(choose(ATTACK)) && left > (target instanceof Player ? 5 : 16) ? Link.FAIRY : null;
        if (state.has(1, 4) && state.liberated() && state.exert() && player.isShiftKeyDown() && ready(choose(USE))) return Link.FANTASY;
        if (state.form() == 6 && state.exert() && state.freeHand() && left > liftTicks() && state.remaining("Driver") == 0
                && state.afford(2.5) && room()) return Link.DRIVER;
        Throw move = choose(ATTACK);
        if (ready(move) && left > (target instanceof Player ? 5 : move.move.equals("suplex") ? 11 : 8)) {
            return switch (move.move) {
                case "suplex" -> Link.BACK;
                case "wall_slam" -> Link.WALL;
                default -> Link.SLAM;
            };
        }
        return ready(toss()) ? Link.TOSS : null;
    }
    void advance(Link next) {
        switch (next) {
            case BOMB -> bomb();
            case STORM -> launch(true);
            case DRIVER -> action(JUMP);
            case FANTASY -> action(USE);
            case TOSS -> execute(toss());
            default -> action(ATTACK);
        }
    }
    void guide(net.minecraft.nbt.CompoundTag tag) {
        if (animating()) return;
        long left = enemy() ? controlDeadline() - state.now() : 0;
        String route;
        if (!enemy()) route = "carry";
        else if (choking) route = "choke";
        else if (dragging && useSince < 0) route = "bind";
        else if (useSince >= 0) {
            Philosopher.guide(tag, "tap", 5 - (state.now() - useSince), 5);
            return;
        } else if (!player.onGround()) route = state.remaining("Bomb") == 0 && state.afford(2) ? "bomb" : "free";
        else if (stormReady(left)) route = "storm";
        else if (fairy()) route = ready(choose(ATTACK)) ? "fairy" : "free";
        else if (ready(choose(USE)) && choose(USE).move.equals("van_fantasy")) route = "fantasy";
        else if (state.has(0, 2) && state.exert() && state.freeHand() && !player.isShiftKeyDown()
                && state.direction == 0 && state.remaining("Slam") == 0) route = "prepare";
        else if (state.has(1, 2) && state.exert() && state.remaining("Bind") == 0) route = "drag";
        else if (state.exert() && state.freeHand() && left > liftTicks() && state.remaining("Driver") == 0
                && state.afford(2.5) && room()) route = "driver";
        else if (ready(choose(ATTACK))) route = choose(ATTACK).move;
        else if (ready(toss())) route = "toss";
        else route = "free";
        Philosopher.guide(tag, route, left, (int)(controlDeadline() - started));
    }

    String hint() {
        if (inFlight != null) return "投掷中";
        if (bombing) return "炸弹摔";
        if (winding != null) return switch (clipName) {
            case "fairy_chain" -> "妖精摔跤 · 掌握提前结束";
            case "van_fantasy" -> "深邃黑暗幻想";
            case "suplex" -> "背摔";
            case "wall_slam" -> "墙壁摔";
            case "heavy_slam" -> "强力抱摔";
            default -> "抱摔";
        };
        if (animating()) return storm ? "风暴炸弹摔" : "螺旋打桩机";
        if (choking) return "绞锁 · 松开右键结束";
        if (useSince >= 0) return "点放投掷 / 长按绞锁";
        if (!enemy()) return "搬运 ×" + (1 + passengers.size()) + " · 掌握放下";
        StringJoiner hints = new StringJoiner(" / ");
        if (state.now() < state.recovery) return "后摇中";
        if (fairy()) {
            if (state.remaining("Slam") > 0) return "妖精摔跤冷却 · 掌握释放";
            if (!state.afford(1.6)) return "妖精摔跤体力不足 · 掌握释放";
            if (!player.onGround()) return "妖精摔跤 · 跳跃后撤 / 掌握释放";
            return "妖精摔跤 · 左摔 / " + (ready(choose(USE)) ? "右投 / " : "") + "跳跃后撤 / 掌握释放";
        }
        if (!player.onGround()) return state.remaining("Bomb") == 0 && state.afford(2) ? "炸弹摔 / 掌握释放" : "掌握释放";
        boolean canRise = controlDeadline() - state.now() > liftTicks() && room();
        if (state.storm && state.liberated() && state.afford(3.5) && canRise) hints.add("核心·风暴炸弹摔");
        if (state.exert() && state.freeHand() && canRise && state.remaining("Driver") == 0 && state.afford(2.5)) hints.add("跳跃·打桩机");
        if (choose(USE).move.equals("choke") && ready(toss())) hints.add("点放·强投");
        for (int action : new int[]{ATTACK, USE}) {
            Throw move = choose(action);
            if (ready(move)) hints.add(switch (move.move) {
                case "slam" -> state.exert() ? "强力抱摔" : "抱摔";
                case "suplex" -> "背摔";
                case "wall_slam" -> "墙壁摔";
                case "van_fantasy" -> "深邃黑暗幻想";
                case "billy_wrestle" -> "妖精摔跤";
                case "choke" -> "长按·绞锁";
                default -> "投掷";
            });
        }
        return hints.length() > 0 ? hints.toString() : "掌握·释放";
    }

    void stopPressure() {
        fairyUntil = 0;
        useSince = -1;
        if (choking || dragging) free();
    }

    void releaseUse() {
        if (choking) { free(); return; }
        if (useSince < 0) return;
        boolean tap = state.now() - useSince < 5;
        useSince = -1;
        if (tap && validate() && state.exert() && !state.locked() && !animating() && player.onGround()) execute(toss());
    }

    void action(int action) {
        if (!validate()) return;
        if (animating()) {
            if (action == GRIP && winding != null && winding.move.equals("billy_wrestle")) { free(); state.cancel(); }
            return;
        }
        if (action == GRIP || !hostile && action == USE) { free(); state.cancel(); return; }
        if (!hostile || choking || useSince >= 0) return;
        if (fairy()) {
            if (player.onGround() || action == JUMP) execute(choose(action));
            return;
        }
        if (!player.onGround() && (action == ATTACK || action == USE)) { bomb(); return; }
        if (action == JUMP && state.exert() && state.freeHand() && player.onGround()) { launch(false); return; }
        Throw move = choose(action);
        if (move != null && move.move.equals("choke")) {
            if (ready(move) || ready(toss())) {
                useSince = state.now();
                dragging = false;
            }
            return;
        }
        execute(move);
    }

    private void execute(Throw move) {
        if (!ready(move)) return;
        if (move.move.equals("wall_slam") && state.moves.wall(2) == null) move = slam();
        if (!ready(move)) return;
        boolean fantasy = move.move.equals("van_fantasy");
        boolean chain = move.move.equals("billy_wrestle");
        boolean paired = fantasy || chain || move.move.equals("slam") || move.move.equals("suplex") || move.move.equals("wall_slam");
        int impact = target instanceof Player ? 5 : fantasy || chain ? 16 : move.move.equals("suplex") ? 11 : 8;
        if (paired && controlDeadline() - state.now() <= impact) { state.message("抓取时间不足以完成投技"); return; }
        double loss = move.cost == 0 ? 0 : state.spend(move.cost);
        if (loss < 0) return;
        state.lastAction = state.now();
        state.cool(move.group, move.cooldown);
        if (move.move.equals("choke")) {
            choking = true;
            chokeAt = state.now();
            deadline = started + (state.form() != 1 ? 600 : target instanceof Player ? 120 : 600 + 20L * state.level());
            state.sound(move.move);
            return;
        }
        if (move.move.equals("throw")) {
            if (!move.group.equals("Throw")) state.cool("Throw", 60);
            inFlight = move;
            state.sound(move.group.equals("Slam") ? "billy_wrestle" : "throw");
            flightDirection = player.getLookAngle().normalize();
            flightLeft = range();
            beginThrow("toss", (int)Math.ceil(flightLeft));
            paid = loss;
            return;
        }
        if (paired) {
            winding = move;
            paid = loss;
            beginThrow(chain ? "fairy_chain" : move.move.equals("slam") && move.damage > 8 ? "heavy_slam" : move.move, impact);
            return;
        }
        resolveImpact(move, loss);
    }

    private void beginThrow(String clip, int ticks) {
        stopControl();
        start = player.position();
        landing = target.position();
        duration = ticks;
        frame = 0;
        clipName = clip;
        motion(true);
    }

    private void windup() {
        if (winding.move.equals("billy_wrestle") && (!state.has(0, 2) || !state.exert())) { free(); return; }
        if (winding.move.equals("van_fantasy") && (!state.liberated() || !state.has(1, 4))) { free(); return; }
        if (player.position().distanceToSqr(start) > 1 || !player.hasLineOfSight(target) || !place(target, landing)) { free(); return; }
        if (++frame < duration) return;
        Throw move = winding;
        if (move.move.equals("wall_slam") && state.moves.wall(2) == null) {
            move = new Throw("slam", "Slam", 1.2, 60, 8, 8);
            state.cool("Slam", 60);
        }
        resolveImpact(move, paid);
    }

    private void resolveImpact(Throw move, double loss) {
        LivingEntity victim = target;
        free();
        Vec3 forward = state.moves.forward();
        if (move.move.equals("retreat")) {
            Techniques.push(player, forward.scale(-0.8).add(0, 0.35, 0));
            state.solo.once("air_step", 8);
            state.moves.beat("retreat");
            state.heart(loss, true);
            state.sound("billy_wrestle");
            return;
        }
        if (move.move.equals("suplex")) displace(victim, player.position().subtract(forward.scale(1.5)));
        if (move.move.equals("wall_slam")) displace(victim, player.position().add(forward.scale(2)));
        int stun = move.stun;
        if (move.move.equals("van_fantasy")) {
            double weight = Math.max(1, victim.getBbWidth() * victim.getBbHeight() / 1.4);
            double resistance = victim.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
            stun = Math.max(1, (int)Math.round(stun * Math.max(0, 1 - resistance) / weight));
        }
        boolean hit = state.moves.hit(victim, move.move, move.damage, stun, true, false);
        if (hit && move.move.equals("van_fantasy")) state.insight.data.putLong("Fantasy", state.now() + 900);
        finish(move, loss, hit);
    }

    private Throw slam() { return new Throw("slam", "Slam", 1.6, 60, 10, 8); }

    private void finish(Throw move, double loss, boolean hit) {
        if (hit) {
            if (!move.move.equals("throw")) state.sound(move.move);
            state.insight.earn(1, 0, 2);
        }
        state.heart(loss, hit);
        boolean quick = state.form() == 0 && (move.group.equals("Slam") || move.group.equals("Suplex"));
        long recovery = Math.round(8 * (1 - 0.04 * (state.insight.extra(4) + state.insight.extra(7)))
                * (quick ? state.rank(0.9, 0.85, 0.8, 0.75, 0.7, 0.5) : 1));
        state.recovery = state.now() + (hit ? state.moves.royalRecovery(move.move, recovery) : recovery);
    }

    private double range() {
        return state.form() == 1 ? state.rank(5, 6, 7, 8, 10, 12) : state.exert() ? 6 : 4;
    }

    private void flight() {
        Vec3 point = target.position();
        LivingEntity other = null;
        boolean blocked = false;
        for (int part = 0; part < 8 && flightLeft > 0; part++) {
            double step = Math.min(0.125, flightLeft);
            Vec3 next = point.add(flightDirection.scale(step));
            if (!safe(target, next)) { blocked = true; break; }
            AABB bounds = target.getBoundingBox().move(next.subtract(target.position()));
            other = player.level().getEntitiesOfClass(LivingEntity.class, bounds, entity -> entity != target
                    && entity.isAlive() && !entity.isSpectator() && state.moves.hostile(entity))
                    .stream().min(Comparator.comparingDouble(target::distanceToSqr)).orElse(null);
            if (other != null) break;
            flightLeft -= step;
            point = next;
        }
        if (!place(target, point)) { free(); return; }
        if (!blocked && other == null && flightLeft > 0) return;
        LivingEntity victim = target;
        Throw move = inFlight;
        free();
        boolean hit = state.moves.hit(victim, move.move, move.damage, blocked ? 20 : other != null ? 8 : 0, true, false);
        if (other != null) hit |= state.moves.hit(other, move.move, move.damage, 8, true, false);
        finish(move, paid, hit);
    }

    private void displace(LivingEntity victim, Vec3 end) {
        Vec3 startPoint = victim.position();
        Vec3 delta = end.subtract(startPoint);
        int parts = Math.max(1, (int)Math.ceil(delta.length() * 8));
        Vec3 point = startPoint;
        for (int part = 1; part <= parts; part++) {
            Vec3 next = startPoint.add(delta.scale((double)part / parts));
            if (!safe(victim, next)) break;
            if (!victim.getBoundingBox().move(next.subtract(startPoint)).intersects(player.getBoundingBox())) point = next;
        }
        place(victim, point);
    }

    private Vec3 holdPoint(LivingEntity victim) {
        Vec3 point = player.position().add(state.moves.forward().scale(0.75 + victim.getBbWidth() * 0.5));
        if (reachable(victim, point)) return point;
        if (reachable(victim, point.add(0, 0.5, 0))) return point.add(0, 0.5, 0);
        return null;
    }

    private boolean hold() {
        Vec3 point = holdPoint(target);
        return point != null && place(target, point);
    }

    private boolean safe(LivingEntity entity, Vec3 destination) {
        AABB bounds = entity.getBoundingBox().move(destination.subtract(entity.position()));
        return player.level().hasChunksAt(BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
                BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ)) && player.level().getWorldBorder().isWithinBounds(bounds)
                && destination.y > player.level().getMinBuildHeight() && destination.y + entity.getBbHeight() < player.level().getMaxBuildHeight()
                && player.level().noCollision(entity, bounds);
    }

    private boolean reachable(LivingEntity entity, Vec3 point) {
        Vec3 delta = point.subtract(entity.position());
        int steps = Math.max(1, (int)Math.ceil(delta.length() * 4));
        if (steps > Physique.reach(24)) return false;
        for (int part = 1; part <= steps; part++) {
            if (!safe(entity, entity.position().add(delta.scale((double)part / steps)))) return false;
        }
        return true;
    }

    private boolean place(LivingEntity entity, Vec3 point) {
        if (!reachable(entity, point)) return false;
        if (point.distanceToSqr(entity.position()) > 0.0025) entity.teleportTo(point.x, point.y, point.z);
        if (point.distanceToSqr(entity.position()) > 0.01) return false;
        entity.setDeltaMovement(Vec3.ZERO);
        entity.fallDistance = 0;
        if (entity == target) anchor = entity.position();
        return true;
    }

    void launch(boolean ultimate) {
        if (!validate() || !enemy() || animating() || choking || !player.onGround()) return;
        if (ultimate && (!state.storm || !state.liberated())) return;
        useSince = -1;
        if (!room()) {
            if (!ultimate) execute(slam());
            else state.message("上方空间不足");
            return;
        }
        int ticks = liftTicks();
        if (controlDeadline() - state.now() <= ticks || !ultimate && state.remaining("Driver") > 0) return;
        start = player.position();
        landing = target.position();
        paid = state.spend(ultimate ? 3.5 : 2.5);
        if (paid < 0) return;
        duration = ticks;
        storm = ultimate;
        clipName = ultimate ? "storm" : "driver";
        if (ultimate) state.storm = false;
        else state.cool("Driver", 200);
        stopControl();
        motion(true);
        state.sound(ultimate ? "storm_lift" : "piledriver");
    }

    private UUID controlId;
    private String controlClip = "";
    private long controlStart, controlRefresh;
    private void control(String clip) {
        if (clip.equals(controlClip) && state.now() < controlRefresh) return;
        if (!clip.equals(controlClip)) {
            controlId = UUID.randomUUID();
            controlStart = state.now();
            controlClip = clip;
        }
        controlRefresh = state.now() + 8;
        audience.removeIf(observer -> observer.isRemoved() || observer.level() != player.level() || observer.distanceToSqr(player) > 96 * 96);
        audience.add(player);
        if (target instanceof ServerPlayer other) audience.add(other);
        for (ServerPlayer observer : player.serverLevel().players()) if (observer.distanceToSqr(player) <= 96 * 96) audience.add(observer);
        sendControl(clip);
    }
    private S2C_PhilosopherState controlPacket(String clip) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("motion", controlId);
        tag.putUUID("actor", player.getUUID());
        tag.putUUID("target", target.getUUID());
        tag.putString("clip", clip);
        tag.putInt("duration", 24);
        tag.putInt("elapsed", (int)((state.now() - controlStart) % 24));
        tag.putFloat("yaw", player.getYRot());
        return new S2C_PhilosopherState(tag);
    }
    private void sendControl(String clip) {
        var packet = controlPacket(clip);
        for (ServerPlayer observer : audience) {
            if (observer.connection != null && !observer.isRemoved()) NetworkHandler.sendToPlayer(packet, observer);
        }
    }
    private void stopControl() {
        if (controlId == null) return;
        sendControl("release");
        controlId = null;
        controlClip = "";
        audience.clear();
    }
    void tracking(ServerPlayer observer) {
        if (target == null || observer.isRemoved() || observer.connection == null || observer.level() != player.level()
                || observer.distanceToSqr(player) > 96 * 96) return;
        if (motionId != null) {
            audience.add(observer);
            NetworkHandler.sendToPlayer(motionPacket(true), observer);
        } else if (controlId != null) {
            audience.add(observer);
            NetworkHandler.sendToPlayer(controlPacket(controlClip), observer);
        }
    }
    private void motion(boolean begin) {
        if (begin) {
            motionId = UUID.randomUUID();
            audience.add(player);
            if (target instanceof ServerPlayer other) audience.add(other);
            for (ServerPlayer observer : player.serverLevel().players()) {
                if (observer.distanceToSqr(player) <= 96 * 96) audience.add(observer);
            }
        }
        var packet = motionPacket(begin);
        for (ServerPlayer observer : audience) {
            if (observer.connection != null && !observer.isRemoved()) NetworkHandler.sendToPlayer(packet, observer);
        }
        if (!begin) { motionId = null; audience.clear(); }
    }

    private S2C_PhilosopherState motionPacket(boolean begin) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("motion", motionId);
        tag.putUUID("actor", player.getUUID());
        tag.putUUID("target", target.getUUID());
        tag.putString("clip", begin ? clipName : "stop");
        if (begin) {
            Vec3 separation = landing.subtract(start);
            tag.putInt("duration", duration);
            tag.putInt("elapsed", frame);
            tag.putFloat("yaw", (float)Math.toDegrees(Math.atan2(-separation.x, separation.z)));
            tag.putFloat("radius", winding != null || bombing || inFlight != null ? 0 : (float)separation.horizontalDistance() / 2);
        }
        return new S2C_PhilosopherState(tag);
    }

    private void animate() {
        double rise = frame + 1 == duration ? 0 : 3 * Math.sin(Math.PI * (frame + 1) / duration);
        if (!place(player, start.add(0, rise, 0)) || !place(target, landing.add(0, rise, 0))) { free(); return; }
        if (++frame < duration) return;
        LivingEntity victim = target;
        free();
        if (player.level().noCollision(player, player.getBoundingBox().move(0, -0.18, 0))) return;
        if (storm) state.sound("storm_land");
        boolean hit = state.moves.hit(victim, storm ? "storm" : "piledriver", storm ? 40 + victim.getMaxHealth() * 0.65 : 28,
                10, true, storm);
        if (storm) {
            for (LivingEntity other : state.moves.nearby(6)) {
                if (other != victim) state.moves.hit(other, "storm", 20, 6, true, true);
            }
        }
        state.heart(paid, hit);
        if (hit) state.insight.earn(1, 0, 2);
    }

    void tick() {
        if (!validate()) return;
        maintainSilence();
        ownerAnchor = player.position();
        if (!fairy()) fairyUntil = 0;
        else if (player.onGround() && player.getDeltaMovement().horizontalDistanceSqr() < 0.01) fairyUntil = state.now() + 4;
        if (winding != null) { windup(); return; }
        if (inFlight != null) { frame++; flight(); return; }
        if (useSince >= 0 && state.now() - useSince >= 5) {
            useSince = -1;
            if (state.exert() && player.onGround()) execute(new Throw("choke", "Choke", 0, 160, 2, 0));
        }
        if (bombing) {
            if (++frame >= duration) { frame = duration - 1; if (motionId != null) motion(false); }
            player.fallDistance = 0;
            if (!place(target, player.position().add(state.moves.forward().scale(1.2)))) { free(); return; }
            if (player.onGround()) {
                if (player.level().noCollision(player, player.getBoundingBox().move(0, -0.18, 0))) { free(); return; }
                LivingEntity victim = target;
                free();
                boolean success = state.moves.hit(victim, "powerbomb", victim.getMaxHealth() * 0.5, 6, true, false);
                state.heart(paid, success);
                if (success) state.insight.earn(1, 0, 2);
            }
            return;
        }
        if (animating()) { animate(); return; }
        boolean startingBind = false;
        if (!choking && useSince < 0 && state.has(1, 2) && state.exert() && (state.direction & 3) == 2) {
            if (!dragging && state.remaining("Bind") == 0 && state.spend(1) >= 0) {
                dragging = true;
                deadline = started + (target instanceof Player ? 120 : (long)state.rank(120,120,180,260,400,400));
                state.cool("Bind", 80);
                startingBind = true;
            }
            if (dragging && state.upkeep(0.025) < 0) { free(); return; }
        } else if (dragging) { free(); return; }
        if (choking) {
            double drain = state.form() == 1 ? state.rank(0.9, 0.85, 0.8, 0.75, 0.7, 0.6) : 1;
            if (!state.exert() || state.upkeep(0.025 * drain) < 0) { free(); return; }
            if ((state.now() - chokeAt) % 20 == 19) {
                chokeHit |= state.moves.hit(target, "choke", 2, 0, true, false, chokeHit);
                if (target == null) return;
            }
        } else if (!hostile) {
            double endurance = 1 - 0.05 * (state.insight.extra(0) + state.insight.extra(5));
            if (!dragging && state.upkeep(carryCost(0.01 * endurance * (1 + passengers.size()))) < 0) { free(); state.sound("stamina_empty"); return; }
        }
        if (target instanceof Mob mob) mob.getNavigation().stop();
        if (!hold()) { free(); return; }
        if (startingBind) state.sound("van_bind");
        control(dragging ? "van_bind" : choking ? "choke" : hostile ? "clinch" : "carry");
        if (!passengers.isEmpty()) moveConvoy();
        if (!credited && !hostile && player.position().distanceToSqr(carryStart) >= 1) {
            credited = true;
            state.insight.earn(1, passengers.size() + 1, 3 * (passengers.size() + 1));
        }
    }
}
