package com.deepspacedeployer.client;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.registry.ModBlocks;
import com.simibubi.create.foundation.block.connected.AllCTTypes;
import com.simibubi.create.foundation.block.connected.CTModel;
import com.simibubi.create.foundation.block.connected.CTSpriteShiftEntry;
import com.simibubi.create.foundation.block.connected.CTSpriteShifter;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;

import java.util.Map;

/**
 * 防腐方块的连接纹理（Create 的 CTM，OMNIDIRECTIONAL 47 格）。
 *
 * <p>做法参考 KlaxiumCasingModel：把贴图换成一张 128×128 的 CT 图集
 * （8×8 格 × 16px，第 (0,0) 格就是"完全连接"的基准贴图），
 * 然后在模型烘焙完成后把方块模型包一层 {@link CTModel} ——
 * 它渲染时按六个邻居算出一个 0~46 的索引，把每张面的 UV 挪到图集里对应的那一格。</p>
 *
 * <p>⚠️ 这个类直接引用 Create 的类，<b>只能在确认装了 Create 之后加载</b>
 * （见 {@code ClientSetup.onModifyBakingResult} 里的 ModList 判断）。</p>
 */
public final class AntiCorrosionCtmClient {

    private static final AntiCorrosionCtBehaviour BEHAVIOUR = new AntiCorrosionCtBehaviour();
    private static CTSpriteShiftEntry SHIFT;

    /** 基准贴图 → CT 图集的 UV 位移表（Create 按 OMNIDIRECTIONAL 的 8×8 布局算格位）。 */
    public static CTSpriteShiftEntry shift() {
        if (SHIFT == null) {
            SHIFT = CTSpriteShifter.getCT(AllCTTypes.OMNIDIRECTIONAL,
                    ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "block/anti_corrosion_block"),
                    ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "block/anti_corrosion_connected"));
        }
        return SHIFT;
    }

    /**
     * 在<b>贴图缝合之前</b>把位移表建出来。
     *
     * <p>坑：{@code CTSpriteShiftEntry} 内部是 catnip 的 {@code StitchedSprite}，它的 sprite
     * 字段只在"贴图缝合完成"事件里被填（{@code StitchedSprite.get()} 就是直接返回字段）。
     * 如果懒加载到第一次 {@code getShift} 才创建 —— 那是模型烘焙阶段、缝合早就结束了 ——
     * {@code getOriginal()} 会一直是 null，而 Create 的 {@code CTModel.getQuads} 里有
     * {@code if (quad.getSprite() != shift.getOriginal()) continue;}，
     * 结果就是"一点连接纹理都没上"，而且不报任何错。</p>
     */
    public static void prewarm() {
        shift();
    }

    /**
     * 模型烘焙完成后，把防腐方块的模型包成 {@link CTModel}。
     *
     * <p>按<b>方块状态</b>逐个查（{@link BlockModelShaper#stateToModelLocation}），而不是按模型名
     * 猜前缀 —— 前缀写法会把物品栏那份模型（{@code #inventory}）也包进去，物品渲染时
     * {@code BlockState} 是 null，容易踩空。</p>
     */
    public static void wrapModels(ModelEvent.ModifyBakingResult event) {
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        Block block = ModBlocks.ANTI_CORROSION_BLOCK.get();
        int wrapped = 0;
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            ModelResourceLocation location = BlockModelShaper.stateToModelLocation(state);
            BakedModel model = models.get(location);
            if (model == null || model instanceof CTModel) {
                continue;
            }
            models.put(location, new CTModel(model, BEHAVIOUR));
            wrapped++;
        }
        if (wrapped == 0) {
            // 静默失败最难查：烘焙结果里找不到模型时，方块会画成普通贴图（看起来"没装上"）
            DeepSpaceDeployer.LOGGER.warn("[深空铸造体] 防腐方块的连接纹理没挂上："
                    + "烘焙结果里找不到它的模型（{}）", BlockModelShaper.stateToModelLocation(
                            block.defaultBlockState()));
        }
    }

    private AntiCorrosionCtmClient() {
    }
}
