package com.rzy.dealt_force_skills.raid.light;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTaskPriorityQueueSorter;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.util.thread.ProcessorHandle;
import net.minecraft.util.thread.ProcessorMailbox;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LayerLightEventListener;

import java.util.concurrent.CompletableFuture;

public final class RaidConstantLightEngine extends ThreadedLevelLightEngine {
    private final ChunkMap chunkMap;

    public RaidConstantLightEngine(LightChunkGetter chunks, ChunkMap map, ProcessorMailbox<Runnable> mailbox,
                                  ProcessorHandle<ChunkTaskPriorityQueueSorter.Message<Runnable>> sorter) {
        super(chunks, map, false, mailbox, sorter);
        this.chunkMap = map;
    }

    @Override public CompletableFuture<ChunkAccess> initializeLight(ChunkAccess chunk, boolean alreadyLit) {
        return CompletableFuture.completedFuture(chunk);
    }
    @Override public CompletableFuture<ChunkAccess> lightChunk(ChunkAccess chunk, boolean alreadyLit) {
        chunk.setLightCorrect(true);
        ((com.rzy.dealt_force_skills.mixin.RaidLightTicketAccess) chunkMap).dfs$releaseLightTicket(chunk.getPos());
        return CompletableFuture.completedFuture(chunk);
    }
    @Override public boolean hasLightWork() { return false; }
    @Override public int runLightUpdates() { return 0; }
    @Override public void tryScheduleUpdate() { }
    @Override public LayerLightEventListener getLayerListener(LightLayer layer) { return RaidLightLayer.SERVER; }
    @Override public int getRawBrightness(BlockPos pos, int darken) { return 15; }
    @Override public boolean lightOnInSection(SectionPos pos) { return true; }
    @Override public void checkBlock(BlockPos pos) { }
    @Override protected void updateChunkStatus(ChunkPos pos) { }
    @Override public void updateSectionStatus(SectionPos pos, boolean empty) { }
    @Override public void propagateLightSources(ChunkPos pos) { }
    @Override public void setLightEnabled(ChunkPos pos, boolean enabled) { }
    @Override public void queueSectionData(LightLayer layer, SectionPos pos, DataLayer data) { }
    @Override public void retainData(ChunkPos pos, boolean retain) { }
}
