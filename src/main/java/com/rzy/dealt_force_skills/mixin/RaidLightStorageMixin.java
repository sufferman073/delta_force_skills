package com.rzy.dealt_force_skills.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rzy.dealt_force_skills.raid.light.RaidConstantLightEngine;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.BlockLightEngine;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelLightEngine.class)
abstract class RaidLightStorageMixin {
    @WrapOperation(method = "<init>", at = @At(value = "NEW", target = "net/minecraft/world/level/lighting/BlockLightEngine"))
    private BlockLightEngine dfs$blockStorage(LightChunkGetter chunks, Operation<BlockLightEngine> original) {
        return (Object)this instanceof RaidConstantLightEngine ? null : original.call(chunks);
    }
}
