package com.rzy.dealt_force_skills.character.philosopher;

import com.rzy.dealt_force_skills.character.catdad.CatDadStateManager;
import com.rzy.dealt_force_skills.character.gambler.GamblerArenaManager;
import com.rzy.dealt_force_skills.character.nikaidou.NikaidouHiroWitchificationStateManager;
import com.rzy.dealt_force_skills.character.stinger.StingerStateManager;
import com.rzy.dealt_force_skills.character.tempest.TempestStateManager;
import com.rzy.dealt_force_skills.character.vlinder.VlinderStateManager;
import com.rzy.dealt_force_skills.team.RoundStartFreezeManager;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public final class Philosopher {
    static final Map<ServerPlayer, Philosopher> ACTIVE = new HashMap<>();
    static final Map<LivingEntity, Grapple> HELD = new HashMap<>();
    public static final int GRIP = 1, BEGIN = 2, END = 3, CORE = 4, ATTACK = 5, USE = 6,
            STOP_USE = 7, JUMP = 8, RELEASE_GRIP = 9, SNEAK = 10, FORM = 20;
    enum Link {
        ELBOW("鬼步肘击"), CATCH("追身抓取"), SPIN("香蕉旋风"), REVERSE("借力反摔"), EXIT("出墙灌伤"),
        SLAM("抱摔"), BACK("背摔"), WALL("墙壁摔"), FAIRY("妖精连摔"), TOSS("投掷"), BOMB("炸弹摔"),
        FANTASY("深邃压制"), DRIVER("打桩"), BREAK("结构破击"), ROLL("翻滚反击"), PRESS("工程重压"),
        QUAKE("肌肉震荡"), CRUSH("粉碎拳"), HEAVY("蓄力重击"), PUNCH("重拳"), KICK("扫踢"), UPPER("升龙拳"), STORM("风暴炸弹摔");
        final String title;
        Link(String title) { this.title = title; }
        int input() { return 100 + ordinal(); }
    }

    Link link() {
        if (wall.active()) return Link.EXIT;
        if (grapple.target != null) return grapple.link();
        return moves.link();
    }
    final ServerPlayer player;
    final PhilosopherGrowth growth;
    final Insight insight;
    final Workshop workshop;
    final Engineering engineering;
    final FieldWork field;
    final WallPassage wall;
    final Grapple grapple;
    final Techniques moves;
    private Vec3 previous;
    private Vec3 lastStride = Vec3.ZERO;
    double momentum;
    int switching = -1, direction;
    final SoloMotion solo;
    long switchAt, lastMove, releaseUntil, recovery, exertStart = -1, guardStart = -1, lastAction = -1;
    long counterUntil, returnUntil, lastFail = -100, lastJump;
    boolean storm, exertVoice, blocked, airJump;
    private boolean downed;
    int kicks, vault;
    LivingEntity counter;
    float reflected;
    private CompoundTag lastSync;
    private long nextPreview;
    private record Buffered(int action, int direction, long at, LivingEntity target, boolean force) { }
    private Buffered buffered;
    private boolean tapUse;

    private boolean defer(int action, boolean royal) {
        if (action < 100 && action != ATTACK && action != USE && action != GRIP && action != JUMP && action != CORE && action != 11) return false;
        long delay = Math.max(royal ? 0 : recovery - now(), lastAction == now() ? 1 : 0);
        if (exertStart >= 0 && !exert() && action != CORE && action != 11)
            delay = Math.max(delay, exertStart + 2 - now());
        if (action == ATTACK && grapple.target == null) delay = Math.max(delay, moves.strikeDelay());
        if (action == USE && grapple.target == null) delay = Math.max(delay, remaining("Guard"));
        if (delay <= 0) { buffered = null; return false; }
        if (delay <= 8 && buffered == null) {
            buffered = new Buffered(action, direction, now() + delay, grapple.target, exertStart >= 0);
            tapUse = false;
        }
        return true;
    }

    private void flushInput() {
        Buffered next = buffered;
        if (next == null) return;
        if (next.target != grapple.target || next.force != (exertStart >= 0) || wall.active() || switching >= 0
                || workshop.busy() || engineering.busy() || grapple.animating() || moves.rotating() || moves.rushing()
                || !player.isAlive() || player.isSpectator() || locked() || HELD.containsKey(player) || now() > next.at + 1) {
            buffered = null;
            return;
        }
        if (now() < next.at) return;
        int current = direction;
        boolean release = tapUse && next.action == USE;
        buffered = null;
        direction = next.direction;
        try {
            action(next.action);
            buffered = null;
            if (release) action(STOP_USE);
        } finally { direction = current; }
    }

    Philosopher(ServerPlayer player) {
        this.player = player;
        growth = new PhilosopherGrowth(player);
        insight = new Insight(player);
        previous = player.position();
        workshop = new Workshop(this);
        engineering = new Engineering(this);
        field = new FieldWork(this);
        wall = new WallPassage(this);
        grapple = new Grapple(this);
        moves = new Techniques(this);
        solo = new SoloMotion(this);
    }

    public static boolean selected(Player player) {
        return player instanceof ServerPlayer && CharacterSelectionManager.getStoredSelectedCharacterId(player)
                .filter(ModCharacters.PHILOSOPHER_ID::equals).isPresent();
    }

    static Philosopher get(ServerPlayer player) {
        if (!selected(player)) return null;
        Philosopher state = ACTIVE.get(player);
        if (state != null && state.insight.data != player.getPersistentData().get(Insight.ROOT)) cleanup(player);
        return ACTIVE.computeIfAbsent(player, Philosopher::new);
    }

    static Philosopher current(Player player) {
        return player instanceof ServerPlayer server ? get(server) : null;
    }

    private static final List<String> COOLDOWNS = List.of(
            "Grip", "Rest", "Core", "Switch", "Wall", "Escape", "Guard", "Parry", "Return", "Counter",
            "Bomb", "Slam", "Suplex", "WallSlam", "Choke", "Throw", "Driver", "Bind", "Roll", "Weapon",
            "Press", "Upper", "Quake", "Charge", "Kick", "Punch", "Spin", "Royal", "Tumble", "Lunge",
            "Express", "Pounce", "DiveAttack", "Step", "Slide", "Dive", "Combo", "flying_knee", "slide_sweep", "dash_elbow");

    public static void onSelected(ServerPlayer player) {
        Philosopher state = get(player);
        if (state != null) state.growth.update();
    }

    public static int lootMultiplier(Player player) {
        return selected(player) ? 1 + ModGameRules.effectiveExperienceLevel(player) / 10 : 1;
    }

    public static void multiplyLoot(ItemStack stack, int multiplier,
                                    java.util.function.Consumer<ItemStack> extra) {
        if (stack.isEmpty() || multiplier <= 1) return;
        long total = (long)stack.getCount() * multiplier;
        int maximum = Math.max(1, stack.getMaxStackSize());
        stack.setCount((int)Math.min(total, maximum));
        for (long left = total - stack.getCount(); left > 0; left -= maximum) {
            extra.accept(stack.copyWithCount((int)Math.min(left, maximum)));
        }
    }

    public static void refreshSkills(ServerPlayer player) {
        Philosopher state = get(player);
        if (state == null) return;
        COOLDOWNS.forEach(state.insight.data::remove);
        if (state.liberated()) state.storm = true;
        state.sync(false);
    }

    public static void deselect(ServerPlayer player) {
        cleanup(player);
        PhilosopherGrowth.remove(player);
    }

    public static void cleanup(LivingEntity entity) {
        Grapple control = HELD.get(entity);
        if (control != null) control.free();
        Philosopher state = ACTIVE.remove(entity);
        if (state != null) {
            state.engineering.cancel(false);
            state.workshop.cancel(false);
            state.grapple.free();
            state.wall.leave(true);
            state.solo.clear();
            state.moves.clear();
            state.moves.updateSpeed(true);
        }
    }

    long now() { return SkillCooldownHelper.now(player); }
    int form() { return insight.form(); }
    boolean liberated() { return releaseUntil > now(); }
    boolean exert() { return exertStart >= 0 && now() >= exertStart + 2; }
    int level() { return insight.level(form()) + (liberated() ? 1 : 0); }
    boolean has(int form, int rank) { return form() == form && level() >= rank; }
    double rank(double... values) { return values[level() - 1]; }
    boolean freeHand() { return player.getMainHandItem().isEmpty(); }
    boolean crushPick() { return Physique.crushPick(form(), level(), player.getMainHandItem()); }
    boolean fast() { return player.isSprinting() && StaminaManager.data(player).getInt("SprintBoostTicks") > 0; }
    long remaining(String key) { return Math.max(0, insight.data.getLong(key) - now()); }
    void cool(String key, int ticks) { insight.data.putLong(key, now() + SkillCooldownHelper.ticks(player, ticks)); }
    void sound(String key) { PhilosopherAudio.play(player, key); }
    void message(String text) { player.displayClientMessage(Component.literal(text), true); }

    public static double capacity(Player player) {
        Philosopher state = current(player);
        return state == null ? 1 : 1.5 + (state.insight.total() - 8) * 0.1;
    }

    public static double cost(Player player, double amount) {
        return cost(player, amount, true);
    }

    public static double cost(Player player, double amount, boolean activeCost) {
        Philosopher state = current(player);
        if (state == null) return amount;
        return amount * Physique.strain(state.insight.total()) * (state.form() == 0 ? 0.9 : 1)
                * (state.liberated() ? 0.7 : 1) * (activeCost ? state.moves.rhythmCost() : 1);
    }

    public static void spent(Player player, double amount) {
        Philosopher state = ACTIVE.get(player);
        if (state != null && amount > 0 && state.form() == 5) state.moves.spentBeat();
    }

    public static boolean canRecover(ServerPlayer player, long last) {
        Philosopher state = get(player);
        long tick = player.level().getGameTime();
        if (state == null) return StaminaRules.canRecover(tick, last);
        if (state.exertStart >= 0 || state.grapple.target != null || state.wall.active() || state.workshop.busy() || state.engineering.busy() || state.moves.continuous() && !state.moves.dancing()) return false;
        return state.moves.dancing() || state.liberated() || tick - last >= StaminaRules.RECOVERY_DELAY * Physique.strain(state.insight.total());
    }

    public static double regen(Player player) {
        Philosopher state = current(player);
        if (state == null) return 1;
        return (1.2 + (state.insight.total() - 8) * 0.05) * (1 + ModGameRules.effectiveExperienceLevel(player) * 0.01)
                * (state.form() == 2 ? 0.85 : state.form() == 5 ? 1.2 : 1) * state.moves.danceBonus();
    }

    boolean afford(double amount) {
        return StaminaManager.canConsume(player, amount) == StaminaManager.ConsumeResult.SUCCESS;
    }

    boolean canMaintain(double amount) {
        return StaminaManager.canConsume(player, amount, false) == StaminaManager.ConsumeResult.SUCCESS;
    }

    double upkeep(double amount) {
        double before = StaminaManager.currentValue(player);
        if (StaminaManager.maintain(player, amount) != StaminaManager.ConsumeResult.SUCCESS) return -1;
        return Math.max(0, before - StaminaManager.currentValue(player));
    }

    double spend(double amount) {
        double before = StaminaManager.currentValue(player);
        if (StaminaManager.consume(player, amount) != StaminaManager.ConsumeResult.SUCCESS) return -1;
        return Math.max(0, before - StaminaManager.currentValue(player));
    }

    void heart(double paid, boolean success) {
        if (paid <= 0) return;
        int total = insight.total();
        StaminaManager.recover(player, paid * (success ? Physique.praise(total) : Physique.discipline(total)));
    }

    void cancel() {
        double saved = Physique.tolerance(insight.total());
        CompoundTag stamina = StaminaManager.data(player);
        stamina.putLong("LastSpend", Math.min(stamina.getLong("LastSpend"), player.level().getGameTime()
                - Math.round(saved * StaminaRules.RECOVERY_DELAY * Physique.strain(insight.total()))));
        recovery -= Math.round(Math.max(0, recovery - now()) * saved);
    }

    void addMomentum(double value) {
        momentum = Math.min(100, momentum + value * (form() == 4 ? rank(1.6, 1.8, 2, 2.2, 2.6, 3) : form() == 7 ? 0.75 : 1));
    }

    void combat() { insight.data.putLong("Combat", now() + 100); switching = -1; }
    boolean locked() {
        return player.isSleeping() || player.hasEffect(ModEffects.STUN.get())
                || player.hasEffect(ModEffects.WEBBED.get()) || player.hasEffect(ModEffects.N_TWO_FROZEN.get())
                || player.hasEffect(ModEffects.TEMPEST_DISARMED.get()) || StingerStateManager.isDowned(player)
                || VlinderStateManager.isDowned(player) || CatDadStateManager.isDowned(player)
                || TempestStateManager.isActionLocked(player) || NikaidouHiroWitchificationStateManager.isActionLocked(player)
                || com.rzy.dealt_force_skills.character.rover.RoverStateManager.isDowned(player)
                || RoundStartFreezeManager.isFrozen(player) || GamblerArenaManager.blocksSkillUse(player);
    }

    boolean canSwitch() {
        return remaining("Combat") == 0 && remaining("Switch") == 0 && !HELD.containsKey(player)
                && grapple.target == null && !workshop.busy() && !engineering.busy() && !wall.active() && !moves.continuous() && !locked();
    }

    static boolean enclosed(LivingEntity player) {
        Philosopher state = ACTIVE.get(player);
        return state != null && state.wall.active();
    }

    public record Craft(int branch, int rank, String input, String output, int amount) { }
    public static java.util.List<Craft> craftCatalog() { return Workshop.catalog(); }

    public static void open(ServerPlayer player) {
        Philosopher state = get(player);
        if (state != null) state.sync(true);
    }

    public static void input(ServerPlayer player, int action, int direction) {
        Philosopher state = get(player);
        if (state == null || !player.isAlive() || player.isSpectator()) return;
        if (action == 12) {
            if (state.now() >= state.nextPreview && player.connection != null) {
                state.nextPreview = state.now() + 15;
                CompoundTag query = new CompoundTag();
                query.putBoolean("recipeUpdate", true);
                state.workshop.preview(query);
                NetworkHandler.sendToPlayer(new S2C_PhilosopherState(query), player);
            }
            return;
        }
        state.direction = direction & 15;
        if (action == 0) return;
        try {
            state.action(action);
            state.sync(false);
        } catch (RuntimeException exception) {
            cleanup(player);
            com.mojang.logging.LogUtils.getLogger().error("Philosopher input interrupted", exception);
        }
    }

    void action(int action) {
        if (action == END) { stopExert(!locked() && !HELD.containsKey(player)); return; }
        if (action == STOP_USE) {
            if (buffered != null && buffered.action == USE) { tapUse = true; return; }
            if (grapple.target != null) grapple.releaseUse();
            else stopGuard();
            return;
        }
        if (action == RELEASE_GRIP) { moves.stopGrip(); return; }
        if (wall.active()) {
            if (!wall.valid()) return;
            if (action == CORE || action == Link.EXIT.input()) action = ATTACK;
            if (action == BEGIN && exertStart < 0 && remaining("Rest") == 0 && spend(0.3) >= 0) exertStart = now();
            else wall.action(action);
            return;
        }
        if (grapple.target != null && !grapple.validate()) return;
        if (action == BEGIN && grapple.escape()) return;
        if (HELD.containsKey(player) || locked() || player.isSleeping()) return;
        if (engineering.busy()) { if (action == GRIP) engineering.grip(); return; }
        if (workshop.busy()) { if (action == GRIP) workshop.cancel(true); return; }
        if (action >= 30 && action < 38) { workshop.toggle(action - 30); return; }
        if (action >= FORM && action < FORM + 8) {
            int choice = action - FORM;
            if (choice != form() && insight.open(choice) && canSwitch() && switching < 0) {
                switching = choice;
                switchAt = now() + 20;
            } else message("尚未解锁、冷却中，或当前状态无法转换");
            return;
        }
        if (action == GRIP && grapple.animating()) { grapple.action(action); return; }
        if (switching >= 0 || grapple.animating() || moves.rushing() || moves.rotating()) return;
        if (grapple.target == null && (action == BEGIN || action == CORE) && moves.danceWindow()) {
            if (moves.canSpin()) action = Link.SPIN.input();
            else if (moves.dancing()) {
                message(!has(5, 2) ? "香蕉旋风需要 Lv.2" : remaining("Spin") > 0 ? "香蕉旋风冷却中" : "旋风需要双手空置、落地和足够体力");
                return;
            }
        }
        if (action == BEGIN) {
            if (exertStart < 0 && remaining("Rest") == 0 && (grapple.target != null || !moves.specialBegin()) && spend(0.3) >= 0) {
                exertStart = now();
                solo.once("exert_start", 3);
                exertVoice = false;
            }
            return;
        }
        if (action == SNEAK) { if (grapple.target == null) moves.sneak(); return; }
        if (action == CORE || action >= 100) {
            Link next = link();
            if (action != CORE && (next == null || next.input() != action)) return;
            if (next != null) {
                if (defer(next.input(), false)) return;
                lastAction = now();
                if (grapple.target != null) grapple.advance(next);
                else moves.advance(next);
                return;
            }
            if (grapple.enemy() && !player.onGround()) return;
            if (grapple.target == null && exertStart >= 0 && crushPick()) {
                if (!defer(ATTACK, false)) moves.attack();
                return;
            }
            if (grapple.target == null && exertStart >= 0 && !exert() && freeHand()) {
                defer(ATTACK, false);
                return;
            }
        }
        boolean royal = action == 11 && grapple.target == null && player.isShiftKeyDown() && moves.royalReady();
        if (defer(action, royal) || now() == lastAction || now() < recovery && !royal) return;
        lastAction = now();
        if (action == CORE) {
            if (liberated()) {
                message(!storm ? "本次解放已使用风暴炸弹摔" : grapple.enemy() ? "暂时无法使用风暴炸弹摔" : "先抓住敌人");
            } else if (remaining("Core") == 0 && spend(0.2 * StaminaManager.maximum(player)
                    / (Physique.strain(insight.total()) * (form() == 0 ? 0.9 : 1))) >= 0) {
                releaseUntil = now() + 400;
                cool("Core", 1800);
                storm = true;
                sound(level() == 6 && form() == 0 ? "billy_peak" : level() == 6 && form() == 1 ? "van_domain"
                        : level() == 6 && form() == 3 ? "manan_peak" : "release");
            }
            return;
        }
        if (grapple.target != null) { grapple.action(action); return; }
        switch (action) {
            case GRIP -> grapple.start();
            case ATTACK -> moves.attack();
            case USE -> {
                if (freeHand() && exert() && guardStart < 0 && remaining("Guard") == 0) {
                    guardStart = now();
                    blocked = false;
                }
            }
            case JUMP -> moves.jump();
            case 11 -> moves.sprintPress();
        }
    }

    void stopGuard() {
        if (guardStart < 0) return;
        if (!blocked && now() - guardStart <= 4 && exert() && player.onGround() && direction == 0
                && grapple.target == null && !HELD.containsKey(player) && !locked() && !wall.active()
                && switching < 0 && !workshop.busy() && !moves.continuous() && now() >= recovery
                && now() != lastAction) { lastAction = now(); moves.spin(); }
        guardStart = -1;
        cool("Guard", 10);
    }

    void stopExert(boolean voluntary) {
        if (exertStart < 0) return;
        buffered = null;
        grapple.stopPressure();
        guardStart = exertStart = -1;
        insight.data.putLong("Rest", now() + 4);
        if (voluntary) cancel();
    }

    void tick() {
        growth.update();
        boolean falling = com.rzy.dealt_force_skills.character.sineva.SinevaKnockdownState.active(player);
        if (falling && !downed && player.isAlive()) sound("knockdown");
        downed = falling;
        wall.recoverExit();
        long tick = now();
        Vec3 delta = player.position().subtract(previous);
        previous = player.position();
        double travel = delta.horizontalDistance();
        Vec3 stride = new Vec3(delta.x, 0, delta.z);
        boolean moved = travel >= 0.08 && travel < 2 && !player.isPassenger() && !player.getAbilities().flying
                && !player.isFallFlying() && !player.isSpectator() && !player.isSleeping() && !locked()
                && !wall.active() && !HELD.containsKey(player) && !grapple.animating();
        if (delta.lengthSqr() > 16 && !wall.active()) {
            buffered = null;
            engineering.cancel(false);
            workshop.cancel(false);
            momentum = 0;
            grapple.free();
            solo.clear();
            stopExert(false);
            moves.clear();
            switching = -1;
            moved = false;
        }
        boolean running = moved && player.isSprinting() && !player.horizontalCollision && travel >= 0.12
                && travel <= (fast() ? 1.6 : 0.85) && stride.dot(moves.forward()) > 0.06 && stride.dot(lastStride) >= 0;
        lastStride = moved ? stride : Vec3.ZERO;
        if (running || moved && !player.isSprinting()) {
            lastMove = tick;
            if (running) addMomentum(fast() ? 1.2 : 0.6);
        } else if (tick - lastMove >= 10) momentum = moves.restingMomentum();
        insight.travel(moved && player.isSprinting() ? travel : 0, moved || player.isUsingItem());
        int remainingVault = StaminaManager.data(player).getInt("VaultTicks");
        if (vault == 1 && remainingVault == 0 && moved && !player.horizontalCollision) {
            addMomentum(8);
            moves.beat("vault");
            insight.earn(4, 0, 2);
        }
        vault = remainingVault;
        if (switching >= 0) {
            if (!canSwitch()) switching = -1;
            else if (tick >= switchAt) {
                insight.data.putInt("Form", switching);
                insight.data.putLong("Switch", tick + 300);
                switching = -1;
                momentum = 0;
                releaseUntil = 0;
                storm = false;
                stopExert(false);
                moves.clear();
                sound("switch_" + Physique.VOICES[form()]);
            }
        }
        if (releaseUntil != 0 && tick >= releaseUntil) {
            storm = false;
            releaseUntil = 0;
            sound("release_end");
        }
        flushInput();
        if (HELD.containsKey(player) || locked()) {
            stopExert(false);
            wall.leave(true);
            engineering.cancel(false);
            workshop.cancel(false);
            grapple.free();
            moves.clear();
        } else {
            if (exert()) {
                if (!exertVoice) { if (!wall.active()) sound("exert"); exertVoice = true; }
                if (upkeep((guardStart >= 0 ? 0.5 : 0.2) / 20) < 0) {
                    stopExert(false);
                    sound("stamina_empty");
                }
            }
            if (workshop.busy()) workshop.tick();
            else if (engineering.busy()) { engineering.preview(); engineering.tick(); moves.tick(moved); }
            else if (wall.active()) wall.tick();
            else { grapple.tick(); moves.stride(running); moves.tick(moved); }
        }
        solo.tick();
        moves.updateSpeed(false);
        if (tick % 3 == 0) sync(false);
    }

    static void guide(CompoundTag tag, String route, long ticks, int duration) {
        tag.putString("route", route);
        if (ticks > 0) {
            tag.putInt("window", (int)Math.min(12000, ticks));
            tag.putInt("span", Math.max((int)ticks, duration));
        }
    }

    void sync(boolean open) {
        if (player.connection == null) return;
        CompoundTag tag = new CompoundTag();
        insight.snapshot(tag);
        tag.putBoolean("page", open);
        if (open) workshop.preview(tag);
        tag.putInt("legacy", workshop.inherited());
        tag.putBoolean("wall", wall.active());
        if (wall.active()) tag.putLong("wallPos", wall.anchorPosition());
        tag.putBoolean("held", HELD.containsKey(player));
        tag.putBoolean("grip", grapple.target != null);
        tag.putBoolean("force", exert());
        tag.putBoolean("counterWork", workshop.counterWindow());
        tag.putBoolean("storm", storm);
        if (buffered != null) tag.putBoolean("queued", true);
        if (!engineering.busy() && !workshop.busy() && switching < 0 && !locked() && !HELD.containsKey(player)) {
            if (wall.active()) guide(tag, "wall", wall.remainingTicks(), 100);
            else if (grapple.target != null) grapple.guide(tag);
            else moves.guide(tag);
            Link next = link();
            if (next != null && recovery - now() <= 8) {
                tag.putInt("nextAction", next.input());
                tag.putString("nextTitle", next.title);
            }
        }
        tag.putInt("rank", level());
        tag.putInt("momentum", (int)momentum);
        tag.putInt("switch", (int)Math.max(remaining("Switch"), remaining("Combat")));
        tag.putInt("pending", switching < 0 ? 0 : (int)(switchAt - now()));
        tag.putInt("gripCd", (int)remaining("Grip"));
        tag.putInt("exertCd", (int)remaining("Rest"));
        tag.putInt("coreCd", (int)remaining("Core"));
        tag.putInt("release", (int)Math.max(0, releaseUntil - now()));
        tag.putString("hint", engineering.busy() ? engineering.hint() : workshop.busy() ? workshop.hint() : wall.active() ? wall.hint() : switching >= 0 ? "转换中" : HELD.containsKey(player) ?
                (remaining("Escape") == 0 && afford(1.5) ? "发力·挣脱" : "受控") : grapple.target != null ? grapple.hint() : moves.hint());
        if (open || !tag.equals(lastSync) || now() % (wall.active() ? 12 : 60) == 0) {
            NetworkHandler.sendToPlayer(new S2C_PhilosopherState(tag), player);
            lastSync = tag;
        }
    }
}
