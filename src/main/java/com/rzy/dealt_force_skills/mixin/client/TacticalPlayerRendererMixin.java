package com.rzy.dealt_force_skills.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.rzy.dealt_force_skills.client.visual.ClientTacticalMotion;
import com.rzy.dealt_force_skills.client.visual.SlideRenderState;
import com.rzy.dealt_force_skills.client.visual.TacticalPlayerPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PlayerRenderer.class, remap = false)
public abstract class TacticalPlayerRendererMixin {
    // Player pre-render events run before LivingEntityRenderer, including direct optimizer calls.
    @WrapMethod(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
    private void dfs$playerSlideInputs(AbstractClientPlayer player, float yaw, float partial, PoseStack stack,
                                      MultiBufferSource buffers, int light, Operation<Void> original) {
        dfs$model().dfs$renderIsolated(() -> SlideRenderState.render(player, partial,
                () -> com.rzy.dealt_force_skills.client.visual.HeldToolThirdPersonVisuals.withSegmentedArm(player,
                        ((PlayerRenderer)(Object)this).getModel(), partial,
                        () -> original.call(player, yaw, partial, stack, buffers, light))), false);
    }

    @org.spongepowered.asm.mixin.Unique
    private com.rzy.dealt_force_skills.client.visual.TacticalPoseRestorer dfs$model() {
        return (com.rzy.dealt_force_skills.client.visual.TacticalPoseRestorer)((PlayerRenderer)(Object)this).getModel();
    }

    @WrapMethod(method = "renderHand")
    private void dfs$isolateHand(PoseStack stack, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                                 net.minecraft.client.model.geom.ModelPart arm, net.minecraft.client.model.geom.ModelPart sleeve, Operation<Void> original) {
        dfs$model().dfs$renderIsolated(() -> original.call(stack, buffers, light, player, arm, sleeve), true);
    }

    @ModifyExpressionValue(method = "setupRotations", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/AbstractClientPlayer;getSwimAmount(F)F"))
    private float dfs$avoidDoubleSwim(float vanilla, AbstractClientPlayer player, PoseStack stack, float age, float yaw, float partial, float scale) {
        if (com.rzy.dealt_force_skills.character.sineva.SinevaKnockdownState.active(player)) return 0;
        var frame = ClientTacticalMotion.frame(player, partial);
        return frame != null && frame.kind().ownsRoot() ? vanilla * (1 - frame.pose().weight) : vanilla;
    }
    @Inject(method = "setupRotations", at = @At("TAIL"))
    private void dfs$root(AbstractClientPlayer player, PoseStack stack, float age, float yaw, float partial, float scale, CallbackInfo ci) {
        if (!com.rzy.dealt_force_skills.client.PhilosopherPose.active(player)) TacticalPlayerPose.root(player, stack, yaw, partial);
    }
}
