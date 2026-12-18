package com.rzy.dealt_force_skills.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rzy.dealt_force_skills.raid.RaidInstances;
import com.rzy.dealt_force_skills.raid.light.RaidConstantLightEngine;
import net.minecraft.server.level.*;
import net.minecraft.util.thread.ProcessorHandle;
import net.minecraft.util.thread.ProcessorMailbox;
import net.minecraft.world.level.chunk.LightChunkGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkMap.class)
abstract class RaidLightFactoryMixin {
    @WrapOperation(method = "<init>", at = @At(value = "NEW", target = "net/minecraft/server/level/ThreadedLevelLightEngine"), require = 0)
    private ThreadedLevelLightEngine dfs$createLight(LightChunkGetter chunks, ChunkMap map, boolean sky,
            ProcessorMailbox<Runnable> mailbox, ProcessorHandle<ChunkTaskPriorityQueueSorter.Message<Runnable>> sorter,
            Operation<ThreadedLevelLightEngine> original) {
        if (chunks.getLevel() instanceof ServerLevel level && level.dimension().equals(RaidInstances.DIMENSION)) {
            com.mojang.logging.LogUtils.getLogger().info("Using DFS constant light engine in {}", level.dimension().location());
            return new RaidConstantLightEngine(chunks, map, mailbox, sorter);
        }
        return original.call(chunks, map, sky, mailbox, sorter);
    }
}
