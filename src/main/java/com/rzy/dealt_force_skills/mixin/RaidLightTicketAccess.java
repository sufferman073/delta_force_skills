package com.rzy.dealt_force_skills.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChunkMap.class)
public interface RaidLightTicketAccess {
    @Invoker("releaseLightTicket") void dfs$releaseLightTicket(ChunkPos pos);
}
