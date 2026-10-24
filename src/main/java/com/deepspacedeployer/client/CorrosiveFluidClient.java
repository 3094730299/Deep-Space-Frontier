package com.deepspacedeployer.client;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.fluid.ModFluids;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import org.joml.Vector3f;

/**
 * 高腐蚀溶液的客户端表现。
 *
 * <ul>
 *   <li>静止/流动贴图（16×16 / 32×32，alpha 180 半透明）；</li>
 *   <li><b>泡进去的绿色滤镜</b>：{@code getRenderOverlayTexture} 返回一张 16×16 的绿色薄雾贴图
 *       （和原版 {@code underwater.png} 同样的机制，平铺在屏幕上）；</li>
 *   <li><b>绿色雾</b>：{@code modifyFogColor} 把雾染绿、{@code modifyFogRender} 把雾拉近一点，
 *       让"在液体里"和"在空气里"一眼能分出来。</li>
 * </ul>
 */
public final class CorrosiveFluidClient {

    private static final ResourceLocation STILL =
            ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "block/corrosive_solution_still");

    private static final ResourceLocation FLOWING =
            ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "block/corrosive_solution_flow");

    /** 泡在液体里时的全屏滤镜（绿色薄雾） */
    private static final ResourceLocation OVERLAY =
            ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "textures/misc/corrosive_overlay.png");

    /** 液体内雾色（偏深的毒绿） */
    private static final Vector3f FOG_COLOR = new Vector3f(0.10F, 0.32F, 0.12F);

    public static void register(RegisterClientExtensionsEvent event) {
        event.registerFluidType(new IClientFluidTypeExtensions() {
            @Override
            public ResourceLocation getStillTexture() {
                return STILL;
            }

            @Override
            public ResourceLocation getFlowingTexture() {
                return FLOWING;
            }

            @Override
            public int getTintColor() {
                return 0xFFFFFFFF;      // 贴图自带颜色，不再染色
            }

            /** 泡在液体里时屏幕上那层绿色滤镜（原版水下贴图同机制） */
            @Override
            public ResourceLocation getRenderOverlayTexture(Minecraft mc) {
                return OVERLAY;
            }

            /** 液体里的雾要染绿 */
            @Override
            public Vector3f modifyFogColor(Camera camera, float partialTick, ClientLevel level,
                                           int renderDistance, float darkenWorldAmount, Vector3f fluidFogColor) {
                return new Vector3f(FOG_COLOR);
            }

            /**
             * 液体里雾更近：<b>可见度 = 水 × corrosion.underwater_visibility</b>（默认 0.25）。
             *
             * <p>原版水的可见距离是 {@code FogRenderer.WATER_FOG_DISTANCE = 96} 格，
             * 所以默认只看得见 24 格 —— 比水低 3/4。</p>
             */
            @Override
            public void modifyFogRender(Camera camera, FogRenderer.FogMode mode, float renderDistance,
                                        float partialTick, float nearDistance, float farDistance, FogShape shape) {
                if (mode != FogRenderer.FogMode.FOG_TERRAIN) {
                    return;
                }
                double water = 96.0D;                       // = FogRenderer.WATER_FOG_DISTANCE
                float end = (float) Math.max(2.0D,
                        water * com.deepspacedeployer.Config.CORROSION_UNDERWATER_VISIBILITY.get());
                RenderSystem.setShaderFogStart(Math.min(0.5F, end * 0.02F));
                RenderSystem.setShaderFogEnd(end);
            }
        }, ModFluids.CORROSIVE_TYPE);
    }

    private CorrosiveFluidClient() {
    }
}
