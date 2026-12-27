package com.rzy.dealt_force_skills.effect;

import com.rzy.dealt_force_skills.DealtForceSkillsMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

public class MorseFlashedEffect extends MobEffect {
    private static final String FORCED_NO_AI = DealtForceSkillsMod.MODID + ".morseFlashForcedNoAi";
    private static final String WAS_NO_AI = DealtForceSkillsMod.MODID + ".morseFlashWasNoAi";

    public MorseFlashedEffect() {
        super(MobEffectCategory.NEUTRAL, 0xFFFFFF);
    }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        suppressHostileTargeting(entity);
        return true;
    }

    public static void suppressHostileTargeting(LivingEntity entity) {
        if (entity.level().isClientSide || !(entity instanceof Mob mob)) {
            return;
        }
        MobAiControl.suspend(mob);
        mob.setTarget(null);
        mob.getNavigation().stop();
        mob.setLastHurtByMob(null);
        mob.setLastHurtByPlayer(null);
        mob.setLastHurtMob(null);
    }

    public static void restoreMobAi(LivingEntity entity) {
        if (!(entity instanceof Mob mob)) {
            return;
        }
        CompoundTag tag = mob.getPersistentData();
        boolean legacy = tag.getBoolean(FORCED_NO_AI) && !tag.getBoolean(WAS_NO_AI);
        tag.remove(FORCED_NO_AI);
        tag.remove(WAS_NO_AI);
        MobAiControl.restoreIfFree(entity, legacy);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }
}
