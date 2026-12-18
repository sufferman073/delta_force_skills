package com.rzy.dealt_force_skills.raid.light;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LayerLightEventListener;

public enum RaidLightLayer implements LayerLightEventListener {
    SERVER, CLIENT;

    @Override public DataLayer getDataLayerData(SectionPos section) { return this == CLIENT ? new DataLayer(15) : null; }
    @Override public int getLightValue(BlockPos pos) { return 15; }
    @Override public void checkBlock(BlockPos pos) { }
    @Override public boolean hasLightWork() { return false; }
    @Override public int runLightUpdates() { return 0; }
    @Override public void updateSectionStatus(SectionPos pos, boolean empty) { }
    @Override public void setLightEnabled(ChunkPos pos, boolean enabled) { }
    @Override public void propagateLightSources(ChunkPos pos) { }
}
