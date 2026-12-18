package com.rzy.dealt_force_skills.mixin.client;

import com.rzy.dealt_force_skills.client.PhilosopherClient;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LocalPlayer.class, remap = false)
public abstract class PhilosopherWallMixin {
    @Inject(method = "moveTowardsClosestSpace(DD)V", at = @At("HEAD"), cancellable = true)
    private void dfs$holdWallPosition(double x, double z, CallbackInfo callback) {
        if (PhilosopherClient.anchored((LocalPlayer)(Object)this)) callback.cancel();
    }
}
