# GeckoLib 方块模型接入：可行做法与踩坑记录

> 2026-11-01 用「小型油仓」跑通全流程后总结。下次接新模型照抄即可。

## 一、跑通的最终结构

```
assets/<modid>/geo/block/<name>.geo.json          GeckoLib 模型（4.9 的路径，不是 geckolib/models/）
assets/<modid>/textures/block/<name>.png          模型贴图（与模型同名）
assets/<modid>/blockstates/<id>.json              multipart：底座 + 各面部件
assets/<modid>/models/block/<id>_dummy.json       {"parent": "minecraft:block/air"}
assets/<modid>/models/block/<id>_part.json        附加部件（原版模型，UV 必须在 0~16）
assets/<modid>/models/item/<id>.json              {"parent": "builtin/entity"} + display
```

## 二、Java 四件套

| 类 | 关键点 |
|---|---|
| `<X>Block extends Block implements EntityBlock` | `getRenderShape` 返回 **MODEL**（这样原版 multipart 部件能画，罐体由 BER 画） |
| `<X>BlockEntity extends BlockEntity implements GeoBlockEntity` | `private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);`；`registerControllers` 留空；`getAnimatableInstanceCache` 返回它 |
| `<X>Renderer extends GeoBlockRenderer<XBlockEntity>` | `super(new DefaultedBlockGeoModel<>(ResourceLocation.fromNamespaceAndPath(MODID, "<name>")))` |
| `<X>Item extends BlockItem` | 覆写 `initializeClient`，`IClientItemExtensions#getCustomRenderer()` 返回 BEWLR |

**BEWLR**（物品形态用同一个模型）：

```java
public class XItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static XItemRenderer INSTANCE;
    public static XItemRenderer get() {
        if (INSTANCE == null) INSTANCE = new XItemRenderer(Minecraft.getInstance());
        return INSTANCE;
    }
    private XItemRenderer(Minecraft mc) { super(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels()); }
    @Override public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack pose,
                                       MultiBufferSource buffer, int light, int overlay) {
        renderer().render(dummy(), 0F, pose, buffer, light, overlay);   // dummy = new XBlockEntity(BlockPos.ZERO, defaultState)
    }
}
```

## 三、注册 4 处

1. `ModBlocks`：方块
2. `ModItems`：`new XItem(block, props)`（不是 BlockItem）
3. `ModBlockEntities`：`BlockEntityType.Builder.of(XBlockEntity::new, BLOCK.get())`
4. `ClientSetup` 的 `EntityRenderersEvent.RegisterRenderers`：
   ```java
   if (ModList.get().isLoaded("geckolib")) {
       event.registerBlockEntityRenderer(TYPE.get(), ctx -> new XRenderer());
   }
   ```

## 四、踩过的坑（按出现顺序）

| 现象 | 根因 | 修法 |
|---|---|---|
| **放置后游戏卡死、日志刷屏** | geo 放错目录（放在 `geckolib/models/block/`），GeckoLib 实际读 `geo/block/`，每帧抛 `Unable to find model` | 路径改到 `assets/<ns>/geo/block/` |
| geo 两个模型互相覆盖 | `identifier` 都是 `geometry.unknown` | 改成 `geometry.<name>` |
| 方块紫黑 | ① blockstate 底座写了空的 `"when": {}`；② 空模型写成 `{"textures":{}}`（既无 parent 又无 elements） | 底座条目**不写 when**；空模型用 `{"parent":"minecraft:block/air"}` |
| 方块紫黑（第二种） | 附加部件的 **UV 是像素坐标**（32×32 贴图 → UV 到 28），原版只接受 0~16 | UV 乘 `16/贴图尺寸` |
| 物品栏空白 | 物品模型 `builtin/entity` 却没有 BEWLR | 给 BlockItem 挂 `IClientItemExtensions#getCustomRenderer()` |
| 挖掉不掉落 | 没进 `#minecraft:mineable/pickaxe` | 加标签 |
| 一装就崩 | 没做 `ModList.isLoaded("geckolib")` 守卫 | 渲染器注册包一层判断 |

## 五、附加部件（如连接管道架）的两条路

方块是 GeckoLib 渲染器画的，**附加部件走原版 multipart**（两者互不干扰），条件是：

- `RenderShape.MODEL`
- 6 个布尔属性（放置/邻居变化时重算）
- blockstate multipart：`{"apply": {"model": "...dummy"}}` + 每个方向一条 `{"when": {"north": "true"}, "apply": {"model": "...part", "y": 180}}`

### 关于"部件偏移/角度不对"

原版 blockstate 的 `apply` **只支持 `x`/`y` 旋转（0/90/180/270），不支持平移**。所以部件的几何必须**在模型里就对好位置**，可选两条路：

| 方案 | 做法 | 风险 |
|---|---|---|
| **A（推荐）** | 回 Blockbench 把部件**摆进 0~16 方块体积内、贴住目标面（如北面 z=0~2）**，再导出 | 无，位置/角度一次对 |
| B | 我用脚本对每个方向做「旋转 + 平移 + 面方向重映射」烘焙 | 90° 旋转后 6 个面要换名，UV 容易错位 |

> 目前 `oil_tank_pipe` 的几何在 `[-9,5,-3] ~ [-7,11,3]`，在方块体积外（Blockbench 里是画在罐子旁边的），所以摆放后偏移明显。
