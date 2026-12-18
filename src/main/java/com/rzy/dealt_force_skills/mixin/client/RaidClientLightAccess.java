package com.rzy.dealt_force_skills.mixin.client;

import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientChunkCache.class)
public interface RaidClientLightAccess {
    @Mutable @Accessor("lightEngine") void dfs$setLightEngine(LevelLightEngine engine);
}
