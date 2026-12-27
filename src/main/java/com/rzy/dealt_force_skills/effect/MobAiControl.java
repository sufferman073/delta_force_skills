package com.rzy.dealt_force_skills.effect;

import com.rzy.dealt_force_skills.character.ghroth.GhrothStateManager;
import com.rzy.dealt_force_skills.registry.ModEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/** Only the first control that actually turned AI off owns its restoration, even across chunk reloads. */
public final class MobAiControl {
    private static final String DISABLED = "dealt_force_skills.controlDisabledAi";

    private MobAiControl() { }

    public static void suspend(LivingEntity entity) {
        if (entity instanceof Mob mob && !mob.level().isClientSide && !mob.isNoAi()) {
            mob.getPersistentData().putBoolean(DISABLED, true);
            mob.setNoAi(true);
        }
    }

    public static void restoreIfFree(LivingEntity entity) {
        restoreIfFree(entity, false);
    }

    // Old freeze and flash saves kept separate snapshots of NoAI.
    public static void restoreIfFree(LivingEntity entity, boolean previouslyDisabledByEffect) {
        if (!(entity instanceof Mob mob) || mob.level().isClientSide) return;
        var tag = mob.getPersistentData();
        if (previouslyDisabledByEffect) tag.putBoolean(DISABLED, true);
        if (!tag.getBoolean(DISABLED)) return;
        if (mob.hasEffect(ModEffects.STUN.get()) || mob.hasEffect(ModEffects.N_TWO_FROZEN.get())
                || mob.hasEffect(ModEffects.MORSE_FLASH_BLIND.get()) || GhrothStateManager.isTimeFrozen(mob)) return;
        tag.remove(DISABLED);
        mob.setNoAi(false);
    }
}
