package com.deepspacedeployer.client;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.power.wire.WireConnectorBlock;
import com.deepspacedeployer.power.wire.WireConnectorBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 接点 + 电线的渲染器（老板要的"工厂仪表式连线"：两个点之间一条线）。
 *
 * <ul>
 *   <li>本体：贴着朝向那一面的小铜块（6×6×4 像素），和碰撞箱一致</li>
 *   <li>线：接点正面中心 → 对端接点正面中心的一根<b>方管</b>，线宽按档位（细 1px / 粗 3px）</li>
 *   <li><b>每根线只从"坐标小"的一端画</b>（和搬电同一条规则），否则两端各画一次会重影</li>
 * </ul>
 *
 * <p>⚠️ 本体和线用的是同一个原语（两点之间的方管），所以别指望用 {@code RenderType.lines()}：
 * 现代 GL 的线宽锁死在 1px，粗线画不出来。</p>
 */
public class WireConnectorRenderer implements BlockEntityRenderer<WireConnectorBlockEntity> {

    private static final ResourceLocation CABLE =
            ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "textures/block/wire_cable.png");

    /** 本体那块的像素宽/厚 */
    private static final float KNOB_PIXELS = 6.0F;
    private static final double KNOB_DEPTH = 0.25D;

    public WireConnectorRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(WireConnectorBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        Level level = be.getLevel();
        if (level == null) {
            return;
        }
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(CABLE));
        Matrix4f matrix = poseStack.last().pose();
        PoseStack.Pose pose = poseStack.last();
        BlockPos pos = be.getBlockPos();
        Vec3 origin = Vec3.atLowerCornerOf(pos);
        Direction facing = facingOf(be.getBlockState());

        // 1) 本体小铜块：从"贴面那一侧"往空气那一面伸出 4 像素
        Vec3 center = faceCenter(pos, facing).subtract(origin);
        Vec3 normal = Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
        drawBeam(consumer, matrix, pose, center.subtract(normal.scale(KNOB_DEPTH)),
                center.subtract(normal.scale(0.0625D)), KNOB_PIXELS, packedLight, packedOverlay);

        // 2) 线：只画自己发起的那一半
        for (WireConnectorBlockEntity.Link link : be.links()) {
            if (pos.compareTo(link.target()) >= 0 || !level.isLoaded(link.target())) {
                continue;
            }
            if (!(level.getBlockEntity(link.target()) instanceof WireConnectorBlockEntity other)) {
                continue;
            }
            Vec3 from = center;
            Vec3 to = faceCenter(other.getBlockPos(), facingOf(other.getBlockState())).subtract(origin);
            drawBeam(consumer, matrix, pose, from, to, link.kind().pixels, packedLight, packedOverlay);
        }
    }

    private static Direction facingOf(BlockState state) {
        return state.hasProperty(WireConnectorBlock.FACING)
                ? state.getValue(WireConnectorBlock.FACING)
                : Direction.DOWN;
    }

    /** 接点正面中心（世界坐标）：FACING 指向被贴的方块，所以正面是它的反方向那一面。 */
    private static Vec3 faceCenter(BlockPos pos, Direction facing) {
        return Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(facing.getOpposite().getNormal()).scale(0.5D));
    }

    /**
     * 画一根从 {@code a} 到 {@code b} 的方管（横截面 {@code widthPixels} 见方）。
     *
     * <p>4 个侧面各一片，UV 沿长度方向平铺；两端不封口（正常都被接点本体挡住）。</p>
     */
    private void drawBeam(VertexConsumer consumer, Matrix4f matrix, PoseStack.Pose pose,
                          Vec3 a, Vec3 b, float widthPixels, int light, int overlay) {
        Vec3 dir = b.subtract(a);
        if (dir.lengthSqr() < 1.0E-8D) {
            return;
        }
        dir = dir.normalize();
        Vec3 helper = Math.abs(dir.y) > 0.95D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 side = dir.cross(helper).normalize();
        Vec3 up = side.cross(dir).normalize();
        double half = widthPixels / 32.0D;             // 像素 → 半宽（1 格 = 16 像素）
        Vec3 s = side.scale(half);
        Vec3 u = up.scale(half);
        double length = a.distanceTo(b);
        float tiles = (float) Math.max(1.0D, length * 4.0D);

        // 以"a 端 / b 端"各 4 个角点组两个环，4 个侧面
        Vec3[] rings = {
                a.subtract(s).subtract(u), a.add(s).subtract(u), a.add(s).add(u), a.subtract(s).add(u),
                b.subtract(s).subtract(u), b.add(s).subtract(u), b.add(s).add(u), b.subtract(s).add(u)};
        for (int i = 0; i < 4; i++) {
            Vec3 p0 = rings[i];
            Vec3 p1 = rings[(i + 1) % 4];
            Vec3 p2 = rings[4 + (i + 1) % 4];
            Vec3 p3 = rings[4 + i];
            Vec3 normal = p1.subtract(p0).cross(p3.subtract(p0)).normalize();
            float u0 = i / 4.0F;
            float u1 = (i + 1) / 4.0F;
            vertex(consumer, matrix, pose, p0, 0.0F, u0, normal, light, overlay);
            vertex(consumer, matrix, pose, p1, 0.0F, u1, normal, light, overlay);
            vertex(consumer, matrix, pose, p2, tiles, u1, normal, light, overlay);
            vertex(consumer, matrix, pose, p3, tiles, u0, normal, light, overlay);
        }
    }

    private void vertex(VertexConsumer consumer, Matrix4f matrix, PoseStack.Pose pose, Vec3 p,
                        float u, float v, Vec3 normal, int light, int overlay) {
        consumer.addVertex(matrix, (float) p.x, (float) p.y, (float) p.z)
                .setColor(255, 255, 255, 255)
                .setUv(u, v)
                .setOverlay(overlay)
                .setLight(light)
                .setNormal((float) normal.x, (float) normal.y, (float) normal.z);
    }
}
