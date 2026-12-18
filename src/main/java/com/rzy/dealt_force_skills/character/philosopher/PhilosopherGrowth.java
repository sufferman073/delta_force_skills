package com.rzy.dealt_force_skills.character.philosopher;

import com.rzy.dealt_force_skills.registry.ModGameRules;
import com.rzy.dealt_force_skills.stamina.StaminaManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

final class PhilosopherGrowth {
    private static final int DAMAGE_WINDOW_TICKS = 20;
    private static final ResourceLocation FLAT = ResourceLocation.fromNamespaceAndPath("dealt_force_skills", "philosopher_base");
    private static final ResourceLocation BONUS = ResourceLocation.fromNamespaceAndPath("dealt_force_skills", "philosopher_bonus");
    private final ServerPlayer player;
    private int appliedLevel = -1;
    private final long[] damageTicks = new long[DAMAGE_WINDOW_TICKS];
    private final double[] damageByTick = new double[DAMAGE_WINDOW_TICKS];
    private double foodRemainder;

    PhilosopherGrowth(ServerPlayer player) {
        this.player = player;
        update();
    }

    void update() {
        int level = ModGameRules.effectiveExperienceLevel(player);
        if (level == appliedLevel) return;
        appliedLevel = level;
        double armorBonus = 0.5 + level * 0.05;
        apply(player.getAttribute(Attributes.MAX_HEALTH), 0, 1);
        apply(player.getAttribute(Attributes.ATTACK_DAMAGE), level, 0.5);
        apply(player.getAttribute(Attributes.ARMOR), level, armorBonus);
        apply(player.getAttribute(Attributes.ARMOR_TOUGHNESS), level, armorBonus);
    }

    static void remove(ServerPlayer player) {
        apply(player.getAttribute(Attributes.MAX_HEALTH), 0, 0);
        apply(player.getAttribute(Attributes.ATTACK_DAMAGE), 0, 0);
        apply(player.getAttribute(Attributes.ARMOR), 0, 0);
        apply(player.getAttribute(Attributes.ARMOR_TOUGHNESS), 0, 0);
        if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
    }

    private static void apply(AttributeInstance attribute, int flat, double bonus) {
        if (attribute == null) return;
        attribute.removeModifier(FLAT);
        attribute.removeModifier(BONUS);
        if (flat > 0) attribute.addTransientModifier(new AttributeModifier(FLAT, flat,
                AttributeModifier.Operation.ADD_VALUE));
        if (bonus > 0) attribute.addTransientModifier(new AttributeModifier(BONUS, bonus,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    float outgoing(float damage, double momentum) {
        return (float)(damage * (1 + momentum * 0.05) * (1 + ModGameRules.effectiveExperienceLevel(player) * 0.01));
    }

    float limit(float damage) {
        if (damage <= 0) return 0;
        long tick = player.level().getGameTime();
        double taken = 0;
        for (int index = 0; index < DAMAGE_WINDOW_TICKS; index++) {
            long age = tick - damageTicks[index];
            if (age < 0 || age >= DAMAGE_WINDOW_TICKS) damageByTick[index] = 0;
            taken += damageByTick[index];
        }
        double maximum = player.getMaxHealth();
        double remaining = Math.max(0, maximum * 0.20 - taken);
        float allowed = (float)Math.min(damage, Math.min(maximum * 0.10, remaining));
        int slot = Math.floorMod(tick, DAMAGE_WINDOW_TICKS);
        damageTicks[slot] = tick;
        damageByTick[slot] += allowed;
        return allowed;
    }

    double recover(float damage) {
        if (!(damage > 0) || !player.isAlive() || player.isSpectator()) return 0;
        double amount = damage * (0.01 + ModGameRules.effectiveExperienceLevel(player) * 0.0005);
        player.heal((float)amount);
        var food = player.getFoodData();
        foodRemainder += amount;
        int whole = (int)Math.floor(foodRemainder + 1.0e-7);
        food.setFoodLevel(Math.min(20, food.getFoodLevel() + whole));
        foodRemainder = food.getFoodLevel() == 20 ? 0 : Math.max(0, foodRemainder - whole);
        food.setSaturation(Math.min(food.getFoodLevel(), food.getSaturationLevel() + (float)amount));
        StaminaManager.recover(player, amount);
        return amount;
    }
}
