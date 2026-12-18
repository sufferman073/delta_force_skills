package com.rzy.dealt_force_skills.character.philosopher;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerPlayer;

final class Workshop {
    private final Philosopher state;
    private final ServerPlayer player;
    private Vec3 start;
    private ItemStack material;
    private final java.util.Map<Integer, Integer> reserved = new java.util.LinkedHashMap<>();
    private final java.util.Map<Integer, ItemStack> expected = new java.util.HashMap<>();
    private int selected, startingForm;
    private net.minecraft.server.level.ServerLevel world;
    private long finish;
    private int amount, level;
    private double paid;
    private Recipe recipe;
    private BenchRecipe bench;
    private static final int[] DURATION = {60, 50, 40, 30, 20, 15};
    private record Recipe(int form, int required, Item input, Item output, int yield) { }
    private static final Recipe[] RECIPES = {
            new Recipe(2, 1, Items.COBBLESTONE, Items.GRAVEL, 1),
            new Recipe(2, 1, Items.GRAVEL, Items.SAND, 1),
            new Recipe(2, 2, Items.BONE, Items.BONE_MEAL, 3),
            new Recipe(2, 2, Items.WHEAT, Items.WHEAT_SEEDS, 1),
            new Recipe(2, 3, Items.DEEPSLATE_IRON_ORE, Items.RAW_IRON, 1),
            new Recipe(2, 3, Items.DEEPSLATE_GOLD_ORE, Items.RAW_GOLD, 1),
            new Recipe(2, 3, Items.DEEPSLATE_COPPER_ORE, Items.RAW_COPPER, 1),
            new Recipe(2, 3, Items.DIAMOND_ORE, Items.DIAMOND, 1),
            new Recipe(2, 3, Items.DEEPSLATE_DIAMOND_ORE, Items.DIAMOND, 1),
            new Recipe(2, 3, Items.COAL_ORE, Items.COAL, 1),
            new Recipe(2, 3, Items.EMERALD_ORE, Items.EMERALD, 1),
            new Recipe(2, 3, Items.DEEPSLATE_COAL_ORE, Items.COAL, 1),
            new Recipe(2, 3, Items.DEEPSLATE_EMERALD_ORE, Items.EMERALD, 1),
            new Recipe(2, 3, Items.LAPIS_ORE, Items.LAPIS_LAZULI, 1),
            new Recipe(2, 3, Items.DEEPSLATE_LAPIS_ORE, Items.LAPIS_LAZULI, 1),
            new Recipe(2, 3, Items.REDSTONE_ORE, Items.REDSTONE, 1),
            new Recipe(2, 3, Items.DEEPSLATE_REDSTONE_ORE, Items.REDSTONE, 1),
            new Recipe(2, 3, Items.NETHER_QUARTZ_ORE, Items.QUARTZ, 1),
            new Recipe(2, 3, Items.NETHER_GOLD_ORE, Items.GOLD_NUGGET, 1),
            new Recipe(7, 1, Items.STONE_PICKAXE, Items.COBBLESTONE, 3),
            new Recipe(7, 1, Items.STONE_HOE, Items.COBBLESTONE, 2),
            new Recipe(7, 1, Items.STONE_SHOVEL, Items.COBBLESTONE, 1),
            new Recipe(7, 1, Items.TURTLE_HELMET, Items.TURTLE_SCUTE, 5),
            new Recipe(7, 3, Items.BRUSH, Items.COPPER_INGOT, 1),
            new Recipe(7, 1, Items.IRON_PICKAXE, Items.IRON_INGOT, 3),
            new Recipe(7, 1, Items.IRON_HOE, Items.IRON_INGOT, 2),
            new Recipe(7, 1, Items.IRON_SHOVEL, Items.IRON_INGOT, 1),
            new Recipe(7, 1, Items.GOLDEN_PICKAXE, Items.GOLD_INGOT, 3),
            new Recipe(7, 1, Items.GOLDEN_HOE, Items.GOLD_INGOT, 2),
            new Recipe(7, 1, Items.GOLDEN_SHOVEL, Items.GOLD_INGOT, 1),
            new Recipe(7, 1, Items.DIAMOND_PICKAXE, Items.DIAMOND, 3),
            new Recipe(7, 1, Items.DIAMOND_HOE, Items.DIAMOND, 2),
            new Recipe(7, 1, Items.DIAMOND_SHOVEL, Items.DIAMOND, 1),
            new Recipe(7, 1, Items.GOLDEN_HELMET, Items.GOLD_INGOT, 5),
            new Recipe(7, 1, Items.GOLDEN_CHESTPLATE, Items.GOLD_INGOT, 8),
            new Recipe(7, 1, Items.GOLDEN_LEGGINGS, Items.GOLD_INGOT, 7),
            new Recipe(7, 1, Items.GOLDEN_BOOTS, Items.GOLD_INGOT, 4),
            new Recipe(7, 1, Items.DIAMOND_HELMET, Items.DIAMOND, 5),
            new Recipe(7, 1, Items.DIAMOND_CHESTPLATE, Items.DIAMOND, 8),
            new Recipe(7, 1, Items.DIAMOND_LEGGINGS, Items.DIAMOND, 7),
            new Recipe(7, 1, Items.DIAMOND_BOOTS, Items.DIAMOND, 4),
            new Recipe(7, 1, Items.LEATHER_HELMET, Items.LEATHER, 5),
            new Recipe(7, 1, Items.LEATHER_CHESTPLATE, Items.LEATHER, 8),
            new Recipe(7, 1, Items.LEATHER_LEGGINGS, Items.LEATHER, 7),
            new Recipe(7, 1, Items.LEATHER_BOOTS, Items.LEATHER, 4),
            new Recipe(7, 3, Items.SHEARS, Items.IRON_INGOT, 2),
            new Recipe(7, 3, Items.FLINT_AND_STEEL, Items.IRON_INGOT, 1),
            new Recipe(2, 3, Items.IRON_ORE, Items.RAW_IRON, 1),
            new Recipe(2, 3, Items.GOLD_ORE, Items.RAW_GOLD, 1),
            new Recipe(2, 3, Items.COPPER_ORE, Items.RAW_COPPER, 1),
            new Recipe(7, 1, Items.IRON_CHESTPLATE, Items.IRON_INGOT, 8),
            new Recipe(7, 1, Items.IRON_HELMET, Items.IRON_INGOT, 5),
            new Recipe(7, 1, Items.IRON_LEGGINGS, Items.IRON_INGOT, 7),
            new Recipe(7, 1, Items.IRON_BOOTS, Items.IRON_INGOT, 4)
    };
    static java.util.List<Philosopher.Craft> catalog() {
        return java.util.Arrays.stream(RECIPES).map(recipe -> new Philosopher.Craft(recipe.form, recipe.required,
                recipe.input.getDescriptionId(), recipe.output.getDescriptionId(), recipe.yield)).toList();
    }
    Workshop(Philosopher state) { this.state = state; player = state.player; }
    String motion() {
        if (bench != null) return switch (bench.kind()) {
            case "锻造", "锻压" -> "forge";
            case "拆解" -> "salvage";
            case "调理" -> "brew";
            default -> "mix";
        };
        if (recipe == null) return "";
        if (recipe.form == 7) return material.isEmpty() ? "salvage" : "repair";
        return recipe.required == 1 ? "stone" : recipe.required == 2 ? "grind" : "ore";
    }
    boolean busy() { return recipe != null || bench != null; }
    String hint() {
        return (bench == null ? !material.isEmpty() ? "维修" : recipe.form == 7 ? "回收" : "加工" : bench.kind())
                + " ×" + amount + " · " + Math.max(0, finish - state.now()) + " 刻 · 掌握取消";
    }
    int proficiency(int branch) {
        if (branch < 1 || branch > 7 || !state.insight.open(branch)) return 0;
        if (state.form() == branch) return state.level();
        int cap = 0;
        if (state.form() == 0 && state.level() >= (branch == 3 || branch == 4 ? 3 : 2)) cap = Math.max(1, state.level() - 2);
        if ((inherited() & 1 << branch) != 0) cap = Math.max(cap, 2);
        return Math.min(state.insight.level(branch), cap);
    }
    int inherited() {
        if (state.insight.total() != 40) return 0;
        int mask = state.insight.data.getInt("Legacy" + state.form()) & 0xfe & ~(1 << state.form());
        return Integer.bitCount(mask) <= 2 ? mask : 0;
    }
    void toggle(int branch) {
        if (state.insight.total() != 40 || branch <= 0 || branch >= 8 || branch == state.form()
                || !state.insight.open(branch) || state.switching >= 0 || state.grapple.target != null) return;
        int mask = inherited() ^ 1 << branch;
        if (Integer.bitCount(mask) > 2) { state.message("传承已满，请先取消一项"); return; }
        state.insight.data.putInt("Legacy" + state.form(), mask);
    }
    void preview(net.minecraft.nbt.CompoundTag tag) {
        int bacon = proficiency(2), silver = proficiency(7);
        for (int branch = 1; branch <= 7; branch++) tag.putInt("skill" + branch, proficiency(branch));
        ItemStack held = player.getMainHandItem();
        ItemStack offhand = player.getOffhandItem();
        if (!held.isEmpty()) tag.putInt("stock", player.getInventory().items.stream()
                .filter(stack -> same(stack, held)).mapToInt(ItemStack::getCount).sum());
        if (BenchRecipe.station(offhand)) {
            BenchRecipe next = BenchRecipe.resolve(player, bacon == 6 ? 128 : 1 << bacon, silver, state.exert());
            if (next == null) { tag.putString("reason", "配方不匹配、缺料或兼容物品未注册"); return; }
            describe(tag, next.kind(), next.branch(), next.level(), next.units(), next.result(),
                    next.remains().stream().mapToInt(ItemStack::getCount).sum() * next.units());
            return;
        }
        for (Recipe entry : RECIPES) {
            if (!held.is(entry.input)) continue;
            if (entry.form == 7) {
                String invalid = equipmentError(held, offhand, entry);
                if (invalid != null) { tag.putString("reason", invalid); return; }
                if (!offhand.isEmpty()) {
                    tag.putString("reason", "消耗 1 份材料 · 修复 " + repairGain(held, silver) + " 耐久");
                    describe(tag, "维修", 7, entry.required, 1, held, 0);
                } else {
                    if (state.workshop.proficiency(6) > 0 && (held.is(net.minecraft.tags.ItemTags.SHOVELS) || held.is(net.minecraft.tags.ItemTags.PICKAXES)))
                        tag.putString("reason", "镐铲回收请平视或抬头 · 低头空副手优先整地");
                    int quantity = salvage(held, entry.yield, silver);
                    if (quantity < 1) { tag.putString("reason", "未掌握或剩余耐久不足，不能回收"); return; }
                    describe(tag, "回收", 7, entry.required, 1, new ItemStack(entry.output, quantity), 0);
                }
            } else {
                int total = player.getInventory().items.stream().filter(stack -> same(stack, held)).mapToInt(ItemStack::getCount).sum();
                describe(tag, "加工", 2, entry.required, Math.min(total, bacon == 6 ? 128 : 1 << bacon), new ItemStack(entry.output, entry.yield), 0);
            }
            return;
        }
        tag.putString("reason", "主手放材料，或副手持工位后再打开");
    }
    private void describe(net.minecraft.nbt.CompoundTag tag, String kind, int branch, int required, int units, ItemStack result, int remains) {
        int rank = proficiency(branch);
        tag.putString("recipe", Physique.FORMS[branch] + " Lv." + required + " · " + kind + " ×" + units);
        tag.putDouble("previewCost", Philosopher.cost(player, price(branch, units)));
        tag.putString("product", result.getDescriptionId());
        tag.putInt("quantity", units * result.getCount());
        tag.putInt("remains", remains);
        if (rank < required) tag.putString("reason", "技艺等级不足");
        else if (!state.afford(price(branch, units))) tag.putString("reason", "当前体力不足");
        else if (!tag.contains("reason")) tag.putString("reason", DURATION[rank - 1] + " 刻 · 额外奖励未计入");
    }
    private static String equipmentError(ItemStack held, ItemStack material, Recipe entry) {
        if (held.getCount() != 1 || !held.isDamageableItem() || held.getMaxDamage() != new ItemStack(entry.input).getMaxDamage()
                || held.getDamageValue() < 0 || held.getDamageValue() >= held.getMaxDamage()) return "无法确认装备耐久";
        if (material.isEmpty()) return null;
        if (!same(material, new ItemStack(entry.output))) return "维修材料不匹配，未拆解";
        return held.isDamaged() ? null : "装备无需修理";
    }
    private static int repairGain(ItemStack held, int rank) {
        return Math.min(held.getDamageValue(), (held.getMaxDamage() / 4) * (rank + 2) / 2);
    }
    private static int salvage(ItemStack held, int amount, int rank) {
        if (rank == 0 || held.getMaxDamage() <= 0 || held.getDamageValue() < 0) return 0;
        int percent = new int[]{40, 60, 70, 80, 90, 100}[rank - 1];
        return (int)((long)amount * percent * (held.getMaxDamage() - held.getDamageValue()) / (100L * held.getMaxDamage()));
    }
    boolean counterWindow() {
        return state.has(7, 4) && state.exert() && state.guardStart < 0 && state.counterUntil > state.now()
                && state.counter != null && state.moves.hostile(state.counter) && state.counter.level() == player.level()
                && state.remaining("Counter") == 0 && !busy() && !state.engineering.busy() && state.grapple.target == null
                && !player.isCreative() && !player.isSpectator() && player.isAlive() && state.switching < 0;
    }
    void counterDismantle() {
        if (!counterWindow() || !player.getOffhandItem().is(Items.STONECUTTER)) return;
        BenchRecipe next = BenchRecipe.resolve(player, 1, state.level(), false);
        if (next == null || !next.kind().equals("拆解") || next.branch() != 7 || next.level() > state.level()) {
            state.message("结构破击：未找到合法拆解配方");
            return;
        }
        selected = player.getInventory().selected;
        level = state.level();
        amount = next.units();
        if (!startJob(1)) return;
        bench = next;
        state.counterUntil = 0;
        state.counter = null;
        state.cool("Counter", 80);
    }
    boolean begin() {
        ItemStack held = player.getMainHandItem();
        if (!player.isShiftKeyDown() || busy() || state.engineering.busy() || state.switching >= 0 || !player.isAlive() || player.isCreative() || player.isSpectator()) return false;
        selected = player.getInventory().selected;
        if (BenchRecipe.station(player.getOffhandItem())) {
            int bacon = proficiency(2);
            BenchRecipe next = BenchRecipe.resolve(player, bacon == 6 ? 128 : 1 << bacon, proficiency(7), state.exert());
            if (next == null || next.result().isEmpty()) { state.message("配方不匹配或缺少材料"); return true; }
            level = proficiency(next.branch());
            if (level < next.level()) { state.message("需要" + Physique.FORMS[next.branch()] + " Lv." + next.level()); return true; }
            amount = next.units();
            if (!start(next.branch())) return true;
            bench = next;
            return true;
        }
        if (held.isEmpty()) return false;
        for (Recipe candidate : RECIPES) {
            if (!held.is(candidate.input)) continue;
            level = proficiency(candidate.form);
            if (level < candidate.required) { state.message("需要" + Physique.FORMS[candidate.form] + " Lv." + candidate.required); return true; }
            boolean recycle = candidate.form == 7;
            ItemStack offhand = player.getOffhandItem();
            String invalid = recycle ? equipmentError(held, offhand, candidate) : null;
            if (invalid != null) { state.message(invalid); return true; }
            material = recycle ? offhand.copy() : ItemStack.EMPTY;
            if (recycle && material.isEmpty() && salvage(held, candidate.yield, level) <= 0) {
                state.message("剩余耐久不足以回收材料"); return true;
            }
            reserved.clear();
            int limit = recycle ? 1 : level == 6 ? 128 : 1 << level;
            amount = Math.min(held.getCount(), limit);
            reserved.put(selected, amount);
            if (!recycle) {
                for (int slot = 0; slot < player.getInventory().items.size() && amount < limit; slot++) {
                    ItemStack stack = player.getInventory().getItem(slot);
                    if (slot == selected || !same(held, stack)) continue;
                    int take = Math.min(stack.getCount(), limit - amount);
                    reserved.put(slot, take);
                    amount += take;
                }
            }
            expected.clear();
            for (int slot : reserved.keySet()) expected.put(slot, player.getInventory().getItem(slot).copy());
            if (!start(candidate.form)) return true;
            recipe = candidate;
            return true;
        }
        return false;
    }
    private double price(int branch, int units) {
        return (0.2 + units * 0.05) * (state.form() == branch ? 0.8 : state.form() == 4 ? 1.2 : 1);
    }
    private boolean start(int branch) {
        return startJob(price(branch, amount));
    }
    private boolean startJob(double cost) {
        paid = state.spend(cost);
        if (paid < 0) { state.message("体力不足，未加工"); return false; }
        start = player.position();
        startingForm = state.form();
        world = player.serverLevel();
        finish = state.now() + DURATION[level - 1];
        return true;
    }
    void cancel(boolean voluntary) {
        if (!busy()) return;
        if (voluntary) state.cancel();
        else state.heart(paid, false);
        recipe = null;
        bench = null;
    }
    static boolean same(ItemStack first, ItemStack second) {
        return ItemStack.isSameItemSameComponents(first, second);
    }
    private boolean ready() {
        if (player.serverLevel() != world || player.isRemoved() || state.form() != startingForm || player.getInventory().selected != selected || start.distanceToSqr(player.position()) > 1 || !player.isAlive()
                || player.isCreative() || player.isSpectator()) return false;
        if (bench != null) return proficiency(bench.branch()) >= level && bench.reserved(player) && (state.now() < finish || bench.valid(player));
        if (proficiency(recipe.form) < level || recipe.form == 7 && !ItemStack.matches(material, player.getOffhandItem())) return false;
        for (var entry : reserved.entrySet()) {
            ItemStack stack = player.getInventory().getItem(entry.getKey());
            if (!ItemStack.matches(expected.get(entry.getKey()), stack)) return false;
        }
        return true;
    }
    void tick() {
        if (!busy()) return;
        ItemStack held = player.getMainHandItem();
        if (!ready()) { cancel(false); state.message("材料、姿态或位置变化，加工已取消"); return; }
        if (state.now() < finish) return;
        if (bench != null) {
            BenchRecipe job = bench;
            bench = null;
            job.finish(player);
            state.insight.earn(job.branch(), job.branch() == 7 ? amount : 0, job.branch() == 2 ? 2 : amount * (job.level() == 2 ? 4 : 3));
            state.moves.beat("process");
            state.heart(paid, true);
            return;
        }
        Recipe job = recipe;
        recipe = null;
        if (!material.isEmpty()) {
            int gain = repairGain(held, level);
            if (gain <= 0) { state.heart(paid, false); return; }
            player.getOffhandItem().shrink(1);
            held.setDamageValue(held.getDamageValue() - gain);
            player.getInventory().setChanged();
            state.insight.repaired(gain);
            state.moves.beat("process");
            state.heart(paid, true);
            return;
        }
        int count = job.yield * amount;
        if (job.form == 7) {
            count = salvage(held, count, level);
            if (count <= 0) { state.heart(paid, false); state.message("剩余耐久不足以回收材料"); return; }
        } else if (job.required == 3) {
            count = 0;
            for (int unit = 0; unit < amount; unit++) count += job.yield * (1 + player.getRandom().nextInt(4));
        }
        reserved.forEach((slot, quantity) -> player.getInventory().getItem(slot).shrink(quantity));
        give(job.output, count);
        if (job.form == 2) {
            Item[] choices = job.required == 2 ? new Item[]{Items.WHEAT_SEEDS, Items.BEETROOT_SEEDS, Items.MELON_SEEDS, Items.PUMPKIN_SEEDS}
                    : new Item[]{Items.IRON_NUGGET, Items.GOLD_NUGGET};
            int[] rewards = new int[choices.length];
            for (int unit = 0; unit < amount; unit++) rewards[player.getRandom().nextInt(choices.length)] +=
                    (job.required == 1 ? 2 : 1) + player.getRandom().nextInt(4);
            for (int index = 0; index < choices.length; index++) if (rewards[index] > 0) give(choices[index], rewards[index]);
        }
        state.insight.earn(job.form, job.form == 7 ? 1 : 0, job.form == 7 ? 3 : 2);
        state.moves.beat("process");
        state.heart(paid, true);
    }
    private void give(Item item, int count) {
        BenchRecipe.deliver(player, new ItemStack(item), count);
    }
}
