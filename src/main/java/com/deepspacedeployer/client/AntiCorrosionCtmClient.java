package com.deepspacedeployer.client;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.simibubi.create.foundation.block.connected.AllCTTypes;
import com.simibubi.create.foundation.block.connected.CTSpriteShiftEntry;
import com.simibubi.create.foundation.block.connected.CTSpriteShifter;
import com.simibubi.create.foundation.block.connected.CTModel;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ModelEvent;

import java.util.Map;

/**
 * 防腐方块的连接纹理（47 格）。
 *
 * <p>⚠️ 这个类直接引用 Create 的类，<b>只能在确认装了 Create 之后加载</b>
 * （见 {@code ClientSetup} 里的 ModList 判断）。</p>
 */
public final class AntiCorrosionCtmClient {

    private static final AntiCorrosionCtBehaviour BEHAVIOUR = new AntiCorrosionCtBehaviour();
    private static CTSpriteShiftEntry SHIFT;

    public static CTSpriteShiftEntry shift() {
        if (SHIFT == null) {
            SHIFT = CTSpriteShifter.getCT(AllCTTypes.OMNIDIRECTIONAL,
                    ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "block/anti_corrosion_block"),
                    ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "block/anti_corrosion_connected"));
        }
        return SHIFT;
    }

    /** 模型烘焙完成后，把防腐方块的模型包成 CTModel */
    public static void wrapModels(ModelEvent.ModifyBakingResult event) {
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        models.replaceAll((id, model) -> {
            if (id.id().getPath().startsWith("anti_corrosion")) {
                return new CTModel(model, BEHAVIOUR);
            }
            return model;
        });
    }

    private AntiCorrosionCtmClient() {
    }
}
