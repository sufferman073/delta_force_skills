package com.rzy.dealt_force_skills.client;

import com.rzy.dealt_force_skills.mixin.client.RaidClientLightAccess;
import com.rzy.dealt_force_skills.raid.RaidInstances;
import com.rzy.dealt_force_skills.raid.light.RaidLightLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.level.lighting.LevelLightEngine;

public final class RaidClientLightEngine extends LevelLightEngine {
    private RaidClientLightEngine(LightChunkGetter chunks) { super(chunks, false, false); }

    public static void enable(Minecraft client) {
        if (client.level == null || !client.level.dimension().equals(RaidInstances.DIMENSION)) return;
        var chunks = client.level.getChunkSource();
        if (!(chunks.getLightEngine() instanceof RaidClientLightEngine)) {
            ((RaidClientLightAccess) chunks).dfs$setLightEngine(new RaidClientLightEngine(chunks));
            client.levelRenderer.allChanged();
        }
    }

    @Override public boolean hasLightWork() { return false; }
    @Override public int runLightUpdates() { return 0; }
    @Override public boolean lightOnInSection(SectionPos pos) { return true; }
    @Override public void checkBlock(BlockPos pos) { }
    @Override public void updateSectionStatus(SectionPos pos, boolean empty) { }
    @Override public void propagateLightSources(ChunkPos pos) { }
    @Override public void setLightEnabled(ChunkPos pos, boolean enabled) { }
    @Override public void queueSectionData(LightLayer layer, SectionPos pos, DataLayer data) { }
    @Override public void retainData(ChunkPos pos, boolean retain) { }
    @Override public LayerLightEventListener getLayerListener(LightLayer layer) { return RaidLightLayer.CLIENT; }
    @Override public int getRawBrightness(BlockPos pos, int darken) { return 15; }
}
