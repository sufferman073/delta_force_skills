package com.rzy.dealt_force_skills.character.philosopher;

import com.google.gson.Gson;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.ArrayList;
import java.util.List;

record BenchRecipe(int branch, int level, String kind, List<ItemStack> grid, ItemStack catalyst,
                   ItemStack result, List<ItemStack> remains, int units, List<Debit> debits) {
    private record Debit(int slot, ItemStack expected, int count) { }

    private BenchRecipe(int branch, int level, String kind, List<ItemStack> grid, ItemStack catalyst,
                        ItemStack result, List<ItemStack> remains) {
        this(branch, level, kind, grid, catalyst, result, remains, 1, List.of());
    }
    static boolean station(ItemStack stack) {
        return stack.is(Items.CRAFTING_TABLE) || stack.is(Items.FURNACE) || stack.is(Items.SMITHING_TABLE)
                || stack.is(Items.STONECUTTER) || stack.is(Items.BREWING_STAND);
    }

    private static BenchRecipe lookup(ServerPlayer player) {
        var level = player.serverLevel();
        var recipes = level.getRecipeManager();
        var access = level.registryAccess();
        ItemStack station = player.getOffhandItem().copy();
        var grid = new ArrayList<ItemStack>();
        var inventory = player.getInventory();
        if (station.is(Items.CRAFTING_TABLE) || station.is(Items.SMITHING_TABLE)) {
            boolean smith = station.is(Items.SMITHING_TABLE);
            for (int slot = 0; slot < (smith ? 3 : 9); slot++) grid.add(inventory.getItem(slot).copyWithCount(1));
            if (smith) {
                var input = new SimpleContainer(grid.get(0).copy(), grid.get(1).copy(), grid.get(2).copy());
                var recipe = recipes.getRecipeFor(RecipeType.SMITHING, input, level).orElse(null);
                if (recipe == null) return null;
                return new BenchRecipe(2, 4, "锻造", grid, station, recipe.assemble(input, access), recipe.getRemainingItems(input));
            }
            var input = new TransientCraftingContainer(player.inventoryMenu, 3, 3);
            for (int slot = 0; slot < 9; slot++) input.setItem(slot, grid.get(slot).copy());
            var recipe = recipes.getRecipeFor(RecipeType.CRAFTING, input, level).orElse(null);
            if (recipe == null) return null;
            return new BenchRecipe(2, 5, "混合", grid, station, recipe.assemble(input, access), recipe.getRemainingItems(input));
        }
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) return null;
        grid.add(held.copyWithCount(1));
        if (station.is(Items.FURNACE)) {
            var input = new SimpleContainer(held.copyWithCount(1));
            var recipe = recipes.getRecipeFor(RecipeType.SMELTING, input, level).orElse(null);
            if (recipe == null || held.isDamageableItem()) return null;
            return new BenchRecipe(2, 5, "煅烧", grid, station, recipe.assemble(input, access), recipe.getRemainingItems(input));
        }
        if (station.is(Items.BREWING_STAND)) {
            if (!held.is(Items.POTION) && !held.is(Items.SPLASH_POTION) && !held.is(Items.LINGERING_POTION)) return null;
            ItemStack reagent = inventory.getItem((inventory.selected + 1) % 9);
            if (reagent.isEmpty()) return null;
            grid.add(reagent.copyWithCount(1));
            if (!net.minecraft.world.item.alchemy.PotionBrewing.hasMix(held, reagent)) return null;
            var potion = net.minecraft.world.item.alchemy.PotionBrewing.mix(reagent, held.copyWithCount(1));
            var bottle = reagent.is(Items.DRAGON_BREATH) ? new ItemStack(Items.GLASS_BOTTLE) : ItemStack.EMPTY;
            return new BenchRecipe(7, 2, "调理", grid, station, potion, List.of(ItemStack.EMPTY, bottle));
        }
        if (!station.is(Items.STONECUTTER) || !Workshop.same(held, new ItemStack(held.getItem()))) return null;
        var name = BuiltInRegistries.ITEM.getKey(held.getItem());
        var path = industrialPath(name);
        var resource = level.getServer().getResourceManager().getResource(path);
        if (resource.isEmpty()) return null;
        try (var reader = resource.get().openAsReader()) {
            var json = new Gson().fromJson(reader, com.google.gson.JsonObject.class);
            String operation = json.get("operation").getAsString();
            boolean press = operation.equals("press");
            if (!press && !operation.equals("dismantle")) return null;
            var output = BuiltInRegistries.ITEM.getOptional(new ResourceLocation(json.get("result").getAsString())).orElse(null);
            int count = json.get("count").getAsInt();
            int required = json.get("input_count").getAsInt();
            if (output == null || held.is(output) || output == Items.AIR || required < 1 || required > 128
                    || count < 1 || count > output.getMaxStackSize()) return null;
            if (cyclicIndustrial(player, name, BuiltInRegistries.ITEM.getKey(output))) return null;
            grid.set(0, held.copyWithCount(required));
            return new BenchRecipe(press ? 2 : 7, 4, press ? "锻压" : "拆解", grid, station, new ItemStack(output, count), List.of());
        } catch (java.io.IOException | RuntimeException invalid) {
            com.mojang.logging.LogUtils.getLogger().warn("Invalid philosopher recipe {}", path, invalid);
            return null;
        }
    }

    private static ResourceLocation industrialPath(ResourceLocation name) {
        return new ResourceLocation("dealt_force_skills", "philosopher/industrial/" + name.getNamespace() + "/" + name.getPath() + ".json");
    }

    private static boolean cyclicIndustrial(ServerPlayer player, ResourceLocation origin, ResourceLocation next) throws java.io.IOException {
        var visited = new java.util.HashSet<ResourceLocation>();
        visited.add(origin);
        var manager = player.serverLevel().getServer().getResourceManager();
        while (visited.add(next) && visited.size() <= 16) {
            var resource = manager.getResource(industrialPath(next));
            if (resource.isEmpty()) return false;
            try (var reader = resource.get().openAsReader()) {
                var json = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
                next = new ResourceLocation(json.get("result").getAsString());
                if (!BuiltInRegistries.ITEM.containsKey(next)) return false;
            }
        }
        return true;
    }

    static BenchRecipe resolve(ServerPlayer player, int capacity, int silver, boolean bulkSalvage) {
        BenchRecipe recipe = lookup(player);
        if (recipe == null || recipe.result.isEmpty() || recipe.result.getCount() > recipe.result.getMaxStackSize()) return null;
        if (recipe.branch == 7) capacity = recipe.kind.equals("拆解") && !bulkSalvage ? 1 : Math.min(32, 1 << silver);
        var inventory = player.getInventory();
        int slots = inventory.items.size();
        boolean absolute = recipe.catalyst.is(Items.CRAFTING_TABLE) || recipe.catalyst.is(Items.SMITHING_TABLE);
        int[] used = new int[slots];
        boolean[] layout = new boolean[slots];
        int units = 0;
        for (; units < capacity; units++) {
            int[] next = used.clone();
            for (int index = 0; index < recipe.grid.size(); index++) {
                int primary = absolute ? index : (inventory.selected + index) % 9;
                layout[primary] = true;
                ItemStack need = recipe.grid.get(index);
                if (need.isEmpty()) continue;
                int missing = need.getCount();
                for (int attempt = -1; attempt < slots && missing > 0; attempt++) {
                    int slot = attempt < 0 ? primary : attempt;
                    if (attempt >= 0 && (slot == primary || absolute && slot < recipe.grid.size() && units == 0)) continue;
                    ItemStack stack = inventory.getItem(slot);
                    if (!Workshop.same(stack, need)) continue;
                    int take = Math.min(missing, stack.getCount() - next[slot]);
                    next[slot] += take;
                    missing -= take;
                }
                if (missing > 0) { next = null; break; }
            }
            if (next == null) break;
            used = next;
        }
        if (units == 0) return null;
        var debits = new ArrayList<Debit>();
        for (int slot = 0; slot < slots; slot++) {
            if (layout[slot] || used[slot] > 0) debits.add(new Debit(slot, inventory.getItem(slot).copy(), used[slot]));
        }
        return new BenchRecipe(recipe.branch, recipe.level, recipe.kind, recipe.grid, recipe.catalyst,
                recipe.result, recipe.remains, units, List.copyOf(debits));
    }

    boolean reserved(ServerPlayer player) {
        if (!ItemStack.matches(catalyst, player.getOffhandItem())) return false;
        for (Debit debit : debits) {
            if (!ItemStack.matches(player.getInventory().getItem(debit.slot), debit.expected)) return false;
        }
        return true;
    }

    private boolean matches(List<ItemStack> left, List<ItemStack> right) {
        if (left.size() != right.size()) return false;
        for (int index = 0; index < left.size(); index++) if (!ItemStack.matches(left.get(index), right.get(index))) return false;
        return true;
    }
    boolean valid(ServerPlayer player) {
        BenchRecipe next = lookup(player);
        return next != null && reserved(player) && kind.equals(next.kind) && branch == next.branch && ItemStack.matches(catalyst, next.catalyst)
                && ItemStack.matches(result, next.result) && matches(grid, next.grid) && matches(remains, next.remains);
    }
    private boolean refundAllowed() {
        if (!Workshop.same(result, new ItemStack(result.getItem())) || result.getMaxStackSize() <= 1
                || grid.stream().anyMatch(input -> !input.isEmpty() && !Workshop.same(input, new ItemStack(input.getItem())))) return false;
        return kind.equals("混合") && (result.is(Items.BREAD) || result.is(Items.COOKIE) || result.is(Items.CAKE)
                || result.is(Items.PUMPKIN_PIE) || result.is(Items.PAPER) || result.is(Items.BOOK)
                || result.is(Items.TORCH) || result.is(Items.LANTERN) || result.is(Items.LADDER));
    }

    private boolean bonusAllowed() {
        if (result.isEmpty() || result.getMaxStackSize() <= 1 || !Workshop.same(result, new ItemStack(result.getItem()))) return false;
        if (grid.isEmpty() || !Workshop.same(grid.get(0), new ItemStack(grid.get(0).getItem()))
                || remains.stream().anyMatch(item -> !item.isEmpty()) || result.getCount() != 1) return false;
        if (kind.equals("锻压")) return grid.get(0).is(Items.IRON_INGOT) && grid.get(0).getCount() == 1
                && BuiltInRegistries.ITEM.getKey(result.getItem()).toString().equals("create:iron_sheet");
        if (!kind.equals("煅烧")) return false;
        ItemStack raw = grid.get(0);
        return raw.is(Items.RAW_IRON) && result.is(Items.IRON_INGOT) || raw.is(Items.RAW_GOLD) && result.is(Items.GOLD_INGOT)
                || raw.is(Items.RAW_COPPER) && result.is(Items.COPPER_INGOT) || raw.is(Items.SAND) && result.is(Items.GLASS)
                || raw.is(Items.CLAY_BALL) && result.is(Items.BRICK) || raw.is(Items.POTATO) && result.is(Items.BAKED_POTATO)
                || raw.is(Items.BEEF) && result.is(Items.COOKED_BEEF) || raw.is(Items.PORKCHOP) && result.is(Items.COOKED_PORKCHOP)
                || raw.is(Items.CHICKEN) && result.is(Items.COOKED_CHICKEN) || raw.is(Items.COD) && result.is(Items.COOKED_COD)
                || raw.is(Items.RABBIT) && result.is(Items.COOKED_RABBIT) || raw.is(Items.MUTTON) && result.is(Items.COOKED_MUTTON)
                || raw.is(Items.SALMON) && result.is(Items.COOKED_SALMON) || raw.is(Items.KELP) && result.is(Items.DRIED_KELP);
    }

    void finish(ServerPlayer player) {
        for (Debit debit : debits) if (debit.count > 0) player.getInventory().getItem(debit.slot).shrink(debit.count);
        player.getInventory().setChanged();
        for (ItemStack rest : remains) if (!rest.isEmpty()) deliver(player, rest, units * rest.getCount());
        int count = result.getCount() * units;
        if (bonusAllowed()) {
            for (int unit = 0; unit < units; unit++) if (player.getRandom().nextBoolean()) count += kind.equals("煅烧") ? 4 : 1;
        }
        if (refundAllowed()) {
            var refundable = new ArrayList<ItemStack>();
            for (int index = 0; index < grid.size(); index++) {
                ItemStack input = grid.get(index);
                if (!input.isEmpty() && index < remains.size() && remains.get(index).isEmpty() && input.getMaxStackSize() > 1
                        && Workshop.same(input, new ItemStack(input.getItem())) && !input.is(result.getItem())) refundable.add(input);
            }
            int wins = 0;
            for (int unit = 0; unit < units; unit++) if (player.getRandom().nextBoolean()) wins++;
            for (int index = 0; index < refundable.size() / 2; index++) deliver(player, refundable.get(index), wins);
        }
        deliver(player, result, count);
    }
    static void deliver(ServerPlayer player, ItemStack output, int count) {
        while (count > 0) {
            int size = Math.min(output.getMaxStackSize(), count);
            ItemStack part = output.copyWithCount(size);
            player.getInventory().add(part);
            if (!part.isEmpty()) {
                var drop = player.drop(part, false);
                if (drop != null) drop.setTarget(player.getUUID());
            }
            count -= size;
        }
    }
}
