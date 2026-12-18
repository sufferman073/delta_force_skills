package com.rzy.dealt_force_skills.client.visual;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.rzy.dealt_force_skills.DealtForceSkillsMod;
import com.rzy.dealt_force_skills.client.renderer.BlockbenchAnimatedModelRenderer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class SinevaSuitChoreography {
    private static final ResourceLocation HELMET = ResourceLocation.fromNamespaceAndPath(DealtForceSkillsMod.MODID,"sineva_suit_helmet");

    private SinevaSuitChoreography() {}

    static Matrix4f helmetPose(ClientSinevaVisualState.Frame frame, boolean eye) {
        float gather = frame.equipping() ? frame.gather() : 1;
        float raise = frame.equipping() ? frame.overhead() : 1;
        float seat = frame.equipping() ? frame.seat() : 1;
        float right = (1-gather)*.42F+(1-raise)*.085F;
        float height = eye ? -.83F+.44F*gather+.99F*raise-.22F*seat : -.56F+.35F*gather+.78F*raise-.32F*seat;
        float depth = eye ? -.69F-.09F*gather+.35F*raise+.58F*seat : -.36F-.12F*gather+.08F*raise+.40F*seat;
        return new Matrix4f().translation(right,height,depth)
                .rotateZ((1-raise)*-.24F).rotateY((1-raise)*-.21F)
                .rotateX((-68+48*raise+20*seat)*Mth.DEG_TO_RAD);
    }

    static Vector3f helmetEar(Matrix4f helmet, boolean right) {
        return helmet.transformPosition(new Vector3f(right ? .31F : -.31F,-.06F,-.07F));
    }

    static void drawHelmet(PoseStack poses, MultiBufferSource buffers, int light, Matrix4f placement) {
        poses.pushPose();
        poses.translate(placement.m30(),placement.m31(),placement.m32());
        poses.mulPose(placement.getNormalizedRotation(new org.joml.Quaternionf()));
        BlockbenchAnimatedModelRenderer.render(HELMET,null,0,poses,buffers,light);
        poses.popPose();
    }

    static void helmetOnPlayer(PoseStack poses, MultiBufferSource buffers, int light, PlayerModel<?> model, ClientSinevaVisualState.Frame frame) {
        poses.pushPose();
        if (!frame.equipping() || frame.seat() >= 1) model.head.translateAndRotate(poses);
        else {
            float seated = frame.seat();
            poses.translate(model.head.x/16F,model.head.y/16F,model.head.z/16F);
            poses.mulPose(Axis.ZP.rotation(model.head.zRot*seated));
            poses.mulPose(Axis.YP.rotation(model.head.yRot*seated));
            poses.mulPose(Axis.XP.rotation(model.head.xRot*seated));
        }
        poses.scale(-1,-1,1);
        worldHelmet(poses,buffers,light,frame);
        poses.popPose();
    }

    static void worldHelmet(PoseStack poses, MultiBufferSource buffers, int light, ClientSinevaVisualState.Frame frame) {
        drawHelmet(poses,buffers,light,helmetPose(frame,false));
    }

    private static Vector3f shieldInward(Matrix4f mount) {
        return mount.transformDirection(new Vector3f(-.0436194F,0,.9990482F));
    }

    private static float innerPlanePixels(Matrix4f mount, Vector3f inward) {
        return mount.getTranslation(new Vector3f()).dot(inward)*16 + .62F;
    }

    static void keepStrideBehindShield(PlayerModel<?> model, Matrix4f mount) {
        var inward = shieldInward(mount);
        float plane = innerPlanePixels(mount,inward);
        limitForwardStep(model.leftLeg,model.leftPants,inward,plane);
        limitForwardStep(model.rightLeg,model.rightPants,inward,plane);
    }

    private static void limitForwardStep(ModelPart leg, ModelPart pants, Vector3f inward, float plane) {
        if (leg.xRot >= 0) return;
        float hip = inward.x*leg.x + inward.y*leg.y + inward.z*leg.z - plane;
        var normal = new org.joml.Quaternionf().rotationZYX(leg.zRot,leg.yRot,0).transformInverse(new Vector3f(inward));
        if (bootClearance(normal,hip,leg.xRot) >= 0) return;
        float blocked = leg.xRot, clear = 0;
        for (int step = 0; step < 8; step++) {
            float angle = (clear+blocked)*.5F;
            if (bootClearance(normal,hip,angle) < 0) blocked = angle;
            else clear = angle;
        }
        leg.xRot = clear;
        pants.xRot = clear;
    }

    private static float bootClearance(Vector3f normal, float hip, float angle) {
        float sine = Mth.sin(angle), cosine = Mth.cos(angle);
        float alongLeg = normal.y*cosine + normal.z*sine;
        float acrossBoot = normal.z*cosine - normal.y*sine;
        return hip + Math.min(0,12.5F*alongLeg) - 2.5F*(Math.abs(normal.x)+Math.abs(acrossBoot));
    }

    static void aimArm(Player player, ModelPart arm, ClientSinevaVisualState.Frame frame, Matrix4f mount, boolean right) {
        if (HeldToolThirdPersonVisuals.replacesHand(player,right ? HumanoidArm.RIGHT : HumanoidArm.LEFT)) return;
        float side = right ? -1 : 1;
        float grasp = frame.equipping() ? frame.handover(right) : 1;
        Vector3f target = mount.transformPosition(new Vector3f(side*.13F,-.56F,.17F));
        if (grasp < 1) target = helmetEar(helmetPose(frame,false),right).mul(-1,-1,1).lerp(target,grasp);
        arm.z -= 5.5F*Math.max(0,frame.travel().forward());
        Vector3f reach = target.mul(16).sub(arm.x,arm.y,arm.z);
        float distance = reach.length();
        if (distance < .001F) return;
        reach.div(distance);
        Vector3f palm = new Vector3f(side*grasp,9.75F,0);
        float retreat = Math.min(0,distance-palm.length())*grasp;
        arm.setPos(arm.x+reach.x*retreat,arm.y+reach.y*retreat,arm.z+reach.z*retreat);
        var orientation = new org.joml.Quaternionf().rotationTo(palm.normalize(),reach);
        if (grasp > 0) {
            Vector3f inward = shieldInward(mount);
            Vector3f palmCenter = orientation.transform(new Vector3f(side,8.5F,0)).add(arm.x,arm.y,arm.z);
            Vector3f localNormal = orientation.transformInverse(new Vector3f(inward));
            float palmRadius = 2.25F*(Math.abs(localNormal.x)+Math.abs(localNormal.z)) + 1.75F*Math.abs(localNormal.y);
            float plane = innerPlanePixels(mount,inward);
            float clearance = Math.max(0,plane+palmRadius-palmCenter.dot(inward))*grasp;
            arm.setPos(arm.x+inward.x*clearance,arm.y+inward.y*clearance,arm.z+inward.z*clearance);
        }
        Vector3f rotation = orientation.getEulerAnglesZYX(new Vector3f());
        arm.setRotation(rotation.x,rotation.y,rotation.z);
    }
}
