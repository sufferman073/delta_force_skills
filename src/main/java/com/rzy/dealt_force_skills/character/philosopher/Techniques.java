package com.rzy.dealt_force_skills.character.philosopher;

import com.rzy.dealt_force_skills.character.CharacterSelectionManager;
import com.rzy.dealt_force_skills.character.ModCharacters;
import com.rzy.dealt_force_skills.character.philosopher.Philosopher.Link;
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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;

final class Techniques {
    private final Philosopher state;
    private final ServerPlayer player;
    private long spinStart = -1, lastSneak = -100, rollUntil, jumpUntil, slideUntil;
    private boolean spinHit, anchored, dancing, cyclone, enhanced;
    private long rhythmAt;
    private int rhythm;
    private String lastBeat = "";
    private LivingEntity weaponVictim;
    private long weaponAt = -1;
    private double weaponCost;
    private boolean rollHit;
    private boolean ensemble, reflecting;
    private DamageSource breakingGuard;

    boolean dancing() { return dancing; }
    double danceBonus() { return !dancing ? 1 : ensemble ? state.level() == 6 ? 3 : 2.5 : 2; }
    boolean danceWindow() { return dancing || danceExit > state.now(); }
    boolean canSpin() {
        return danceWindow() && state.has(5, 2) && state.freeHand() && player.getOffhandItem().isEmpty()
                && player.onGround() && state.remaining("Spin") == 0 && state.afford(1.2);
    }
    private boolean discount;
    private long danceExit;
    double rhythmCost() {
        return discount && state.has(5, 4) && state.now() - rhythmAt <= 200 ? Math.max(0, 1 - 0.04 * rhythm) : 1;
    }
    void spentBeat() { discount = false; }
    private String royalAction = "";
    private long royalRelease, royalChange = -1;

    private String royalCategory(String action) {
        return switch (action) {
            case "slam", "suplex", "wall_slam", "billy_wrestle", "reversal" -> "wrestle";
            case "heavy_punch", "charged_strike", "uppercut", "low_kick", "heavy_impact" -> "strike";
            case "leap", "vault", "wall_kick", "slide", "roll" -> "motion";
            case "plant", "harvest" -> "farm";
            default -> action;
        };
    }

    long royalRecovery(String action, long ticks) {
        if (!state.has(0, 6) || royalRelease != state.releaseUntil || royalChange != state.now()
                || !royalCategory(action).equals(royalAction)) return ticks;
        royalChange = -1;
        return Math.max(1, ticks - 1);
    }

    void beat(String action) {
        if (state.has(0, 6)) {
            String category = royalCategory(action);
            if (royalRelease != state.releaseUntil || !royalAction.equals(category)) {
                royalChange = royalRelease == state.releaseUntil && !royalAction.isEmpty() ? state.now() : -1;
                royalAction = category;
                royalRelease = state.releaseUntil;
            }
            return;
        }
        if (!state.has(5, 4)) return;
        if (state.now() - rhythmAt > 200) { rhythm = 0; lastBeat = ""; }
        if (lastBeat.equals(action)) return;
        rhythmAt = state.now();
        lastBeat = action;
        discount = true;
        rhythm = Math.min(state.level() == 6 ? 32 : 25, rhythm + 1);
        if (rhythm == 5) state.sound("banana_rhythm");
    }

    private boolean armed() {
        return player.getMainHandItem().is(net.minecraft.tags.ItemTags.SWORDS)
                || player.getMainHandItem().is(net.minecraft.tags.ItemTags.AXES);
    }

    float weapon(LivingEntity victim, DamageSource source, float amount) {
        if (!state.exert() || state.grapple.target != null || source.getDirectEntity() != player || !source.is(DamageTypes.PLAYER_ATTACK)
                || !armed() || !strikeTarget(victim) || weaponAt == state.now() || state.locked() || state.wall.active()
                || state.workshop.busy() || state.engineering.busy() || state.now() < state.recovery || amount <= 0) return amount;
        boolean counter = state.now() < rollUntil;
        String cooldown = counter ? "Roll" : "Weapon";
        if (state.remaining(cooldown) > 0) return amount;
        double cost = state.spend(counter ? 0.6 : 1);
        if (cost < 0) return amount;
        state.cool(cooldown, 30);
        weaponVictim = victim;
        weaponAt = state.now();
        weaponCost = cost;
        rollHit = counter;
        if (counter) return amount + 7;
        return (float)((amount + 3 + (state.form() == 6 ? state.rank(3, 3, 4, 4, 5, 6) : 0)) * 1.5);
    }
    void weaponHit(LivingEntity target) {
        if (weaponAt == state.now() && weaponVictim == target) {
            weaponVictim = null;
            if (rollHit) state.solo.once("roll_counter", 8);
            beat(rollHit ? "roll_counter" : "heavy_impact");
            state.heart(weaponCost, true);
            if (rollHit && state.form() == 5) StaminaManager.recover(player, weaponCost * state.rank(0.1, 0.2, 0.3, 0.4, 0.5, 0.7));
            state.sound(!rollHit ? "heavy_impact" : lastRoll > 0 && state.now() - lastRoll <= 38 ? "billy_recovery" : "roll_counter");
        }
    }
    private double spinCost;
    private int spinHits;
    private final Map<UUID, Repeat> repeats = new HashMap<>();
    private record Repeat(String type, int count) { }

    Techniques(Philosopher state) { this.state = state; player = state.player; }
    boolean continuous() { return spinStart >= 0 || anchored || hanging || dancing || rushing(); }
    void clear() {
        pursuit = null;
        knockback = null;
        spinStart = -1;
        danceExit = 0;
        rhythm = pending = combos = 0;
        royalAction = "";
        royalRelease = 0;
        royalChange = -1;
        discount = false;
        lastBeat = "";
        dancing = cyclone = hanging = anchored = ensemble = false;
        expressUntil = comboUntil = stepUntil = lungeUntil = lastRoll = knocked = 0;
        rollUntil = jumpUntil = slideUntil = state.counterUntil = state.returnUntil = 0;
        state.reflected = 0;
        state.counter = weaponVictim = null;
        lastSneak = -100;
        spinTargets.clear();
        state.airJump = false;
        state.kicks = 0;
    }
    Vec3 forward() { return Vec3.directionFromRotation(0, player.getYRot()); }
    static void push(LivingEntity entity, Vec3 velocity) {
        entity.setDeltaMovement(velocity);
        entity.hurtMarked = true;
    }
    boolean hostile(LivingEntity target) {
        return !(target instanceof Animal) && strikeTarget(target);
    }
    boolean strikeTarget(LivingEntity target) {
        return target != null && target != player && target.level() == player.level() && !target.isRemoved() && !target.isSpectator()
                && !(target instanceof net.minecraft.world.entity.npc.AbstractVillager)
                && !(target instanceof net.minecraft.world.entity.decoration.ArmorStand)
                && !(target instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwnerUUID() != null)
                && !player.isAlliedTo(target) && !target.isAlliedTo(player)
                && (!(target instanceof Player other) || player.canHarmPlayer(other))
                && TargetingUtil.isHostileLivingFor(player, target);
    }
    List<LivingEntity> nearby(double baseRadius) {
        double radius = Physique.reach(baseRadius);
        return player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
                target -> strikeTarget(target) && player.distanceToSqr(target) <= radius * radius && player.hasLineOfSight(target));
    }
    BlockHitResult wall(double baseDistance) {
        double distance = Physique.cast(baseDistance);
        Vec3 eye = player.getEyePosition();
        BlockHitResult block = player.level().clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(distance)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return block.getType() == HitResult.Type.BLOCK && block.getDirection().getAxis().isHorizontal() ? block : null;
    }
    LivingEntity aim(double baseDistance) {
        double distance = Physique.reach(baseDistance);
        Vec3 eye = player.getEyePosition();
        Vec3 end = player.level().clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(distance)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
        LivingEntity closest = null;
        double best = distance * distance;
        for (LivingEntity entity : player.level().getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(Physique.cast(1)))) {
            if (entity == player || !entity.isAlive() || !entity.isPickable() || entity.isSpectator()) continue;
            AABB box = entity.getBoundingBox().inflate(Physique.cast(0.15));
            Vec3 hit = box.contains(eye) ? eye : box.clip(eye, end).orElse(null);
            if (hit != null && eye.distanceToSqr(hit) < best && player.hasLineOfSight(entity)) {
                closest = entity;
                best = eye.distanceToSqr(hit);
            }
        }
        return closest;
    }

    private static final net.minecraft.resources.ResourceLocation PIERCE = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("dealt_force_skills", "philosopher_pierce");
    boolean hit(LivingEntity victim, String key, double damage, int stun, boolean wrestling, boolean bypass) {
        return hit(victim, key, damage, stun, wrestling, bypass, key.equals("whirlwind_palm") && spinTargets.contains(victim.getUUID()));
    }

    boolean hit(LivingEntity victim, String key, double damage, int stun, boolean wrestling, boolean bypass, boolean followup) {
        if (!strikeTarget(victim)) return false;
        Repeat old = repeats.get(victim.getUUID());
        int count = old != null && old.type.equals(key) ? Math.min(9, old.count + (followup ? 0 : 1)) : 0;
        double factor = Physique.repeat(count);
        damage += player.getAttributeValue(Attributes.ATTACK_DAMAGE) * Physique.attackRatio(key);
        if (state.form() == 3) damage *= 0.85;
        if (state.form() == 5 && wrestling) damage *= 0.8;
        boolean counter = state.has(7, 4) && state.returnUntil > state.now() && state.reflected > 0 && switch (key) {
            case "ginkaku_break", "heavy_punch", "charged_strike", "roll_counter", "low_kick", "uppercut", "slam", "throw" -> true;
            default -> false;
        };
        float stored = counter ? state.reflected : 0;
        damage += stored;
        DamageSource source = bypass ? SkillDamageHelper.trueDamage(player.serverLevel(), player, player)
                : SkillDamageHelper.source(player.serverLevel(), wrestling ? SkillDamageHelper.PHILOSOPHER_THROW
                : SkillDamageHelper.PHILOSOPHER_STRIKE, player, player);
        int protection = victim.invulnerableTime;
        boolean multiStrike = followup && key.equals("whirlwind_palm");
        double penetration = victim.getArmorValue() < 12 ? 0 : key.equals("ginkaku_break") ? 0.5
                : key.equals("bacon_punch") ? state.rank(0.5, 0.5, 0.65, 0.8, 1, 1) : 0;
        var armor = victim.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR);
        boolean pierce = penetration > 0 && armor != null && armor.getModifier(PIERCE) == null;
        if (pierce) armor.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(PIERCE, -penetration, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        if (counter) state.reflected = 0;
        if (multiStrike) victim.invulnerableTime = 0;
        boolean success = false;
        DamageSource previousBreak = breakingGuard;
        if (key.equals("ginkaku_break") && victim == state.counter) breakingGuard = source;
        try {
            success = SkillDamageHelper.hurt(victim, source, player, (float)(damage * factor));
        } finally {
            breakingGuard = previousBreak;
            if (pierce) armor.removeModifier(PIERCE);
            if (counter && !success && state.reflected == 0 && state.returnUntil > state.now()) state.reflected = stored;
            if (multiStrike) victim.invulnerableTime = Math.max(protection, victim.invulnerableTime);
        }
        if (!success) return false;
        state.solo.impact(victim, wrestling || key.equals("charged_strike") || key.equals("bacon_punch")
                || key.equals("bacon_quake") || key.equals("gosaku_press"));
        if (repeats.size() > 256) repeats.clear();
        repeats.put(victim.getUUID(), new Repeat(key, count));
        if (key.equals("whirlwind_palm")) spinTargets.add(victim.getUUID());
        if (stun > 0 && victim.isAlive()) {
            int duration = Math.max(1, (int)Math.round(stun * factor));
            boolean applied = victim.addEffect(new MobEffectInstance(ModEffects.STUN, duration, 0, false, false));
            if (applied && (key.equals("slam") || key.equals("slide_sweep") || key.equals("throw") && stun == 8)) {
                victim.setSprinting(false);
                com.rzy.dealt_force_skills.character.sineva.SinevaKnockdownState.apply(player, victim, duration);
            }
        }
        if (!followup) beat(key);
        if (counter) { state.returnUntil = 0; state.solo.once("return", 8); state.sound("ginkaku_return"); }
        return true;
    }

    private record Strike(String name, String title, String group, double cost, int cooldown, double damage) { }
    private int chargeTicks() {
        return state.form() == 2 ? (int)state.rank(14, 13, 12, 10, 8, 5) : 20;
    }
    boolean charging() {
        return state.exert() && state.freeHand() && state.now() - state.exertStart < chargeTicks()
                && state.guardStart < 0 && state.remaining("Charge") == 0 && state.grapple.target == null && !continuous()
                && !state.wall.active() && !state.engineering.busy() && !state.workshop.busy() && !state.locked();
    }
    private Strike strike() {
        if (!state.exert() || spinStart >= 0 || !state.freeHand() && !state.crushPick()) return null;
        long ticks = state.now() - state.exertStart;
        if (state.crushPick()) return ticks >= 16 ? baconStrike() : null;
        if (state.counterUntil > state.now() && state.has(7, 2) && state.counter != null && state.counter == aim(3.3)) return new Strike("ginkaku_break", "结构破击", "Counter", 1, 80, 7);
        if (state.now() < rollUntil) return new Strike("roll_counter", "翻滚反击", "Roll", 0.6, 30, 7);
        if (anchored && state.has(6, 4)) return new Strike("gosaku_press", "工程重压", "Press", 2, 60, 10);
        if (!player.onGround() && player.getY() > player.yOld + 0.01) return new Strike("uppercut", "升龙拳", "Upper", 1, 20, 10);
        if (state.has(2, 2) && ticks >= 16) return baconStrike();
        if (ticks >= chargeTicks())
            return new Strike("charged_strike", "蓄力重击", "Charge", 1.6, 40, 15 + (state.form() == 2 ? state.level() : 0));
        if (player.isShiftKeyDown()) return new Strike("low_kick", "下段扫踢", "Kick", 0.8, 20, 5);
        return new Strike("heavy_punch", "重拳", "Punch", 0.6, 6, 8);
    }
    private Strike baconStrike() {
        if (state.has(2, 4) && player.isShiftKeyDown() && player.getXRot() > 50)
            return new Strike("bacon_quake", "肌肉震荡", "Quake", 2.4, 80, 8);
        return new Strike("bacon_punch", "培根粉碎拳", "Charge", 1.4, 40, 16);
    }
    private boolean ready(Strike move) {
        return move != null && state.remaining(move.group) == 0 && state.afford(move.cost);
    }
    long strikeDelay() {
        if (elbowReady()) return 0;
        if (state.crushPick() && state.exert() && state.now() - state.exertStart < 16)
            return 16 - (state.now() - state.exertStart);
        Strike move = strike();
        if (move == null) return 0;
        long charge = state.now() - state.exertStart;
        if (state.has(2, 2) && charge >= 14 && charge < 16 && move.group.equals("Charge") && state.remaining("Charge") == 0)
            return 16 - charge;
        if (!anchored && state.has(6, 4) && player.isShiftKeyDown() && player.onGround() && state.remaining("Press") == 0) {
            long remaining = 13 - (state.now() - Math.max(state.exertStart, state.lastMove));
            if (remaining > 0 && remaining <= 3) return remaining;
        }
        return state.remaining(move.group);
    }

    void guide(CompoundTag tag) {
        long now = state.now();
        if (state.form() == 5 && now - rhythmAt <= 200) tag.putInt("rhythm", rhythm);
        if (canSpin()) Philosopher.guide(tag, "dance", dancing ? 0 : danceExit - now, DANCE_WINDOW);
        else if (canPursue()) Philosopher.guide(tag, "pursuit", pursuitUntil - now, 32);
        else if (state.exert() && !continuous() && state.guardStart < 0 && state.remaining("Wall") == 0 && wall(2) != null
                && aim(4) == null && state.afford(2) && state.counterUntil <= now && rollUntil <= now && !player.isShiftKeyDown()) {
            Philosopher.guide(tag, "enter", 0, 0);
        } else if (state.guardStart >= 0 && state.counterUntil <= now) {
            int parry = state.form() == 7 ? 8 + 2 * state.level() : 5;
            Philosopher.guide(tag, "guard", state.remaining("Parry") == 0 ? state.guardStart + parry - now : 0, parry);
        } else if (state.counterUntil > now && state.counter != null) {
            boolean pierce = state.has(7, 2) && state.remaining("Counter") == 0 && state.freeHand() && state.exert();
            Philosopher.guide(tag, pierce ? "break" : "reverse", state.counterUntil - now, COUNTER_WINDOW);
        } else if (royalReady()) Philosopher.guide(tag, "royal", knocked - now, 22);
        else if (followups() > 0) {
            tag.putInt("links", followups());
            Philosopher.guide(tag, "chain", comboUntil - now, CHAIN_WINDOW);
        } else if (elbowReady()) Philosopher.guide(tag, "step", stepUntil - now, STEP_WINDOW);
        else if (rollUntil > now && state.remaining("Roll") == 0) Philosopher.guide(tag, "roll", rollUntil - now, rollWindow());
        else if (anchored && state.has(6, 4) && state.remaining("Press") == 0) Philosopher.guide(tag, "press", 0, 0);
        else if (!anchored && state.has(6, 2) && state.exert() && player.isShiftKeyDown() && player.onGround())
            Philosopher.guide(tag, "anchor", 12 - (now - Math.max(state.exertStart, state.lastMove)), 12);
        else if (state.has(4, 2) && player.isSprinting() && state.momentum >= 40 && state.exertStart < 0 && state.remaining("Step") == 0)
            Philosopher.guide(tag, "sidestep", 0, 0);
        else if (state.has(3, 2) && player.isUnderWater() && state.momentum >= 20 && state.remaining("DiveAttack") == 0)
            Philosopher.guide(tag, "dive", 0, 0);
        else if (state.recovery > now) Philosopher.guide(tag, "recover", state.recovery - now, 8);
        else if (state.exert() && (state.freeHand() || state.crushPick()) && !continuous()) {
            int full = state.has(2, 2) ? 16 : chargeTicks();
            tag.putInt("wind", (int)Math.min(full, now - state.exertStart));
            tag.putInt("full", full);
            Strike move = strike();
            if (ready(move)) Philosopher.guide(tag, move.name, 0, 0);
        } else if (state.has(5, 4) && discount && now - rhythmAt < 200)
            Philosopher.guide(tag, "beat", rhythmAt + 200 - now, 200);
    }

    String hint() {
        if (dancing) return (ensemble ? "协作共舞" : "香蕉之舞") + (!state.has(5, 2) ? " · Lv.2 解锁旋风"
                : state.remaining("Spin") > 0 ? " · 旋风冷却中" : " · 加速回体");
        if (spinStart >= 0) return cyclone ? "香蕉旋风" : "双截旋风掌";
        if (state.guardStart >= 0) return "肉体格挡";
        if (state.workshop.counterWindow()) return "精准受身 · 主手待拆物＋副手切石机，左键拆解";
        if (royalReady()) return "王之受身 · 潜行＋方向＋冲刺";
        if (state.now() < state.recovery) return "收招中";
        StringJoiner out = new StringJoiner(" / ");
        if (followups() > 0) out.add("鬼步连击 · 剩余" + followups() + "次");
        if (elbowReady())
            out.add("瞬身接肘击");
        Strike move = strike();
        if (ready(move)) out.add(move.title);
        if (armed() && state.exert() && !state.locked() && weaponAt != state.now()) {
            boolean counter = state.now() < rollUntil;
            if (state.remaining(counter ? "Roll" : "Weapon") == 0 && state.afford(counter ? 0.6 : 1))
                out.add(counter ? "翻滚反击" : "重武冲击");
        }
        if (state.exert() && state.remaining("Wall") == 0 && wall(2) != null && aim(4) == null && state.afford(2)) out.add("啊踏浪");
        if (state.exert() && state.freeHand() && state.remaining("Guard") == 0 && state.afford(0.025)) out.add("格挡");
        if (state.fast() && state.momentum >= 50 && state.remaining("Express") == 0 && state.afford(2)) out.add("快车");
        else if (state.remaining("Grip") == 0 && state.afford(state.grapple.carryCost(0.6))) {
            LivingEntity aimed = aim(4);
            if (canReverse(aimed)) out.add("借力反摔");
            else if (state.grapple.permitted(aimed)) out.add(hostile(aimed) ? "抓取" : "搬运");
            else if (aimed == null && !state.field.hint().isEmpty()) out.add(state.field.hint());
            else if (aimed == null && !state.engineering.hint().isEmpty()) out.add(state.engineering.hint());
        }
        return out.toString();
    }
    private LivingEntity pursuit;
    private long pursuitUntil;
    private void pursue(LivingEntity victim) {
        pursuit = hostile(victim) ? victim : null;
        pursuitUntil = state.now() + 32;
    }
    private boolean canPursue() {
        return pursuit != null && pursuitUntil > state.now() && state.guardStart < 0 && !continuous()
                && state.freeHand() && state.remaining("Grip") == 0 && hostile(pursuit) && aim(4) == pursuit
                && player.hasLineOfSight(pursuit) && state.grapple.permitted(pursuit) && state.afford(state.grapple.carryCost(0.6));
    }
    Link link() {
        if (rushing() || rotating() || hanging) return null;
        if (canSpin()) return Link.SPIN;
        if (canPursue()) return Link.CATCH;
        if (elbowReady() && state.afford(1)) return Link.ELBOW;
        Strike move = strike();
        if (state.counterUntil > state.now() && state.counter != null) {
            if (ready(move) && move.name.equals("ginkaku_break")) return Link.BREAK;
            return canReverse(aim(3.3)) ? Link.REVERSE : null;
        }
        if (state.guardStart >= 0 || dancing || !ready(move)) return null;
        return switch (move.name) {
            case "roll_counter" -> Link.ROLL;
            case "gosaku_press" -> Link.PRESS;
            case "bacon_quake" -> Link.QUAKE;
            case "bacon_punch" -> Link.CRUSH;
            case "charged_strike" -> Link.HEAVY;
            case "low_kick" -> Link.KICK;
            case "uppercut" -> Link.UPPER;
            default -> Link.PUNCH;
        };
    }
    void advance(Link next) {
        switch (next) {
            case CATCH -> { state.grapple.catchAfterHit(pursuit); pursuit = null; }
            case REVERSE -> reverse(aim(3.3));
            case SPIN -> startCyclone();
            case CRUSH, QUAKE -> attack();
            case ELBOW -> {
                LivingEntity victim = aim(2.8);
                if (strikeTarget(victim) && player.hasLineOfSight(victim)) impact(victim, false, false, 25);
            }
            default -> {
                if (next == Link.PRESS) {
                    if (nearby(state.level() == 6 ? 5 : 4).stream().noneMatch(victim ->
                            victim.position().subtract(player.position()).dot(forward()) >= 0)) return;
                } else if (!strikeTarget(aim(3.3))) return;
                attack();
            }
        }
    }
    void attack() {
        if (elbowReady()) {
            LivingEntity victim = aim(2.8);
            if (strikeTarget(victim) && player.hasLineOfSight(victim)) {
                impact(victim, false, false, 25);
                return;
            }
        }
        if (!state.freeHand() && state.workshop.counterWindow() && player.getOffhandItem().is(net.minecraft.world.item.Items.STONECUTTER)) {
            state.workshop.counterDismantle();
            return;
        }
        Strike move = strike();
        if (!ready(move)) return;
        if (state.guardStart >= 0) {
            if (!move.name.equals("ginkaku_break")) return;
            state.guardStart = -1;
            state.cool("Guard", 10);
        }
        if (move.name.equals("bacon_punch") && aim(3.3) == null) { state.engineering.crush(false); return; }
        if (move.name.equals("bacon_quake") && nearby(state.level() == 6 ? 5 : 4).isEmpty()) { state.engineering.crush(true); return; }
        if (move.name.equals("gosaku_press") && nearby(state.level() == 6 ? 5 : 4).stream()
                .noneMatch(victim -> victim.position().subtract(player.position()).dot(forward()) >= 0)
                && state.engineering.begin(true)) return;
        double loss = state.spend(move.cost);
        if (loss < 0) return;
        state.cool(move.group, move.cooldown);
        state.solo.once(switch (move.name) {
            case "ginkaku_break" -> "break";
            case "gosaku_press" -> "pressure";
            case "bacon_quake" -> "quake";
            case "bacon_punch" -> "crush";
            case "charged_strike" -> "heavy";
            case "low_kick" -> "sweep";
            case "uppercut", "roll_counter" -> move.name;
            default -> "punch";
        }, Math.min(move.cooldown, 10));
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        LivingEntity target = aim(3.3);
        boolean success = false;
        if (move.name.equals("bacon_quake") || move.name.equals("gosaku_press")) {
            for (LivingEntity victim : nearby(state.level() == 6 ? 5 : 4)) {
                if (move.name.equals("gosaku_press") && victim.position().subtract(player.position()).dot(forward()) < 0) continue;
                if (hit(victim, move.name, move.damage, 6, false, false)) {
                    if (move.name.equals("gosaku_press")) victim.stopUsingItem();
                    if (!move.name.equals("gosaku_press") || victim.getBbWidth() * victim.getBbHeight() <= 3)
                        push(victim, victim.position().subtract(player.position()).normalize().scale(1.1).add(0, 0.3, 0));
                    success = true;
                }
            }
        } else if (hit(target, move.name, move.damage, 0, false, false)) {
            success = true;
            pursue(target);
            switch (move.name) {
                case "uppercut" -> {
                    push(target, forward().scale(0.15).add(0, 0.75, 0));
                    push(player, player.getDeltaMovement().add(0, 0.25, 0));
                }
                case "low_kick" -> {
                    target.setSprinting(false);
                    target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 16, 2));
                }
                case "ginkaku_break" -> {
                    state.counterUntil = 0;
                    if (target.isBlocking() && target instanceof Player defender) {
                        defender.getCooldowns().addCooldown(target.getUseItem().getItem(), 40);
                        target.stopUsingItem();
                    }
                    Philosopher defender = Philosopher.ACTIVE.get(target);
                    if (defender != null && (defender.guardStart >= 0 || defender.moves.charging())) {
                        defender.stopExert(false);
                        defender.solo.clear();
                        defender.moves.updateSpeed(false);
                    }
                }
                case "charged_strike" -> {
                    Vec3 direction = forward();
                    push(target, direction.scale(1.5).add(0, 0.18, 0));
                    knockback = new Knockback(target, target.position(), direction, state.now() + 15,
                            (int)Math.round(40 * Physique.repeat(repeats.get(target.getUUID()).count)));
                }
                default -> push(target, forward().scale(move.group.equals("Charge") ? 1.5 : 0.5).add(0, 0.18, 0));
            }
        }
        if (success && state.form() == 5 && move.name.equals("roll_counter"))
            StaminaManager.recover(player, loss * state.rank(0.1, 0.2, 0.3, 0.4, 0.5, 0.7));
        if (success) state.sound(move.name.equals("roll_counter") && lastRoll > 0 && state.now() - lastRoll <= 38 ? "billy_recovery" : move.name);
        state.heart(loss, success);
    }

    private boolean canReverse(LivingEntity aimed) {
        return state.counterUntil > state.now() && aimed == state.counter && hostile(aimed)
                && player.distanceToSqr(aimed) <= Physique.reachSquared(3) && player.hasLineOfSight(aimed) && state.grapple.permitted(aimed)
                && state.remaining("Counter") == 0 && state.afford(1.2);
    }
    boolean reverse(LivingEntity aimed) {
        if (!canReverse(aimed)) return false;
        double loss = state.spend(1.2);
        state.cool("Counter", 40);
        state.counterUntil = 0;
        boolean hit = hit(aimed, "reversal", state.form() == 7 ? 10 + 2 * state.level() : 6, 8, true, false);
        if (hit) state.sound("reversal");
        state.heart(loss, hit);
        return true;
    }

    boolean guard(DamageSource source, float amount) {
        if (source.getEntity() instanceof ServerPlayer other && Philosopher.ACTIVE.containsKey(other)
                && (Philosopher.ACTIVE.get(other).moves.reflecting
                || Philosopher.ACTIVE.get(other).moves.breakingGuard == source)) return false;
        if (state.guardStart < 0 || !state.exert() || !state.freeHand() || amount <= 0 || state.locked() || Philosopher.HELD.containsKey(player)
                || !(source.getEntity() instanceof LivingEntity attacker) || attacker == player
                || source.getSourcePosition() == null || source.getSourcePosition().subtract(player.position()).dot(forward()) <= 0
                || source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (state.now() - state.guardStart < (state.form() == 7 ? 8 + 2 * state.level() : 5)
                && state.remaining("Parry") == 0 && state.spend(0.8) >= 0) {
            state.solo.once("parry", 6);
            state.cool("Parry", 30);
            boolean melee = source.getDirectEntity() == attacker && hostile(attacker) && player.distanceToSqr(attacker) <= Physique.reachSquared(3);
            state.counter = melee ? attacker : null;
            state.counterUntil = melee ? state.now() + COUNTER_WINDOW : 0;
            if (state.has(7, 4) && melee && state.remaining("Return") == 0 && state.spend(1.6) >= 0) {
                state.returnUntil = state.now() + 60;
                state.reflected = Math.min(8, amount);
                state.cool("Return", 160);
            }
            if (hostile(attacker)) {
                Philosopher defender = Philosopher.ACTIVE.get(attacker);
                if (defender == null || !defender.moves.reflecting) {
                    reflecting = true;
                    try {
                        SkillDamageHelper.hurtUnscaled(attacker, SkillDamageHelper.source(player.serverLevel(),
                                SkillDamageHelper.PHILOSOPHER_STRIKE, player, player), amount);
                    } finally { reflecting = false; }
                }
            }
            state.sound(state.form() == 1 ? "van_counter" : "parry");
        } else if (!state.blocked) state.sound("block");
        if (!state.blocked && state.form() == 6) StaminaManager.recover(player, 0.3 * state.rank(0.35, 0.4, 0.45, 0.5, 0.55, 0.65));
        state.blocked = true;
        return true;
    }

    private final Set<UUID> spinTargets = new HashSet<>();
    void spin() {
        if (spinStart >= 0 || state.remaining("Spin") > 0) return;
        cyclone = false;
        spinCost = state.spend(1.5);
        if (spinCost < 0) return;
        enhanced = rhythm >= 5;
        if (enhanced) rhythm -= 5;
        state.cool("Spin", 40);
        spinStart = state.now();
        spinHits = 0;
        spinHit = false;
        spinTargets.clear();
        state.sound("whirlwind_palm");
    }
    private long expressUntil, lungeUntil, comboUntil, stepUntil, lastRoll, knocked;
    private static final int STEP_WINDOW = 40, CHAIN_WINDOW = 100, COUNTER_WINDOW = 24, DANCE_WINDOW = 16;
    private int rollWindow() {
        return 18 + (state.form() == 0 ? (int)state.rank(10,12,14,16,20,30) : 0);
    }
    private boolean elbowReady() {
        return state.has(4, 2) && (stepUntil > state.now() || followups() > 0) && state.freeHand()
                && state.guardStart < 0 && !continuous() && state.momentum >= 25 && state.remaining("dash_elbow") == 0;
    }
    double restingMomentum() {
        double reserved = stepUntil > state.now() && state.has(4, 2) ? Math.min(25, state.momentum) : 0;
        return Math.max(reserved, state.momentum - 1.25);
    }
    void stride(boolean running) {
        if (running && state.has(4, 2) && inputVector().lengthSqr() > 0 && state.momentum >= 25
                && state.freeHand() && state.grapple.target == null && !continuous() && state.remaining("dash_elbow") == 0)
            stepUntil = state.now() + STEP_WINDOW;
    }
    private boolean peakCombo;
    private int combos;
    int followups() {
        if (!state.has(4, 4) || comboUntil <= state.now()) return 0;
        return Math.max(0, (peakCombo && state.level() == 6 ? 3 : 2) - combos);
    }
    private double rushCost;
    private Vec3 rushStart;

    boolean rushing() { return expressUntil > 0; }
    private double knockStrength;
    void knockback(double strength) {
        if (!Double.isFinite(strength) || strength <= 0) return;
        knocked = state.now() + 22;
        knockStrength = Math.min(1, strength);
    }
    private Vec3 inputVector() {
        int longitudinal = (state.direction & 1) - ((state.direction >> 1) & 1);
        int lateral = ((state.direction >> 2) & 1) - ((state.direction >> 3) & 1);
        return forward().scale(longitudinal).add(forward().yRot((float)Math.PI / 2).scale(lateral));
    }
    boolean royalReady() {
        return knocked > state.now() && state.has(0, 4) && state.remaining("Royal") == 0 && state.remaining("Tumble") == 0
                && player.getDeltaMovement().horizontalDistanceSqr() > 0.0025 && !player.isPassenger() && !player.isFallFlying()
                && !player.getAbilities().flying && !continuous() && state.afford(1.2);
    }
    void sprintPress() {
        if (state.grapple.target != null || continuous() || state.wall.active() || state.locked()) return;
        boolean royal = royalReady();
        if (player.isShiftKeyDown() && (player.onGround() || royal) && state.remaining("Tumble") == 0) {
            double paid = state.spend(royal ? 1.2 : 1);
            if (paid < 0) return;
            if (royal) {
                state.cool("Royal", 120);
                lastRoll = state.now();
                knocked = 0;
                state.recovery = state.now();
            }
            state.cool("Tumble", 16);
            state.solo.once(royal ? "royal_roll" : "roll", 10);
            beat("roll");
            rollUntil = state.now() + rollWindow();
            Vec3 velocity = player.getDeltaMovement();
            Vec3 direction = royal ? inputVector() : forward();
            if (direction.lengthSqr() < 0.001) direction = forward();
            double gain = royal ? 0.5 * Math.min(knockStrength, velocity.horizontalDistance()) : 0;
            push(player, direction.normalize().scale(1.15 + gain).add(0, royal ? Math.min(0.16, velocity.y) : 0, 0));
            state.heart(paid, true);
        } else if (!player.onGround() && player.fallDistance < 2 && state.remaining("Lunge") == 0 && state.spend(1) >= 0) {
            state.cool("Lunge", 25);
            lungeUntil = state.now() + 20;
            push(player, forward().scale(1.25).add(0, 0.15, 0));
        }
    }
    private boolean rush(LivingEntity aimed) {
        if (state.fast() && state.momentum >= 50) {
            if (state.remaining("Express") > 0) return true;
            rushCost = state.spend(2);
            if (rushCost < 0) return true;
            state.cool("Express", 120);
            state.sound("express");
            expressUntil = state.now() + 16;
            rushStart = player.position();
            return true;
        }
        if (lungeUntil > state.now() && aimed != null && state.grapple.permitted(aimed)) {
            if (state.remaining("Pounce") > 0 || !player.getBoundingBox().inflate(Physique.cast(1)).intersects(aimed.getBoundingBox())) return true;
            double paid = state.spend(1);
            if (paid < 0) return true;
            lungeUntil = 0;
            state.cool("Pounce", 40);
            if (hostile(aimed)) hit(aimed, "pounce", 6, 0, false, false);
            if (aimed.isAlive()) state.grapple.take(aimed);
            state.sound("pounce");
            state.heart(paid, true);
            return true;
        }
        if (!player.onGround() && hostile(aimed) && state.grapple.permitted(aimed)
                && player.getBoundingBox().inflate(Physique.cast(0.65)).intersects(aimed.getBoundingBox())) {
            if (state.remaining("Bomb") > 0 || !state.afford(2)) return true;
            state.grapple.take(aimed);
            state.grapple.bomb();
            return true;
        }
        return false;
    }
    private void rushTick() {
        double range = state.form() == 4 ? state.rank(16,18,20,22,24,30) : 14;
        double distance = rushStart.distanceTo(player.position());
        for (LivingEntity target : nearby(2.5)) {
            if (player.getBoundingBox().inflate(Physique.cast(0.65)).intersects(target.getBoundingBox()) && state.grapple.permitted(target, true)) {
                boolean hit = hit(target, "express", 18, 10, true, false);
                state.heart(rushCost, hit);
                if (hit) state.insight.earn(1, 0, 2);
                expressUntil = 0;
                push(player, Vec3.ZERO);
                return;
            }
        }
        if (state.now() >= expressUntil || distance >= range || player.horizontalCollision) {
            expressUntil = 0;
            state.heart(rushCost, false);
            push(player, Vec3.ZERO);
        } else push(player, forward().scale(Math.min(range - distance, range / 16.0)).add(0, player.getDeltaMovement().y, 0));
    }
    private void startCyclone() {
        spinCost = state.spend(1.2);
        if (spinCost < 0) return;
        dancing = ensemble = false;
        danceExit = 0;
        cyclone = true;
        state.field.beginCyclone();
        enhanced = rhythm >= 5;
        if (enhanced) rhythm -= 5;
        state.cool("Spin", 60);
        spinStart = state.now();
        spinTargets.clear();
        spinHits = 0;
        spinHit = false;
        state.sound("banana_spin");
    }
    boolean specialBegin() {
        if (state.workshop.proficiency(3) >= 2 && player.isUnderWater() && StaminaManager.data(player).getInt("SwimBoostTicks") > 0
                && state.momentum >= 20 && state.remaining("DiveAttack") == 0) {
            LivingEntity aimed = aim(4);
            if (state.grapple.permitted(aimed) && (state.form() == 3 || !hostile(aimed)) && state.spend(1.2) >= 0) {
                state.momentum -= 20;
                state.cool("DiveAttack", 40);
                push(player, player.getLookAngle().scale(1.2));
                if (hostile(aimed)) {
                    if (hit(aimed, "manan_dive", 12, 0, false, false)) {
                        aimed.setAirSupply(0);
                        push(aimed, player.getLookAngle().scale(0.8));
                        state.sound("manan_dive");
                    }
                } else { state.grapple.take(aimed); state.sound("manan_rescue"); }
                return true;
            }
        }
        int side = (state.direction & 12);
        if (!state.has(4, 2) || !player.isSprinting() || inputVector().lengthSqr() == 0 || state.momentum < 40
                || state.remaining("Step") > 0 || state.spend(1) < 0) return false;
        state.cool("Step", 20);
        stepUntil = state.now() + STEP_WINDOW;
        state.momentum -= 15;
        Vec3 dash = side == 4 || side == 8 ? forward().yRot(side == 4 ? (float)Math.PI / 2 : -(float)Math.PI / 2)
                .scale(1.25).add(forward().scale(0.35)) : inputVector().normalize().scale(1.25);
        push(player, dash);
        state.solo.once("sidestep", 6);
        state.sound("kazuya_step");
        return true;
    }
    boolean tryInteraction(LivingEntity aimed) {
        if (aimed == null && state.wall.enter(wall(2))) return true;
        if (rush(aimed)) return true;
        if (aimed == null && (state.field.interact() || state.engineering.levelingIntent() && state.engineering.begin(false)
                || state.workshop.begin() || state.engineering.begin(false))) return true;
        if (aimed == null && state.form() == 5 && state.exertStart < 0 && state.freeHand()
                && player.getOffhandItem().isEmpty() && player.onGround()) {
            dancing = true;
            danceExit = 0;
            updateEnsemble();
            return true;
        }
        if (aimed == null && !player.onGround() && wall(1.5) != null) {
            hanging = true;
            state.sound("hang");
            return true;
        }
        return false;
    }
    private boolean hanging;
    private void updateEnsemble() {
        ensemble = player.serverLevel().players().stream().anyMatch(other -> other != player && other.isAlive()
                && player.distanceToSqr(other) <= Physique.reachSquared(6) && player.hasLineOfSight(other)
                && Philosopher.ACTIVE.containsKey(other) && Philosopher.ACTIVE.get(other).moves.dancing());
    }
    void stopGrip() {
        if (dancing && state.has(5, 2)) danceExit = state.now() + DANCE_WINDOW;
        hanging = dancing = ensemble = false;
    }
    void jump() {
        if (state.now() - state.lastJump < 4) return;
        state.lastJump = state.now();
        if (anchored) { anchored = false; state.stopExert(true); return; }
        if (hanging) {
            hanging = false;
            push(player, forward().scale(0.15).add(0, 0.65, 0));
        } else if (player.onGround()) {
            double jumpCost;
            if (player.isSprinting() && (jumpCost = state.spend(1)) >= 0) {
                push(player, forward().scale(1.1).add(0, 0.52, 0));
                jumpUntil = state.now() + 18;
                expectMotion("leap", 15, forward(), jumpCost);
            } else if (state.exert() && player.isShiftKeyDown() && state.now() - state.exertStart >= 10 && state.spend(1.2) >= 0) {
                int mobility = state.workshop.proficiency(4);
                double height = mobility == 0 ? 5 : new int[]{10, 12, 14, 16, 20, 24}[mobility - 1];
                push(player, new Vec3(0, Math.sqrt(0.16 * height) + height * 0.014, 0));
                state.solo.once("vault", 10);
                state.sound("high_jump");
            }
        } else if (state.exert()) {
            BlockHitResult block = wall(1.5);
            if (block != null) {
                double kickCost;
                if (state.kicks >= (state.form() == 4 ? state.rank(2, 4, 8, 16, 32, 64) : 1)
                        || state.momentum < 10 || (kickCost = state.spend(0.8)) < 0) return;
                state.kicks++;
                state.airJump = false;
                state.momentum -= 10;
                Vec3 normal = Vec3.atLowerCornerOf(block.getDirection().getNormal());
                expectMotion("wall_kick", 10, normal, kickCost);
                boolean rebound = followups() > 0 && player.horizontalCollision;
                if (rebound) combos++;
                push(player, normal.scale(rebound ? 1.45 : 0.85).add(0, 0.65, 0));
                state.solo.once("wall_kick", 8);
                state.sound("wall_kick");
            } else if (!state.airJump && state.momentum >= 20 && state.spend(1) >= 0) {
                state.airJump = true;
                state.momentum -= 20;
                push(player, forward().scale(0.75).add(0, 0.55, 0));
                state.solo.once("air_step", 8);
                state.sound("air_jump");
            }
        }
    }
    private int pending;
    private Vec3 pendingFrom, pendingDirection;
    private String pendingAction;
    private double pendingCost;
    private long pendingAt;
    private void expectMotion(String action, int reward, Vec3 direction, double cost) {
        pendingFrom = player.position();
        pendingDirection = direction;
        pendingAction = action;
        pendingCost = cost;
        pendingAt = state.now();
        pending = reward;
    }
    void sneak() {
        lastSneak = state.now();
        double slideCost;
        if (player.onGround() && player.isSprinting() && state.remaining("Slide") == 0 && (slideCost = state.spend(1)) >= 0) {
            state.cool("Slide", 20);
            slideUntil = state.now() + 10;
            expectMotion("slide", 10, forward(), slideCost);
            push(player, forward().scale(1.1));
        }
    }
    float fall(float distance) {
        if (distance < 4 || state.grapple.animating() || Philosopher.HELD.containsKey(player)) return 1;
        double paid;
        if (state.now() - lastSneak <= 5 && (paid = state.spend(1)) >= 0) {
            rollUntil = state.now() + 8 + (state.form() == 0 ? (int)state.rank(10, 12, 14, 16, 20, 30) : 0);
            push(player, forward().scale(1.1));
            state.addMomentum(Math.min(20, distance));
            state.heart(paid, true);
            state.solo.once("roll", 10);
            state.sound("breakfall");
            beat("roll");
            if (state.form() == 3) player.heal((float)(player.getMaxHealth() * state.rank(0.2, 0.3, 0.4, 0.5, 0.8, 1)));
            return 0.25F;
        }
        if (state.exert() && player.isShiftKeyDown() && state.remaining("Dive") == 0 && (paid = state.spend(1.8)) >= 0) {
            state.cool("Dive", 60);
            state.solo.once("drop", 10);
            state.sound("diving_slam");
            boolean landed = false;
            for (LivingEntity victim : nearby(state.form() == 2 ? 4 + state.level() : 2 + distance * 0.1))
                landed |= hit(victim, "diving_slam", 4 + distance * 1.5, 4, false, false);
            state.heart(paid, landed);
            return 0.05F * (1 - 0.1F * (state.insight.extra(3) + state.insight.extra(6)));
        }
        return 1;
    }
    private static final net.minecraft.resources.ResourceLocation SPEED = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("dealt_force_skills", "philosopher_movement");
    void updateSpeed(boolean clear) {
        var speed = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        var previous = speed.getModifier(SPEED);
        double factor = clear ? 1 : (state.form() == 6 ? 0.85 : state.form() == 1 ? 0.9 : 1)
                * (anchored ? 0.12 : rotating() && !cyclone ? 0.25 : charging() ? 0.65 : 1);
        if (previous != null && previous.amount() == factor - 1) return;
        if (previous != null) speed.removeModifier(SPEED);
        if (factor != 1) speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                SPEED, factor - 1, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
    private record Knockback(LivingEntity target, Vec3 start, Vec3 direction, long until, int duration) { }
    private Knockback knockback;

    private void checkCollision() {
        Knockback pendingHit = knockback;
        if (pendingHit == null) return;
        LivingEntity target = pendingHit.target;
        Vec3 travel = target.position().subtract(pendingHit.start);
        if (!target.isAlive() || target.isRemoved() || target.level() != player.level() || !strikeTarget(target)
                || target.isPassenger() || state.now() >= pendingHit.until || travel.lengthSqr() > 100
                || !target.level().hasChunkAt(target.blockPosition())) { knockback = null; return; }
        if (!target.horizontalCollision || travel.dot(pendingHit.direction) < 0.03) return;
        AABB edge = target.getBoundingBox().deflate(0.005).move(pendingHit.direction.scale(0.12));
        if (!target.level().hasChunksAt(BlockPos.containing(edge.minX, edge.minY, edge.minZ),
                BlockPos.containing(edge.maxX, edge.maxY, edge.maxZ))) { knockback = null; return; }
        if (target.level().getBlockCollisions(target, edge).iterator().hasNext()) {
            knockback = null;
            target.addEffect(new MobEffectInstance(ModEffects.STUN, pendingHit.duration, 0, false, false));
        }
    }

    void tick(boolean moved) {
        long now = state.now();
        if (pursuit != null && (now >= pursuitUntil || state.grapple.target != null || !hostile(pursuit))) pursuit = null;
        checkCollision();
        if (state.counterUntil <= now) state.counter = null;
        if (state.returnUntil <= now || !state.has(7, 4)) state.reflected = 0;
        if (state.level() < 6) rhythm = Math.min(25, rhythm);
        if (now - rhythmAt > 200) { rhythm = 0; lastBeat = ""; discount = false; }
        if (dancing) {
            if (!state.freeHand() || !player.getOffhandItem().isEmpty() || !player.onGround()) stopGrip();
            else if (now % 10 == 0) updateEnsemble();
        }
        if (player.onGround()) { state.airJump = false; state.kicks = 0; }
        if (pending > 0 && (player.isPassenger() || player.getAbilities().flying)) pending = 0;
        if (pending > 0 && now - pendingAt > 4) {
            pending = 0;
            state.heart(pendingCost, false);
        }
        if (pending > 0 && moved && !player.horizontalCollision && player.position().subtract(pendingFrom).dot(pendingDirection) >= 0.12) {
            beat(pendingAction);
            state.addMomentum(pending);
            state.insight.earn(4, 0, 2);
            state.heart(pendingCost, true);
            pending = 0;
        }
        if (rushing()) { rushTick(); return; }
        if (state.has(6, 2) && state.exert() && player.isShiftKeyDown() && (player.onGround() || hanging)
                && !moved && now - Math.max(state.exertStart, state.lastMove) >= 12) {
            if (!anchored && state.spend(0.6) >= 0) { anchored = true; state.sound("gosaku_anchor"); }
            if (anchored && state.upkeep(0.015) < 0) anchored = false;
            if (anchored) {
                player.setSprinting(false);
                for (LivingEntity contact : nearby(1.2)) {
                    if (contact.getBbWidth() * contact.getBbHeight() > 3 || !contact.isPushable()) continue;
                    Vec3 away = contact.position().subtract(player.position()).multiply(1, 0, 1).normalize();
                    if (away.dot(forward()) > 0) push(contact, away.scale(0.16).add(0, contact.getDeltaMovement().y, 0));
                }
            }
        } else anchored = false;
        if (hanging) {
            if (player.onGround() || wall(1.5) == null || state.upkeep((anchored ? 0.01 : 0.02) * (1 - 0.05 * (state.insight.extra(0) + state.insight.extra(5)))) < 0) hanging = false;
            else { player.fallDistance = 0; push(player, Vec3.ZERO); }
            return;
        }
        if (spinStart >= 0) {
            boolean banana = state.form() == 5;
            int hits = banana ? 4 + 2 * state.level() : 6;
            int duration = cyclone ? 40 : 18;
            double drain = cyclone && now - spinStart < duration ? state.upkeep(0.02) : 0;
            if (drain > 0) spinCost += drain;
            if (now - spinStart >= duration || drain < 0) { state.heart(spinCost, spinHit); spinStart = -1; cyclone = false; }
            else if ((now - spinStart) * hits >= spinHits * duration && spinHits < hits) {
                if (cyclone) spinHit |= state.field.sweep(enhanced);
                if (enhanced && state.direction != 0) {
                    Vec3 motion = inputVector();
                    if (motion.lengthSqr() > 0) push(player, motion.normalize().scale(0.45).add(0, player.getDeltaMovement().y, 0));
                }
                for (LivingEntity entity : nearby(cyclone ? (enhanced ? 3.5 : 2) : banana ? state.rank(5, 5.5, 6, 6.5, 7, 8) + (enhanced ? 1 : 0) : 2.5)) {
                    spinHit |= hit(entity, "whirlwind_palm", cyclone ? 20.0 / hits : banana ? (state.level() == 6 ? 15.0 : 12.0) / hits : 6, 0, false, false);
                }
                spinHits++;
            }
            return;
        }
        if (state.engineering.busy() || state.workshop.busy() || !moved || !state.exert() || state.guardStart >= 0 || state.grapple.target != null || state.lastAction == now) return;
        boolean knee = jumpUntil > now && !player.onGround();
        boolean slide = !knee && slideUntil > now;
        if (!knee && !slide && !state.fast()) return;
        String key = knee ? "flying_knee" : slide ? "slide_sweep" : "dash_elbow";
        double need = knee ? (state.form() == 4 ? 22 - 2 * state.level() : 20) : slide ? 10 : 25;
        if (state.momentum < need || state.remaining(key) > 0) return;
        for (LivingEntity victim : nearby(2)) {
            if (!player.getBoundingBox().inflate(Physique.cast(0.45)).intersects(victim.getBoundingBox())) continue;
            if (victim.position().subtract(player.position()).dot(forward()) < 0) continue;
            impact(victim, knee, slide, need);
            break;
        }
    }
    private void impact(LivingEntity victim, boolean knee, boolean slide, double need) {
        double loss = state.spend(slide ? 0.6 : 1);
        if (loss < 0) return;
        boolean ghost = stepUntil > state.now();
        stepUntil = 0;
        String key = knee ? "flying_knee" : slide ? "slide_sweep" : "dash_elbow";
        double maximum = state.form() == 4 ? (state.level() == 6 ? 26 : 14 + 2 * state.level()) : 14;
        double damage = knee ? 16 : slide ? 5 : 6 + (maximum - 6) * state.momentum / 100;
        boolean opener = state.has(4, 4) && (state.fast() || ghost) && !knee && !slide && state.momentum >= 80 && state.remaining("Combo") == 0;
        boolean chained = followups() > 0;
        state.momentum -= need;
        state.solo.once(knee ? "knee" : slide ? "slide" : "elbow", 8);
        state.cool(key, knee ? 30 : 20);
        boolean success = hit(victim, key, damage, slide ? 8 : 4, false, false);
        if (success) {
            pursue(victim);
            if (opener) {
                comboUntil = state.now() + CHAIN_WINDOW;
                peakCombo = state.level() == 6;
                combos = 0;
                state.cool("Combo", 100);
                state.sound("kazuya_combo");
            } else {
                state.sound(key);
                if (chained) combos++;
            }
            victim.setSprinting(false);
            push(victim, forward().scale(knee ? 1.7 : 0.5).add(0, 0.2, 0));
            double retained = opener || chained ? 0.95 : state.form() == 4 ? state.rank(0.2, 0.3, 0.4, 0.5, 0.6, 0.8) : 0.1;
            push(player, player.getDeltaMovement().scale(retained));
        }
        state.heart(loss, success);
    }
    String motion() {
        if (spinStart >= 0) return cyclone ? "cyclone" : "palm";
        if (dancing) return ensemble ? "ensemble" : "dance";
        if (hanging) return "hang";
        if (rushing()) return "express";
        if (state.guardStart >= 0) return "guard";
        if (anchored) return "anchor";
        if (!state.exert() || player.isUsingItem()) return "";
        return charging() || state.crushPick() || state.freeHand() && state.now() - state.exertStart >= chargeTicks() ? "charge" : "exert";
    }
    boolean hanging() { return hanging; }
    boolean anchored() { return anchored; }
    boolean rotating() { return spinStart >= 0; }
}
