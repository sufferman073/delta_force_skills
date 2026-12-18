package com.rzy.dealt_force_skills.character.philosopher;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class Engineering {
    record Limits(int batch, int radius, int width, int depth, int carry) { }
    private static final Limits[] LIMITS = {
            new Limits(60, 8, 10, 10, 10), new Limits(150, 16, 10, 30, 20),
            new Limits(290, 24, 30, 30, 40), new Limits(360, 32, 40, 40, 60),
            new Limits(450, 40, 50, 50, 80), new Limits(590, 49, 70, 70, 120)
    };
    static Limits limits(int rank) { return LIMITS[rank - 1]; }
    private static final Set<Block> SOLIDS = Set.of(Blocks.STONE, Blocks.COBBLESTONE, Blocks.DIRT,
            Blocks.GRASS_BLOCK, Blocks.COARSE_DIRT, Blocks.GRANITE, Blocks.ANDESITE, Blocks.DIORITE,
            Blocks.COBBLED_DEEPSLATE, Blocks.DEEPSLATE, Blocks.NETHERRACK, Blocks.SANDSTONE,
            Blocks.STONE_BRICKS, Blocks.BRICKS, Blocks.GLASS, Blocks.SMOOTH_STONE, Blocks.TERRACOTTA,
            Blocks.OAK_LOG, Blocks.SPRUCE_LOG, Blocks.BIRCH_LOG, Blocks.DARK_OAK_LOG, Blocks.ACACIA_LOG,
            Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.BIRCH_PLANKS, Blocks.DARK_OAK_PLANKS,
            Blocks.JUNGLE_PLANKS, Blocks.ACACIA_PLANKS, Blocks.MANGROVE_PLANKS, Blocks.CHERRY_PLANKS);
    private static final java.util.Map<ServerLevel, java.util.LinkedHashSet<Long>> MODIFIED = new java.util.WeakHashMap<>();

    static boolean mark(ServerLevel level, BlockPos pos) {
        var cells = MODIFIED.computeIfAbsent(level, ignored -> new java.util.LinkedHashSet<>());
        boolean fresh = !cells.remove(pos.asLong());
        cells.add(pos.asLong());
        if (cells.size() > 65536) cells.remove(cells.iterator().next());
        return fresh;
    }

    static boolean modified(ServerLevel level, BlockPos pos) {
        var cells = MODIFIED.get(level);
        return cells != null && cells.contains(pos.asLong());
    }

    private enum Mode { BUILD, LEVEL, CARRY, MOVE, PUSH, QUAKE, CRUSH }
    private final Philosopher state;
    private final ServerPlayer player;
    private final ServerLevel world;
    private Mode mode;
    private BlockPos origin, destination;
    private Direction across, forward;
    private Vec3 start;
    private BlockState source;
    private ItemStack held, offhand;
    private int rank, slot, cursor, completed, limit, width, depth;
    private long expire;
    private final List<BlockPos> sources = new ArrayList<>();
    private final List<Integer> supply = new ArrayList<>();
    private final List<BlockPos> plan = new ArrayList<>();
    private int supplyIndex;
    private boolean transferring, earnedMove, selecting;
    private int scanLane, scanColumns, scanStep;
    private final java.util.Map<Integer, ItemStack> materials = new java.util.HashMap<>();
    private double paid;

    Engineering(Philosopher state) {
        this.state = state;
        player = state.player;
        world = player.serverLevel();
    }

    String motion() {
        if (mode == null || selecting) return "";
        return switch (mode) {
            case CARRY, MOVE -> "blocks";
            case LEVEL -> "stone";
            case PUSH, CRUSH, QUAKE -> "";
            default -> state.moves.hanging() ? "hang_build" : "build";
        };
    }
    boolean busy() { return mode != null; }
    boolean transferring() { return transferring; }
    void preview() {
        if (state.now() % 8 != 0 || player.connection == null || player.isRemoved() || selecting || !allowed()) return;
        if (mode == Mode.CARRY) {
            BlockHitResult hit = pick();
            if (hit == null || hit.getDirection() != Direction.UP || sources.isEmpty()) return;
            BlockPos anchor = hit.getBlockPos().above();
            int stride = Math.max(1, (sources.size() + 7) / 8);
            for (int index = 0; index < sources.size(); index += stride) {
                marker(anchor.offset(sources.get(index).subtract(origin)), true);
            }
        } else if (mode == Mode.BUILD || mode == Mode.LEVEL) {
            for (int index : new int[]{0, width - 1, width * (depth - 1), width * depth - 1}) {
                marker(cell(index), false);
            }
        }
    }

    private void marker(BlockPos point, boolean transfer) {
        if (!world.hasChunkAt(point) || !world.getWorldBorder().isWithinBounds(point)
                || world.isOutsideBuildHeight(point) || !world.mayInteract(player, point)) return;
        boolean valid = accessible(point) && (!transfer || world.isEmptyBlock(point));
        world.sendParticles(player, valid ? net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER
                : net.minecraft.core.particles.ParticleTypes.SMOKE, false, point.getX() + 0.5,
                point.getY() + (transfer ? 0.4 : 1.15), point.getZ() + 0.5, 1, 0, 0, 0, 0);
    }

    String hint() {
        if (selecting) return "选区预检 " + sources.size() + "/" + limit + " · 掌握取消";
        if (mode == Mode.CARRY) return "搬运 " + sources.size() + " · 瞄准地面掌握放下 / 潜行掌握取消";
        if (busy()) return "施工 " + completed + "/" + limit + " · " + Physique.reach(limits(rank).radius) + " 格 · 掌握取消";
        int skill = state.workshop.proficiency(6);
        if (skill == 0) return "";
        if (buildable(player.getMainHandItem())) return "掌握铺设 ≤" + limits(skill).batch + " · 每格用 1 块";
        if (levelingIntent()) return "掌握整地 " + limits(skill).width + "×" + limits(skill).depth;
        return player.isShiftKeyDown() && state.freeHand() ? "潜行掌握·搬运 ≤" + limits(skill).carry : "";
    }

    private boolean buildable(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && SOLIDS.contains(item.getBlock())
                && item.getBlock().asItem() == item && Workshop.same(stack, new ItemStack(item));
    }
    boolean levelingIntent() {
        return player.isShiftKeyDown() && player.getOffhandItem().isEmpty() && tool(player.getMainHandItem())
                && player.getXRot() > 0 && state.workshop.proficiency(6) > 0;
    }
    private boolean tool(ItemStack stack) { return stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.PICKAXES); }
    private boolean allowed() {
        return player.serverLevel() == world && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && !player.isCreative() && player.mayBuild() && !player.isPassenger() && !player.getAbilities().flying;
    }
    private boolean loaded(BlockPos pos) {
        return !world.isOutsideBuildHeight(pos) && world.getWorldBorder().isWithinBounds(pos)
                && world.hasChunksAt(pos.offset(-1, -1, -1), pos.offset(1, 1, 1));
    }
    private boolean accessible(BlockPos pos) {
        return loaded(pos) && player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= Physique.reachSquared(limits(rank).radius)
                && world.mayInteract(player, pos) && player.mayUseItemAt(pos, Direction.UP, player.getMainHandItem());
    }
    private boolean visible(BlockPos pos) {
        Vec3 eye = player.getEyePosition();
        BlockPos head = BlockPos.containing(eye);
        if (!world.hasChunksAt(new BlockPos(Math.min(head.getX(), pos.getX()), pos.getY(), Math.min(head.getZ(), pos.getZ())),
                new BlockPos(Math.max(head.getX(), pos.getX()), pos.getY(), Math.max(head.getZ(), pos.getZ())))) return false;
        var hit = world.clip(new ClipContext(eye, Vec3.atBottomCenterOf(pos).add(0, 0.99, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }
    private BlockHitResult pick() {
        BlockHitResult hit = targetBlock();
        return hit != null && accessible(hit.getBlockPos()) ? hit : null;
    }
    private BlockHitResult targetBlock() {
        Vec3 eye = player.getEyePosition();
        double reach = Physique.cast(rank == 6 && state.form() == 6 ? 49 : 4);
        for (int step = 1; step <= Math.ceil(reach); step++) {
            if (!loaded(BlockPos.containing(eye.add(player.getLookAngle().scale(Math.min(step, reach)))))) { reach = step - 1; break; }
        }
        if (reach <= 0) return null;
        var hit = world.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(reach)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }
    private boolean reject(String reason) { state.message(reason); return true; }
    boolean begin(boolean press) {
        if (busy() || state.workshop.busy()) return true;
        rank = state.workshop.proficiency(6);
        if (rank == 0 || press && (!state.has(6, 4) || !state.moves.anchored() || state.remaining("Press") > 0)) return false;
        held = player.getMainHandItem().copy();
        boolean build = !press && buildable(held) && !player.isShiftKeyDown();
        boolean level = !press && tool(held) && player.isShiftKeyDown();
        if (!build && !level && !press && (!held.isEmpty() || !player.isShiftKeyDown() || !player.onGround())) return false;
        BlockHitResult hit = pick();
        if (hit == null) return press || build || level ? reject("未选中可操作方块或距离过远") : false;
        if (!allowed()) return reject("仅允许有建造权限的生存玩家施工");
        origin = hit.getBlockPos();
        source = world.getBlockState(origin);
        forward = player.getDirection();
        across = forward.getClockWise();
        slot = player.getInventory().selected;
        start = player.position();
        expire = state.now() + 400;
        completed = cursor = supplyIndex = 0;
        sources.clear();
        supply.clear();
        materials.clear();
        earnedMove = false;
        paid = 0;
        Limits spec = limits(rank);
        if (build || level) {
            if (!SOLIDS.contains(source.getBlock()) || hit.getDirection() != Direction.UP) return reject("请瞄准普通实心地面顶面");
            if (level && !player.hasCorrectToolForDrops(source)) return reject("工具等级不足");
            width = build ? (int)Math.ceil(Math.sqrt(spec.batch)) : spec.width;
            depth = build ? width : spec.depth;
            limit = build ? spec.batch : width * depth;
            if (build) {
                plan.clear();
                for (int index = 0; index < width * depth; index++) plan.add(cell(index));
                plan.sort(java.util.Comparator.comparingDouble(pos -> -player.distanceToSqr(Vec3.atCenterOf(pos))));
                int total = held.getCount();
                for (int index = 0; index < player.getInventory().items.size() && total < limit; index++) {
                    ItemStack stack = player.getInventory().getItem(index);
                    if (index != slot && Workshop.same(stack, held)) { supply.add(index); total += stack.getCount(); }
                }
                limit = Math.min(total, limit);
                materials.put(slot, held.copy());
                for (int index : supply) materials.put(index, player.getInventory().getItem(index).copy());
            }
            mode = build ? Mode.BUILD : Mode.LEVEL;
        } else {
            if (!movable(origin) || press && source.hasBlockEntity()) return reject("不可搬运：仅普通建材或四级空白骷髅头");
            limit = press ? (rank == 4 ? 40 : 60) : spec.carry;
            sources.add(origin);
            destination = press ? origin.relative(forward) : null;
            mode = press ? Mode.PUSH : Mode.CARRY;
            scanLane = scanColumns = 0;
            scanStep = 1;
            selecting = true;
            scanSelection(7);
        }
        state.cool("Grip", 8);
        state.message(hint());
        return true;
    }
    private void scanSelection(int budget) {
        int half = mode == Mode.PUSH ? limit : (int)Math.ceil(Math.sqrt(limit)) / 2;
        while (sources.size() < limit) {
            if (scanLane == 2 && scanColumns == 0) scanColumns = sources.size();
            if (scanLane >= 2 && (mode == Mode.PUSH || scanLane - 2 >= scanColumns)) break;
            int length = scanLane < 2 ? half : (limit + scanColumns - 1) / scanColumns;
            if (scanStep <= length) {
                if (budget-- == 0) return;
                BlockPos first = scanLane < 2 ? origin : sources.get(scanLane - 2);
                Direction direction = scanLane == 0 ? across : scanLane == 1 ? across.getOpposite() : forward;
                BlockPos candidate = first.relative(direction, scanStep++);
                if (movable(candidate)) { sources.add(candidate); continue; }
            }
            scanLane++;
            scanStep = 1;
        }
        selecting = false;
        limit = sources.size();
    }
    private boolean safeRemoval(BlockPos pos) {
        for (Direction side : Direction.values()) {
            if (side == Direction.UP) continue;
            BlockPos neighbor = pos.relative(side);
            if (!world.hasChunkAt(neighbor) || !world.getWorldBorder().isWithinBounds(neighbor) || world.isOutsideBuildHeight(neighbor)) return false;
            BlockState block = world.getBlockState(neighbor);
            if (!block.getFluidState().isEmpty() || block.hasBlockEntity()) return false;
            if (!block.isAir() && !SOLIDS.contains(block.getBlock()) && !block.is(Blocks.OBSIDIAN)
                    && !block.isFaceSturdy(world, neighbor, side.getOpposite())) return false;
        }
        return true;
    }
    private boolean movable(BlockPos pos) {
        if (!accessible(pos) || world.getBlockState(pos) != source || !world.isEmptyBlock(pos.above()) || !safeRemoval(pos) || !visible(pos)) return false;
        if (SOLIDS.contains(source.getBlock()) || rank == 6 && source.is(Blocks.OBSIDIAN)) return !source.hasBlockEntity();
        if (rank < 4 || !source.is(Blocks.SKELETON_SKULL)) return false;
        return blankSkull(pos);
    }
    private boolean blankSkull(BlockPos pos) {
        var entity = world.getBlockEntity(pos);
        if (entity == null) return false;
        CompoundTag tag = entity.saveWithFullMetadata(world.registryAccess());
        return Set.of("id", "x", "y", "z").containsAll(tag.getAllKeys());
    }
    void crush(boolean quake) {
        if (!state.has(2, 2) || !state.freeHand() && !state.crushPick() || busy()) return;
        if (!allowed()) { state.message("请在生存模式下落地，确认有建造权限"); return; }
        rank = state.level();
        BlockHitResult hit = targetBlock();
        if (hit == null) { state.message("请瞄准近处的石材或矿石"); return; }
        origin = hit.getBlockPos();
        source = world.getBlockState(origin);
        if (replacement() == null) {
            state.message(source.is(Blocks.IRON_ORE) ? "粉碎铁矿石需要培根 Lv.3" : source.is(Blocks.GOLD_ORE)
                    ? "粉碎金矿石需要培根 Lv.4" : "这种材料无法粉碎，请尝试石头、圆石、砂岩或深板岩");
            return;
        }
        String failure = crushFailure(origin, quake);
        if (failure != null) { state.message(failure); return; }
        if (quake && (!player.onGround() || !player.isShiftKeyDown() || player.getDeltaMovement().horizontalDistance() > 0.1)) {
            state.message("震荡需要原地潜行"); return;
        }
        int baseRadius = quake ? rank == 6 ? 10 : 4 : 0;
        int radius = Physique.reach(baseRadius);
        if (quake) origin = new BlockPos(player.getBlockX(), origin.getY(), player.getBlockZ());
        width = depth = 2 * radius + 1;
        int originalWidth = 2 * baseRadius + 1;
        limit = originalWidth * originalWidth;
        mode = quake ? Mode.QUAKE : Mode.CRUSH;
        forward = player.getDirection();
        across = forward.getClockWise();
        slot = player.getInventory().selected;
        held = player.getMainHandItem().copy();
        offhand = player.getOffhandItem().copy();
        start = player.position();
        expire = state.now() + 100;
        cursor = completed = 0;
        paid = 0;
    }
    private Block replacement() {
        if (source.is(Blocks.STONE) || source.is(Blocks.COBBLESTONE)) return Blocks.GRAVEL;
        if (source.is(Blocks.SANDSTONE)) return Blocks.SAND;
        if (source.is(Blocks.DEEPSLATE)) return Blocks.COBBLESTONE;
        if (rank >= 3 && source.is(Blocks.IRON_ORE)) return Blocks.COAL_ORE;
        if (rank >= 4 && source.is(Blocks.GOLD_ORE)) return Blocks.IRON_ORE;
        return null;
    }
    private ItemStack crushTool() {
        if (player.getMainHandItem().is(ItemTags.PICKAXES)) return player.getMainHandItem();
        return player.getOffhandItem().is(ItemTags.PICKAXES) ? player.getOffhandItem() : ItemStack.EMPTY;
    }
    private String crushFailure(BlockPos pos, boolean quake) {
        if (!accessible(pos)) return "该位置超出范围或禁止建造";
        if (world.getBlockState(pos) != source || !visible(pos)) return "请瞄准可见的同种方块";
        String key = world.dimension().location() + ":" + pos.asLong();
        if (modified(world, pos) || state.insight.data.getCompound("Placed").contains(key)) return "放置过或已处理的位置不能粉碎";
        if (!world.isEmptyBlock(pos.above()) && (quake || !SOLIDS.contains(world.getBlockState(pos.above()).getBlock())))
            return quake ? "震荡需要上方空旷的地面" : "目标上方有障碍，请换一处岩面";
        if (!world.getBlockState(pos.below()).isFaceSturdy(world, pos.below(), Direction.UP)) return "目标下方需要坚实支撑";
        if (!safeRemoval(pos)) return "请避开液体、容器和不稳固的相邻方块";
        ItemStack tool = crushTool();
        if (!tool.isEmpty() && !tool.isCorrectToolForDrops(source)) return "所持镐等级不足，可收起镐徒手粉碎";
        if (tool.isDamageableItem() && tool.getDamageValue() >= tool.getMaxDamage() - 1) return "镐耐久不足，请收起或更换";
        return null;
    }
    private boolean canCrush(BlockPos pos) {
        return crushing() && materialsReady() && crushFailure(pos, mode == Mode.QUAKE) == null;
    }
    private boolean fracture(BlockPos pos) {
        int radius = width / 2;
        if (pos.distSqr(origin) > radius * radius || !canCrush(pos) || !affordable()) return false;
        transferring = true;
        try {
            var event = new BlockEvent.BreakEvent(world, pos, source, player);
            if (NeoForge.EVENT_BUS.post(event).isCanceled() || !canCrush(pos)) return false;
            var snapshot = BlockSnapshot.create(world.dimension(), world, pos);
            BlockState lower = replacement().defaultBlockState();
            if (!world.setBlock(pos, lower, 18)) return false;
            boolean committed = false;
            try {
                committed = !EventHooks.onBlockPlace(player, snapshot, Direction.UP) && world.getBlockState(pos) == lower
                        && crushing() && allowed() && materialsReady() && accessible(pos) && safeRemoval(pos) && affordable()
                        && world.getBlockState(pos.below()).isFaceSturdy(world, pos.below(), Direction.UP);
            } finally {
                if (!committed && world.getBlockState(pos) == lower) snapshot.restore();
            }
            if (!committed) return false;
            mark(world, pos);
            ItemStack tool = crushTool();
            if (tool.isDamageableItem()) {
                tool.setDamageValue(tool.getDamageValue() + 1);
                if (tool == player.getMainHandItem()) held = tool.copy();
                else offhand = tool.copy();
            }
            world.updateNeighborsAt(pos, source.getBlock());
            BenchRecipe.deliver(player, new ItemStack(source.getBlock()), 1);
            if (held.isEmpty() && player.getMainHandItem().is(source.getBlock().asItem())) {
                int free = player.getInventory().getFreeSlot();
                if (free >= 0) player.getInventory().setItem(free, player.getInventory().removeItemNoUpdate(slot));
            }
            state.insight.earn(2, 1, source.is(Blocks.IRON_ORE) || source.is(Blocks.GOLD_ORE) ? 4 : 1);
            charge();
            return true;
        } finally { transferring = false; }
    }
    private boolean crushing() { return mode == Mode.QUAKE || mode == Mode.CRUSH; }
    void grip() {
        if (mode != Mode.CARRY || player.isShiftKeyDown()) { cancel(true); return; }
        if (selecting) { state.message("选区预检中，请稍后放下"); return; }
        BlockHitResult hit = pick();
        if (hit == null || hit.getDirection() != Direction.UP || !allowed()) { reject("请对准可见地面顶面"); return; }
        destination = hit.getBlockPos().above();
        Set<BlockPos> occupied = Set.copyOf(sources);
        if (sources.stream().anyMatch(pos -> occupied.contains(destination.offset(pos.subtract(origin))))) {
            reject("目标不能与原选区重叠"); return;
        }
        sources.sort(java.util.Comparator.comparingDouble(pos -> -player.distanceToSqr(Vec3.atCenterOf(destination.offset(pos.subtract(origin))))));
        mode = Mode.MOVE;
        start = player.position();
    }
    void cancel(boolean voluntary) {
        if (!busy()) return;
        mode = null;
        selecting = false;
        materials.clear();
        sources.clear();
        supply.clear();
        if (voluntary) state.cancel();
        else state.heart(paid, completed > 0);
        state.message("施工结束：" + completed + "/" + limit + (completed == 0 ? "，未变更" : ""));
    }
    private BlockPos cell(int index) {
        return origin.relative(across, index % width - width / 2).relative(forward, depth / 2 - index / width);
    }
    private boolean materialsReady() {
        if (crushing() && !ItemStack.matches(offhand, player.getOffhandItem())) return false;
        if (mode == Mode.BUILD) {
            for (var entry : materials.entrySet()) {
                if (!ItemStack.matches(entry.getValue(), player.getInventory().getItem(entry.getKey()))) return false;
            }
            ItemStack current = player.getMainHandItem();
            if (!current.isEmpty() && !Workshop.same(current, held)) return false;
            int available = current.getCount();
            for (int index = supplyIndex; index < supply.size(); index++) {
                ItemStack stack = player.getInventory().getItem(supply.get(index));
                if (!Workshop.same(stack, held)) return false;
                available += stack.getCount();
            }
            return available >= limit - completed;
        }
        return ItemStack.matches(held, player.getMainHandItem());
    }
    void tick() {
        if (!busy() || transferring) return;
        if (mode == Mode.BUILD && completed == 0 && (!accessible(origin) || world.getBlockState(origin) != source
                || !world.isEmptyBlock(origin.above()))) { cancel(false); state.message("施工起点发生变化"); return; }
        if (!allowed() || state.now() >= expire || state.workshop.proficiency(crushing() ? 2 : 6) < rank || player.getInventory().selected != slot
                || mode != Mode.CARRY && start.distanceToSqr(player.position()) > 1 || mode == Mode.PUSH && !state.moves.anchored()
                || !materialsReady()) { cancel(false); return; }
        if (selecting) {
            if (!movable(origin) || start.distanceToSqr(player.position()) > 1) { cancel(false); return; }
            scanSelection(23);
            if (!selecting) state.message(hint());
            return;
        }
        if (mode == Mode.CARRY) {
            if (!movable(origin) || state.upkeep(0.01 * (1 - 0.05 * (state.insight.extra(0) + state.insight.extra(5)))) < 0) cancel(false);
            return;
        }
        int size = mode == Mode.BUILD || mode == Mode.LEVEL || crushing() ? width * depth : limit;
        int before = completed;
        for (int checked = 0; checked < 32 && completed - before < 8 && cursor < size && completed < limit; checked++) {
            int index = cursor++;
            if (crushing()) {
                if (!fracture(cell(index))) continue;
            } else if (mode == Mode.BUILD || mode == Mode.LEVEL) {
                BlockPos pos = mode == Mode.BUILD ? plan.get(index) : cell(index);
                if (!accessible(pos) || world.getBlockState(pos) != source) continue;
                if (mode == Mode.BUILD ? !place(pos) : !excavate(pos)) continue;
            } else {
                BlockPos from = sources.get(index);
                if (!transfer(from, destination.offset(from.subtract(origin)))) { cancel(false); return; }
            }
            completed++;
        }
        if (completed >= limit || cursor >= size) cancel(false);
    }
    private double cost() {
        if (crushing()) return completed != 0 ? 0 : mode == Mode.QUAKE ? 2.4 : 1.4;
        return mode == Mode.PUSH ? completed == 0 ? 2 : 0 : (completed == 0 ? 0.2 : 0) + (mode == Mode.MOVE ? 0.05 : 0.02);
    }
    private boolean affordable() {
        double price = cost() * (state.form() == 6 && mode != Mode.PUSH ? 0.75 : state.form() == 4 ? 1.2 : 1);
        if (price > 0 && !(completed == 0 ? state.afford(price) : state.canMaintain(price))) { cursor = Integer.MAX_VALUE; state.message("施工体力不足"); return false; }
        return true;
    }
    private void charge() {
        double price = cost() * (state.form() == 6 && mode != Mode.PUSH ? 0.75 : state.form() == 4 ? 1.2 : 1);
        if (price > 0) paid += Math.max(0, completed == 0 ? state.spend(price) : state.upkeep(price));
        if (completed == 0) state.solo.once(switch (mode) {
            case PUSH -> "pressure";
            case QUAKE -> "quake";
            case CRUSH -> "crush";
            default -> motion();
        }, 10);
        if (completed == 0) {
            if (crushing()) {
                boolean quake = mode == Mode.QUAKE;
                state.cool(quake ? "Quake" : "Charge", quake ? 80 : 40);
                state.sound(quake ? "bacon_quake" : "bacon_punch");
            }
            if (mode == Mode.PUSH) { state.cool("Press", 60); state.sound("gosaku_press"); }
            state.moves.beat("construction");
        }
    }
    private boolean vacant(BlockPos target, BlockState block) {
        return accessible(target) && accessible(target.below()) && world.isEmptyBlock(target) && visible(target)
                && SOLIDS.contains(world.getBlockState(target.below()).getBlock()) && block.canSurvive(world, target)
                && world.getEntities(player, new AABB(target)).isEmpty() && !player.getBoundingBox().intersects(new AABB(target));
    }
    private boolean place(BlockPos floor) {
        if (!vacant(floor.above(), ((BlockItem)held.getItem()).getBlock().defaultBlockState())) return false;
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty() && supplyIndex < supply.size()) {
            int next = supply.get(supplyIndex++);
            stack = player.getInventory().getItem(next);
            if (!Workshop.same(stack, held)) { cursor = Integer.MAX_VALUE; return false; }
            player.getInventory().setItem(slot, stack);
            player.getInventory().setItem(next, ItemStack.EMPTY);
            materials.remove(next);
            materials.put(slot, stack.copy());
        }
        if (!Workshop.same(stack, held) || !affordable()) { cursor = Integer.MAX_VALUE; return false; }
        BlockHitResult hit = new BlockHitResult(Vec3.atBottomCenterOf(floor.above()), Direction.UP, floor, false);
        int before = stack.getCount();
        player.gameMode.useItemOn(player, world, stack, InteractionHand.MAIN_HAND, hit);
        if (stack.getCount() != before - 1 || !ItemStack.matches(stack, player.getMainHandItem())) { cursor = Integer.MAX_VALUE; return false; }
        materials.put(slot, stack.copy());
        if (!world.getBlockState(floor.above()).is(((BlockItem)held.getItem()).getBlock())) return false;
        charge();
        return true;
    }
    private boolean excavate(BlockPos pos) {
        if (!world.isEmptyBlock(pos.above()) || !safeRemoval(pos) || !visible(pos) || !player.hasCorrectToolForDrops(source)
                || !tool(player.getMainHandItem()) || !affordable() || !player.gameMode.destroyBlock(pos)) return false;
        held = player.getMainHandItem().copy();
        charge();
        return true;
    }
    private boolean transfer(BlockPos from, BlockPos to) {
        if (!movable(from)) { state.message("原位改变、超距或不可见"); return false; }
        if (!vacant(to, source)) { state.message("目标被占用、不可见、无支撑或无权限"); return false; }
        if (!affordable()) return false;
        transferring = true;
        try {
            var event = new BlockEvent.BreakEvent(world, from, source, player);
            if (NeoForge.EVENT_BUS.post(event).isCanceled() || !movable(from) || !vacant(to, source)) return false;
            var snapshot = BlockSnapshot.create(world.dimension(), world, to);
            if (!world.setBlock(to, source, 18)) return false;
            boolean committed = false;
            try {
                if (EventHooks.onBlockPlace(player, snapshot, Direction.UP) || world.getBlockState(to) != source
                        || mode != Mode.PUSH && mode != Mode.MOVE || !allowed() || !materialsReady() || !accessible(from) || !accessible(to) || !accessible(to.below())
                        || world.getBlockState(from) != source || !world.isEmptyBlock(from.above()) || !safeRemoval(from)
                        || !SOLIDS.contains(world.getBlockState(to.below()).getBlock()) || !source.canSurvive(world, to)
                        || !affordable() || source.hasBlockEntity() && (!blankSkull(from) || !blankSkull(to))) return false;
                committed = world.setBlock(from, Blocks.AIR.defaultBlockState(), 18);
            } finally {
                if (!committed && world.getBlockState(to) == source) snapshot.restore();
            }
            if (!committed) return false;
            boolean freshSource = mark(world, from);
            boolean freshTarget = mark(world, to);
            if (!earnedMove && freshSource && freshTarget) {
                earnedMove = true;
                state.insight.earn(6, 0, 3);
            }
            world.updateNeighborsAt(from, source.getBlock());
            source.updateNeighbourShapes(world, to, 3);
            Blocks.AIR.defaultBlockState().updateNeighbourShapes(world, from, 3);
            world.updateNeighborsAt(to, source.getBlock());
            charge();
            return true;
        } finally { transferring = false; }
    }
}
