package com.deepspacedeployer.client;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.attachment.Attachment;
import com.deepspacedeployer.attachment.AttachmentKey;
import com.deepspacedeployer.attachment.AttachmentType;
import com.deepspacedeployer.attachment.Attachments;
import com.deepspacedeployer.attachment.ClientAttachments;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.Collection;

/**
 * 配件（接点 + 电线）的全局渲染器。
 *
 * <p>为什么不是 {@code BlockEntityRenderer}：接点<b>没有方块实体</b>（它挂在宿主方块身上、不占格子），
 * 所以只能在关卡渲染阶段统一画一遍（{@link RenderLevelStageEvent}）。</p>
 *
 * <ul>
 *   <li>接点本体：从 {@link Attachments#box} 拿盒子画个六面体（和瞄准用的尺寸是同一份）</li>
 *   <li>电线：两个接点中心之间一根方管，宽度按规格（细 1px / 粗 3px）</li>
 *   <li><b>每根线只从 {@code compareTo} 小的一端画</b>，否则两端各画一次会重影</li>
 * </ul>
 */
public final class AttachmentRenderer {

    private static final ResourceLocation CABLE =
            ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "textures/block/wire_cable.png");

    private AttachmentRenderer() {
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Level level = minecraft.level;
        if (level == null) {
            return;
        }
        Collection<AttachmentKey> keys = ClientAttachments.keys();
        if (keys.isEmpty()) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.entityCutoutNoCull(CABLE));
        Matrix4f matrix = poseStack.last().pose();
        PoseStack.Pose pose = poseStack.last();

        for (AttachmentKey key : keys) {
            Attachment attachment = ClientAttachments.get(key);
            if (attachment == null) {
                continue;
            }
            int light = LevelRenderer.getLightColor(level, key.pos());
            // 本体
            box(consumer, matrix, pose, Attachments.box(key, attachment.type()), light);
            // 线：只画自己这端发起的
            for (Attachment.Link link : attachment.links()) {
                if (key.compareTo(link.target()) >= 0) {
                    continue;
                }
                Attachment other = ClientAttachments.get(link.target());
                if (other == null) {
                    continue;
                }
                Vec3 from = knobCenter(key, attachment.type());
                Vec3 to = knobCenter(link.target(), other.type());
                drawBeam(consumer, matrix, pose, from, to, link.kind().pixels, light);
            }
        }
        poseStack.popPose();
        buffers.endBatch();
    }

    /** 接点露出方块那面的中心（连线的端点）。 */
    private static Vec3 knobCenter(AttachmentKey key, AttachmentType type) {
        Vec3 normal = Vec3.atLowerCornerOf(key.face().getNormal());
        double offset = 0.5D + type.protrudePixels / 32.0D;
        return Vec3.atCenterOf(key.pos()).add(normal.scale(offset));
    }

    // ---------------- 画方盒 ----------------

    private static void box(VertexConsumer consumer, Matrix4f matrix, PoseStack.Pose pose,
                            AABB box, int light) {
        Vec3 p000 = new Vec3(box.minX, box.minY, box.minZ);
        Vec3 p100 = new Vec3(box.maxX, box.minY, box.minZ);
        Vec3 p110 = new Vec3(box.maxX, box.maxY, box.minZ);
        Vec3 p010 = new Vec3(box.minX, box.maxY, box.minZ);
        Vec3 p001 = new Vec3(box.minX, box.minY, box.maxZ);
        Vec3 p101 = new Vec3(box.maxX, box.minY, box.maxZ);
        Vec3 p111 = new Vec3(box.maxX, box.maxY, box.maxZ);
        Vec3 p011 = new Vec3(box.minX, box.maxY, box.maxZ);
        quad(consumer, matrix, pose, p000, p100, p110, p010, new Vec3(0, 0, -1), light);   // 北
        quad(consumer, matrix, pose, p001, p101, p111, p011, new Vec3(0, 0, 1), light);    // 南
        quad(consumer, matrix, pose, p000, p001, p011, p010, new Vec3(-1, 0, 0), light);   // 西
        quad(consumer, matrix, pose, p100, p101, p111, p110, new Vec3(1, 0, 0), light);    // 东
        quad(consumer, matrix, pose, p000, p001, p101, p100, new Vec3(0, -1, 0), light);   // 下
        quad(consumer, matrix, pose, p010, p011, p111, p110, new Vec3(0, 1, 0), light);    // 上
    }

    private static void quad(VertexConsumer consumer, Matrix4f matrix, PoseStack.Pose pose,
                             Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 normal, int light) {
        vertex(consumer, matrix, pose, a, 0.0F, 0.0F, normal, light);
        vertex(consumer, matrix, pose, b, 1.0F, 0.0F, normal, light);
        vertex(consumer, matrix, pose, c, 1.0F, 1.0F, normal, light);
        vertex(consumer, matrix, pose, d, 0.0F, 1.0F, normal, light);
    }

    // ---------------- 画方管（电线） ----------------

    private static void drawBeam(VertexConsumer consumer, Matrix4f matrix, PoseStack.Pose pose,
                                 Vec3 a, Vec3 b, float widthPixels, int light) {
        Vec3 dir = b.subtract(a);
        if (dir.lengthSqr() < 1.0E-8D) {
            return;
        }
        dir = dir.normalize();
        Vec3 helper = Math.abs(dir.y) > 0.95D ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 side = dir.cross(helper).normalize();
        Vec3 up = side.cross(dir).normalize();
        double half = widthPixels / 32.0D;
        Vec3 s = side.scale(half);
        Vec3 u = up.scale(half);
        double length = a.distanceTo(b);
        float tiles = (float) Math.max(1.0D, length * 4.0D);

        Vec3[] ringA = {a.subtract(s).subtract(u), a.add(s).subtract(u), a.add(s).add(u), a.subtract(s).add(u)};
        Vec3[] ringB = {b.subtract(s).subtract(u), b.add(s).subtract(u), b.add(s).add(u), b.subtract(s).add(u)};
        for (int i = 0; i < 4; i++) {
            Vec3 p0 = ringA[i];
            Vec3 p1 = ringA[(i + 1) % 4];
            Vec3 p2 = ringB[(i + 1) % 4];
            Vec3 p3 = ringB[i];
            Vec3 normal = p1.subtract(p0).cross(p3.subtract(p0)).normalize();
            float u0 = i / 4.0F;
            float u1 = (i + 1) / 4.0F;
            vertex(consumer, matrix, pose, p0, 0.0F, u0, normal, light);
            vertex(consumer, matrix, pose, p1, 0.0F, u1, normal, light);
            vertex(consumer, matrix, pose, p2, tiles, u1, normal, light);
            vertex(consumer, matrix, pose, p3, tiles, u0, normal, light);
        }
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, PoseStack.Pose pose, Vec3 p,
                               float u, float v, Vec3 normal, int light) {
        consumer.addVertex(matrix, (float) p.x, (float) p.y, (float) p.z)
                .setColor(255, 255, 255, 255)
                .setUv(u, v)
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal((float) normal.x, (float) normal.y, (float) normal.z);
    }
}
