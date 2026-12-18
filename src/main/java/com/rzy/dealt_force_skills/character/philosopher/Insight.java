package com.rzy.dealt_force_skills.character.philosopher;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

final class Insight {
    static final String ROOT = "dealt_force_skills.philosopher";
    final ServerPlayer player;
    final CompoundTag data;
    private int bred;
    private final java.util.Set<String> resistance = new java.util.HashSet<>();

    static CompoundTag data(Player player) {
        CompoundTag root = player.getPersistentData();
        if (!root.contains(ROOT)) root.put(ROOT, new CompoundTag());
        return root.getCompound(ROOT);
    }

    Insight(ServerPlayer player) {
        this.player = player;
        data = data(player);
        bred = breedingCount();
        rankResistance();
    }

    private int breedingCount() {
        return player.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.ANIMALS_BRED));
    }

    private void rankResistance() {
        resistance.clear();
        data.getAllKeys().stream().filter(key -> key.startsWith("Adapt:") && data.getInt(key) > 0)
                .sorted(java.util.Comparator.<String>comparingInt(data::getInt).reversed().thenComparing(java.util.Comparator.naturalOrder()))
                .limit(30).forEach(resistance::add);
    }

    void adapt(String type) {
        String key = "Adapt:" + type;
        int count = Math.max(0, data.getInt(key));
        if (count < Integer.MAX_VALUE) data.putInt(key, count + 1);
        if (!resistance.contains(key)) rankResistance();
    }

    boolean eligible() {
        return Philosopher.selected(player) && player.isAlive() && !player.isRemoved() && !player.isSpectator() && !player.isCreative();
    }

    void repaired(int gain) {
        if (gain <= 0 || !eligible()) return;
        int amount = Math.max(0, data.getInt("Repaired") % 50) + gain;
        earn(7, 1, amount / 50 * 2);
        data.putInt("Repaired", amount % 50);
    }

    float incoming(String type, float amount, boolean unlimited) {
        String key = "Adapt:" + type;
        return unlimited || resistance.contains(key) ? amount * Math.max(0, 1 - data.getInt(key) * 0.02F) : amount;
    }

    int form() { return Math.max(0, Math.min(7, data.getInt("Form"))); }
    int level(int form) { return Physique.level(data.getDouble("Points" + form)); }
    boolean open(int form) { return form == 0 || data.getBoolean("Unlocked" + form); }
    int extra(int form) { return open(form) ? level(form) - 1 : 0; }
    int total() {
        int total = 8;
        for (int form = 0; form < 8; form++) total += extra(form);
        return total;
    }

    boolean discover(String category, String id, int limit) {
        if (!eligible()) return false;
        CompoundTag set = data.getCompound(category);
        if (set.contains(id) || (limit > 0 && set.size() >= limit)) return false;
        set.putBoolean(id, true);
        data.put(category, set);
        return true;
    }

    void earn(int form, double progress, double points) {
        if (form < 0 || form >= Physique.GOALS.length || !Double.isFinite(progress) || !Double.isFinite(points)
                || progress < 0 || points < 0 || !eligible()) return;
        boolean locked = !open(form);
        int previous = level(form);
        String counter = "Count" + form;
        double count = Math.min(Physique.GOALS[form], data.getDouble(counter) + progress);
        data.putDouble(counter, count);
        if (count >= Physique.GOALS[form] || form == 3 && data.getCompound("Biomes").size() >= 3
                || form == 5 && data.getCompound("Foods").size() >= 8) data.putBoolean("Unlocked" + form, true);
        if (points > 0 && previous < 5) {
            String pool = "Points" + form;
            data.putDouble(pool, Math.min(3000, data.getDouble(pool) + points));
        }
        if (total() == 40 && !data.getBoolean("United")) {
            var award = player.server.getAdvancements().get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("dealt_force_skills", "philosopher_united"));
            if (award != null) {
                player.getAdvancements().award(award, "unlock");
                data.putBoolean("United", true);
            }
        }
        if (locked && open(form)) PhilosopherAudio.play(player, form == 1 ? "van_unlock" : "unlock");
        else if (level(form) > previous) PhilosopherAudio.play(player, "enlightenment");
    }

    void travel(double distance, boolean active) {
        if (!eligible()) {
            bred = breedingCount();
            return;
        }
        boolean mobile = !player.isPassenger() && !player.getAbilities().flying && !player.isFallFlying() && !player.isSleeping();
        if (mobile && distance > 0 && distance <= 1.6) {
            double before = data.getDouble("Run");
            data.putDouble("Run", (before + distance) % 20);
            earn(4, distance, Math.floor((before + distance) / 20));
        }
        if (active && mobile) {
            int ticks = data.getInt("Active") + 1;
            data.putInt("Active", ticks % 600);
            if (ticks >= 600) earn(0, 0, 2);
        }
        if (player.tickCount % 20 != 0) return;
        int current = breedingCount();
        if (current > bred) earn(5, 0, 5.0 * (current - bred));
        bred = current;
        if (!mobile) return;
        if (player.isInWater() || player.isUnderWater() || player.isInLava() || player.isFreezing()) {
            int seconds = data.getInt("Exposure") + 1;
            data.putInt("Exposure", seconds % 10);
            earn(3, 20, seconds >= 10 ? 3 : 0);
        }
        player.level().getBiome(player.blockPosition()).unwrapKey().ifPresent(key -> {
            if (discover("Biomes", key.location().toString(), 0)) earn(3, 0, 20);
        });
    }

    void snapshot(CompoundTag tag) {
        tag.putInt("form", form());
        tag.putInt("total", total());
        tag.putInt("foods", data.getCompound("Foods").size());
        tag.putInt("biomes", data.getCompound("Biomes").size());
        for (int form = 0; form < 8; form++) {
            tag.putInt("points" + form, data.getInt("Points" + form));
            tag.putInt("count" + form, data.getInt("Count" + form));
            tag.putBoolean("open" + form, open(form));
        }
    }
}
