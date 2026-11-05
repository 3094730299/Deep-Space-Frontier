package com.deepspacedeployer.impact.client;

import com.deepspacedeployer.impact.RadioBlockEntity;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * 电台渲染器。
 *
 * <p>朝向交给 GeckoLib 自己处理：{@code GeoBlockRenderer} 内部有
 * {@code getFacing(state)} + {@code rotateBlock(direction, pose)}，
 * 会自动读取方块状态里的 facing 属性并旋转模型。
 * 之前我们手写了一遍旋转，等于转了两遍，所以只有某一个朝向看起来是对的。</p>
 *
 * <p>如果基准朝向不对（比如整体偏 90°），重写 {@code rotateBlock} 加偏移即可。</p>
 */
public class RadioTerminalRenderer extends GeoBlockRenderer<RadioBlockEntity> {

    public RadioTerminalRenderer() {
        super(new RadioGeoModel());
    }
}
