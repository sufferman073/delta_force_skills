package com.rzy.dealt_force_skills.character.philosopher;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class FieldWork {
    private final Philosopher state;
    private final ServerPlayer player;
    private int remaining;

    FieldWork(Philosopher state) {
        this.state = state;
        player = state.player;
    }

    private int capacity() {
        int level = state.workshop.proficiency(5);
        return level == 0 ? 0 : new int[]{2, 6, 10, 18, 32, 50}[level - 1];
    }

    private boolean eligible() {
        return player.isAlive() && !player.isRemoved() && !player.isPassenger() && !player.isCreative() && player.mayBuild() && !player.isSpectator() && capacity() > 0;
    }

    private boolean ripe(BlockState block) {
        return block.getBlock() instanceof CropBlock crop && crop.isMaxAge(block);
    }

    private boolean seeds(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof CropBlock;
    }

    String hint() {
        if (!eligible() || !(player.pick(Physique.cast(4), 1, false) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return "";
        BlockState block = player.level().getBlockState(hit.getBlockPos());
        if (player.getMainHandItem().isEmpty() && ripe(block)) return "掌握·批量收获";
        if (block.is(Blocks.FARMLAND) && seeds(player.getMainHandItem())) return "掌握·批量播种";
        return "";
    }

    boolean interact() {
        if (hint().isEmpty()) return false;
        BlockHitResult hit = (BlockHitResult)player.pick(Physique.cast(4), 1, false);
        boolean plant = !player.getMainHandItem().isEmpty();
        if (!state.afford(0.6)) { state.message("体力不足，未进行农业操作"); return true; }
        int count = work(hit.getBlockPos(), plant, capacity(), Physique.reach(4));
        state.cool("Grip", 8);
        if (count > 0) {
            state.heart(state.spend(0.6), true);
            if (!state.moves.rotating()) state.solo.once(plant ? "sow" : "harvest", 10);
            state.moves.beat(plant ? "plant" : "harvest");
            state.message((plant ? "播种 " : "收获 ") + count + " 株");
        }
        return true;
    }

    private boolean accessible(BlockPos pos, Vec3 point) {
        if (!player.level().hasChunksAt(pos.offset(-1, 0, -1), pos.offset(1, 0, 1)) || !player.level().getWorldBorder().isWithinBounds(pos)
                || !player.level().mayInteract(player, pos) || player.getEyePosition().distanceToSqr(point) > Physique.reachSquared(5)) return false;
        BlockHitResult result = player.level().clip(new ClipContext(player.getEyePosition(), point,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return result.getType() == HitResult.Type.MISS || pos.equals(result.getBlockPos());
    }

    int work(BlockPos center, boolean plant, int limit, int radius) {
        if (!eligible()) return 0;
        ItemStack held = player.getMainHandItem();
        int count = 0;
        int max = Math.min(capacity(), limit);
        for (BlockPos cursor : BlockPos.withinManhattan(center, radius, 0, radius)) {
            if (count >= max || plant && (!seeds(held) || held.isEmpty() || held != player.getMainHandItem())) break;
            BlockPos pos = cursor.immutable();
            if (!player.level().hasChunkAt(pos)) continue;
            BlockState block = player.level().getBlockState(pos);
            if (plant ? !block.is(Blocks.FARMLAND) || !player.level().isEmptyBlock(pos.above()) : !ripe(block)) continue;
            Vec3 point = Vec3.atBottomCenterOf(pos).add(0, plant ? 0.9375 : 0.5, 0);
            if (!accessible(pos, point)) continue;
            if (plant) {
                if (!player.level().mayInteract(player, pos.above()) || !player.mayUseItemAt(pos.above(), Direction.UP, held)) continue;
                BlockHitResult hit = new BlockHitResult(point, Direction.UP, pos, false);
                player.gameMode.useItemOn(player, player.level(), held, InteractionHand.MAIN_HAND, hit);
                if (player.level().getBlockState(pos.above()).getBlock() instanceof CropBlock) count++;
            } else if (player.gameMode.destroyBlock(pos)) count++;
        }
        return count;
    }

    void beginCyclone() { remaining = capacity(); }

    boolean sweep(boolean enhanced) {
        if (!eligible()) return false;
        int before = remaining;
        boolean collected = false;
        BlockPos center = player.blockPosition();
        if (remaining > 0) remaining -= work(center, false, remaining, Physique.reach(enhanced ? 3 : 2));
        for (ItemEntity item : player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(Physique.reach(enhanced ? 3.5 : 2)))) {
            if (!player.hasLineOfSight(item)) continue;
            int count = item.getItem().getCount();
            item.playerTouch(player);
            collected |= item.isRemoved() || item.getItem().getCount() < count;
        }
        return remaining < before || collected;
    }
}
