package com.rzy.dealt_force_skills.client.visual;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class SinevaFirstPersonShield {
    private static final float EYE_HEIGHT = 29.0625F / 16;
    private static final float HALF_PORT_WIDTH = 5.9375F / 16;
    private static final float HALF_PORT_HEIGHT = 2.0625F / 16;
    private static final float EYE_RELIEF = .72F;

    private SinevaFirstPersonShield() {}

    static void draw(RenderHandEvent event, ClientSinevaVisualState.Frame frame, boolean broken) {
        float lift = frame.lift(), lowered = 1-lift;
        var poses = event.getPoseStack();
        var projection = RenderSystem.getProjectionMatrix();
        float halfWidth = EYE_RELIEF / Math.max(.1F, Math.abs(projection.m00()));
        float halfHeight = EYE_RELIEF / Math.max(.1F, Math.abs(projection.m11()));
        var travel = frame.travel();
        float extend = Math.max(0, travel.forward());
        float approach = 1-.43F*lowered;
        var shield = new Matrix4f()
                .translation(halfWidth*(1.65F*travel.right()+2.05F*lowered),
                        halfHeight*(1.82F*travel.up()-2.42F*lowered), -EYE_RELIEF-1.48F*travel.forward())
                .rotateZ((travel.roll()-48*lowered)*Mth.DEG_TO_RAD)
                .rotateY((travel.yaw()+48*lowered)*Mth.DEG_TO_RAD)
                .rotateX((travel.pitch()-12*lowered)*Mth.DEG_TO_RAD)
                .scale(halfWidth*(.76F+.20F*extend)*approach/HALF_PORT_WIDTH,
                        halfHeight*(.90F-.68F*extend)*approach/HALF_PORT_HEIGHT,.46F)
                .translate(0,-EYE_HEIGHT,0);
        if (frame.equipping()) {
            var helmet = SinevaSuitChoreography.helmetPose(frame,true);
            if (frame.seat() < .98F) SinevaSuitChoreography.drawHelmet(poses,event.getMultiBufferSource(),event.getPackedLight(),helmet);
            if (lowered > 0) {
                float collect = frame.phase(.63F,.80F);
                Vector3f handle = shield.transformPosition(new Vector3f(0,16.6F/16,.12F));
                Vector3f pickup = new Vector3f(halfWidth*Mth.lerp(collect,2.48F,.81F),
                        halfHeight*Mth.lerp(collect,-1.64F,-.78F),-.63F);
                shield.translateLocal(pickup.sub(handle).mul(lowered));
            }
            drawHands(event,frame,shield,helmet);
        } else if (extend > 0) drawHands(event,frame,shield,null);
        if (frame.equipping() ? frame.progress() < .65F : lift <= .001F) return;
        poses.pushPose();
        try {
            poses.translate(shield.m30(),shield.m31(),shield.m32());
            poses.mulPose(shield.getUnnormalizedRotation(new org.joml.Quaternionf()));
            Vector3f scale = shield.getScale(new Vector3f());
            poses.scale(scale.x,scale.y,scale.z);
            poses.mulPose(Axis.YP.rotationDegrees(2.5F));
            SinevaPlaceholderVisuals.drawShieldAsset(poses,event.getMultiBufferSource(),event.getPackedLight(),broken);
        } finally { poses.popPose(); }
    }

    private static void drawHands(RenderHandEvent event, ClientSinevaVisualState.Frame frame, Matrix4f shield, Matrix4f helmet) {
        for (boolean right : HANDS) {
            float side = right ? 1 : -1;
            Vector3f grip = shield.transformPosition(right ? new Vector3f(.135F,16.6F/16,.12F)
                    : new Vector3f(-.395F,24.6F/16,.095F));
            if (helmet != null) grip = SinevaSuitChoreography.helmetEar(helmet,right).lerp(grip,frame.handover(right));
            Vector3f shoulder = new Vector3f(side*.47F,-.38F,-.03F);
            Vector3f elbow = new Vector3f(shoulder).lerp(grip,.46F).add(side*.13F,-.20F,.08F);
            ClientToolFirstPerson.foldedArm(Minecraft.getInstance().player,right,shoulder,elbow,grip,
                    event.getPoseStack(),event.getMultiBufferSource(),event.getPackedLight(),.75F);
        }
    }

    private static final boolean[] HANDS = {false,true};
}
