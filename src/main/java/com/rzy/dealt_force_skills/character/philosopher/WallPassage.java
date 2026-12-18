package com.rzy.dealt_force_skills.character.philosopher;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

final class WallPassage {
    private final Philosopher state;
    private final ServerPlayer player;
    private final List<Float> impacts = new ArrayList<>();
    private BlockPos inside;
    private Vec3 origin;
    private static final String RETURN = "WallReturn";
    private Direction through;
    private int steps;
    private long until, nextMove, retryAfter;
    private boolean supported;

    WallPassage(Philosopher state) {
        this.state = state;
        player = state.player;
    }
    boolean active() { return inside != null; }
    long remainingTicks() { return Math.max(0, until - state.now()); }
    long anchorPosition() { return inside.asLong(); }

    private int limit() { return state.has(3, 4) ? (int)state.rank(0, 0, 0, 8, 12, 16) : 0; }

    String hint() {
        return (limit() > 0 ? "魔男之境 " + steps + "/" + limit() + " · 发力+方向 / " : "")
                + "跳跃穿墙 / 左键灌伤 / 掌握返回";
    }

    private boolean anchored(BlockPos point) {
        return player.isAlive() && !player.isRemoved() && player.blockPosition().equals(point)
                && player.level().dimension().location().toString().equals(state.insight.data.getCompound(RETURN).getString("dimension"));
    }

    boolean valid() {
        if (!active()) return false;
        if (!anchored(inside)) leave(player.isRemoved());
        else if (state.now() >= until || player.isPassenger() || player.isSpectator() || state.locked()
                || !solid(inside) || !solid(inside.above()) || supported && !support(inside)) leave(true);
        return active();
    }

    private boolean support(BlockPos point) {
        BlockPos floor = point.below();
        return allowed(floor) && player.level().getBlockState(floor).isFaceSturdy(player.level(), floor, Direction.UP);
    }

    private void saveExit() {
        var recovery = new net.minecraft.nbt.CompoundTag();
        recovery.putString("dimension", player.level().dimension().location().toString());
        recovery.putLong("inside", inside.asLong());
        recovery.putLong("origin", BlockPos.containing(origin).asLong());
        state.insight.data.put(RETURN, recovery);
    }

    void recoverExit() {
        if (active() || !state.insight.data.contains(RETURN)) return;
        var recovery = state.insight.data.getCompound(RETURN);
        BlockPos old = BlockPos.of(recovery.getLong("inside"));
        BlockPos back = BlockPos.of(recovery.getLong("origin"));
        if (!recovery.contains("inside", net.minecraft.nbt.Tag.TAG_LONG) || !recovery.contains("origin", net.minecraft.nbt.Tag.TAG_LONG)
                || !player.level().dimension().location().toString().equals(recovery.getString("dimension"))
                || !player.blockPosition().equals(old) || old.distSqr(back) > 324 || !player.isAlive() || player.isSpectator()
                || player.isPassenger() || player.level().noCollision(player, player.getBoundingBox())) {
            state.insight.data.remove(RETURN);
            return;
        }
        if (state.now() < retryAfter) return;
        retryAfter = state.now() + 10;
        Vec3 destination = nearestExit(back);
        if (destination == null && !old.equals(back)) destination = nearestExit(old);
        if (destination != null) restore(destination);
    }

    private void restore(Vec3 destination) {
        if (!safe(destination)) return;
        player.teleportTo(destination.x, destination.y, destination.z);
        if (player.position().distanceToSqr(destination) > 0.01) return;
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        state.insight.data.remove(RETURN);
    }

    private Vec3 nearestExit(BlockPos center) {
        for (BlockPos pos : BlockPos.withinManhattan(center, 5, 4, 5)) {
            Vec3 candidate = Vec3.atBottomCenterOf(pos);
            if (safe(candidate)) return candidate;
        }
        return null;
    }
    private boolean allowed(BlockPos point) {
        return player.level().hasChunkAt(point) && player.level().getWorldBorder().isWithinBounds(point)
                && player.level().mayInteract(player, point) && !player.level().isOutsideBuildHeight(point);
    }
    private boolean solid(BlockPos point) {
        if (!allowed(point)) return false;
        BlockState block = player.level().getBlockState(point);
        return block.isCollisionShapeFullBlock(player.level(), point) && !block.hasBlockEntity()
                && block.getDestroySpeed(player.level(), point) >= 0 && block.getFluidState().isEmpty();
    }
    private boolean safe(Vec3 point) {
        BlockPos feet = BlockPos.containing(point);
        var bounds = player.getBoundingBox().move(point.subtract(player.position()));
        return allowed(feet) && allowed(feet.above()) && allowed(feet.below())
                && player.level().getWorldBorder().isWithinBounds(bounds)
                && player.level().hasChunksAt(BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
                BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ))
                && player.level().getFluidState(feet).isEmpty() && player.level().getFluidState(feet.above()).isEmpty()
                && player.level().noCollision(player, bounds)
                && player.level().getBlockState(feet.below()).isFaceSturdy(player.level(), feet.below(), Direction.UP)
                && !player.level().getBlockState(feet.below()).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                && !player.level().getBlockState(feet).is(net.minecraft.tags.BlockTags.FIRE)
                && !player.level().getBlockState(feet.above()).is(net.minecraft.tags.BlockTags.FIRE);
    }
    private Vec3 exit(BlockPos column, Direction toward) {
        for (int offset = 1; offset <= 6; offset++) {
            BlockPos point = column.relative(toward, offset);
            if (solid(point) && solid(point.above())) continue;
            Vec3 candidate = Vec3.atBottomCenterOf(point);
            return safe(candidate) ? candidate : null;
        }
        return null;
    }
    private double cost(double amount) {
        return amount * (state.form() == 0 ? state.rank(0.9, 0.85, 0.8, 0.75, 0.7, 0.6) : 1);
    }
    boolean enter(BlockHitResult wall) {
        if (active() || wall == null || !wall.getDirection().getAxis().isHorizontal() || !state.exert()
                || state.grapple.target != null || player.isPassenger() || player.isSpectator() || !player.isAlive()) return false;
        BlockPos hit = wall.getBlockPos();
        if (wall.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK || !allowed(hit)
                || player.getEyePosition().distanceToSqr(wall.getLocation()) > Physique.reachSquared(2) + 0.0001
                || Vec3.atCenterOf(hit).distanceToSqr(wall.getLocation()) > 0.751) return false;
        BlockPos point = hit.getY() == player.blockPosition().getY() ? hit : hit.below();
        if (!solid(point) || !solid(point.above())) return false;
        if (state.remaining("Wall") > 0) return true;
        Direction direction = wall.getDirection().getOpposite();
        Vec3 back = Vec3.atBottomCenterOf(point.relative(wall.getDirection()));
        if (!safe(back) || exit(point, direction) == null || state.spend(cost(2)) < 0) return true;
        origin = back;
        through = direction;
        steps = 0;
        until = state.now() + (state.form() == 3 ? (int)state.rank(60, 70, 80, 90, 100, 120) : 100);
        nextMove = state.now() + 5;
        state.cool("Wall", 200);
        state.guardStart = -1;
        state.momentum = 0;
        player.stopUsingItem();
        move(point);
        if (anchored(point)) { state.solo.once("enter", 6); state.sound("atalang"); }
        else leave(false);
        return true;
    }
    private void move(BlockPos point) {
        if (!point.equals(inside)) supported = support(point);
        inside = point;
        retryAfter = 0;
        saveExit();
        Vec3 position = Vec3.atBottomCenterOf(inside);
        player.teleportTo(position.x, position.y, position.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
    }
    private Direction inputDirection() {
        Direction heading = player.getDirection();
        int side = state.direction & 12;
        if (side == 4) return heading.getCounterClockWise();
        if (side == 8) return heading.getClockWise();
        return switch (state.direction & 3) {
            case 1 -> heading;
            case 2 -> heading.getOpposite();
            default -> null;
        };
    }

    void tick() {
        if (!valid()) return;
        if (state.upkeep(0.03) < 0) {
            leave(true);
            return;
        }
        Direction toward = inputDirection();
        if (steps < limit() && state.exert() && toward != null && state.now() >= nextMove) {
            BlockPos next = inside.relative(toward);
            if (solid(next) && solid(next.above()) && (exit(next, through) != null || exit(next, through.getOpposite()) != null)
                    && state.spend(0.4) >= 0) {
                move(next);
                if (!anchored(next)) { leave(false); return; }
                state.solo.once("realm", 5);
                if (++steps == 1) state.sound("manan_realm");
            }
            nextMove = state.now() + 5;
        }
        if (player.position().distanceToSqr(Vec3.atBottomCenterOf(inside)) > 0.0025) move(inside);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
    }
    void absorb(float amount) {
        if (Float.isFinite(amount) && amount > 0) impacts.add(amount * (state.form() == 3 ? state.level() : 1));
    }
    void leave(boolean restore) {
        if (!active()) return;
        BlockPos old = inside;
        inside = null;
        impacts.clear();
        steps = 0;
        nextMove = until = 0;
        if (restore && player.isRemoved() && !player.isDeadOrDying() && player.blockPosition().equals(old)) return;
        if (!restore || !anchored(old)) {
            state.insight.data.remove(RETURN);
            return;
        }
        Vec3 destination = safe(origin) ? origin : exit(old, through.getOpposite());
        if (destination == null) destination = nearestExit(BlockPos.containing(origin));
        if (destination == null) destination = exit(old, through);
        if (destination == null) destination = nearestExit(old);
        if (destination != null) {
            restore(destination);
            if (player.position().distanceToSqr(destination) <= 0.01) state.solo.once("exit", 8);
        } else {
            retryAfter = state.now() + 10;
            state.solo.clear();
            state.message("附近没有安全落脚点，已结束潜伏；原地等待出口重新开放");
        }
    }
    void action(int key) {
        if (key == Philosopher.GRIP) { leave(true); return; }
        if (key != Philosopher.JUMP && key != Philosopher.ATTACK) return;
        Direction heading = inputDirection();
        if (heading == null) heading = player.getDirection();
        Vec3 point = heading == through.getOpposite() ? null : exit(inside, heading);
        if (point == null) { heading = through; point = exit(inside, heading); }
        if (point == null) { state.message("出口已封堵，请选择其他方向或按掌握返回"); return; }
        double price = cost(key == Philosopher.JUMP ? 0.8 : 1.5);
        if (!state.afford(price)) { state.message("出墙体力不足"); return; }
        player.teleportTo(point.x, point.y, point.z);
        if (player.position().distanceToSqr(point) > 0.01) {
            if (!anchored(inside)) leave(false);
            return;
        }
        List<Float> stored = List.copyOf(impacts);
        leave(false);
        if (state.spend(price) < 0) return;
        state.solo.once("exit", 8);
        Vec3 forward = Vec3.atLowerCornerOf(heading.getNormal());
        Techniques.push(player, forward.scale(0.5).add(0, 0.15, 0));
        if (key == Philosopher.JUMP) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 16, 1));
            return;
        }
        for (LivingEntity target : state.moves.nearby(3)) {
            if (target.position().subtract(point).dot(forward) < 0) continue;
            state.moves.hit(target, "wall_exit", 8, 0, false, false);
            for (float amount : stored) {
                if (!target.isAlive()) break;
                target.invulnerableTime = 0;
                com.rzy.dealt_force_skills.skill.SkillDamageHelper.hurtUnscaled(target,
                        com.rzy.dealt_force_skills.skill.SkillDamageHelper.source(player.serverLevel(),
                                com.rzy.dealt_force_skills.skill.SkillDamageHelper.PHILOSOPHER_STRIKE, player, player), amount);
            }
        }
    }
}
