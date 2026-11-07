package com.deepspacedeployer.client;

import com.deepspacedeployer.Company;
import com.deepspacedeployer.net.ShopEditPayload;
import com.deepspacedeployer.registry.ModMenus;
import com.deepspacedeployer.ui.webview.ThemeButton;
import com.deepspacedeployer.ui.webview.ThemeKeys;
import com.deepspacedeployer.ui.webview.WebViewManager;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 客户端专用注册。
 *
 * <p>这里只能被 {@code Dist.CLIENT} 分支调用到，服务器永远不会加载这个类。</p>
 */
public final class ClientSetup {

    /** 背包界面上那颗「主题」按钮（每次界面初始化时更新；用来响应"按钮移动"键位） */
    private static ThemeButton themeButton;
    /** 上一帧的鼠标位置（GUI 坐标）—— 键盘触发"按钮移动"时要用 */
    private static int lastMouseX;
    private static int lastMouseY;

    public static void init(IEventBus modEventBus) {
        modEventBus.addListener(ClientSetup::onRegisterTerminalRenderers);
        modEventBus.addListener(ClientSetup::onRegisterMachineRenderer);
        modEventBus.addListener(ClientSetup::onRegisterMenuScreens);
        // ★ 高腐蚀溶液：流体贴图（静止/流动）
        modEventBus.addListener(com.deepspacedeployer.client.CorrosiveFluidClient::register);
        modEventBus.addListener(ClientSetup::onClientSetup);
        modEventBus.addListener(ClientSetup::onRegisterRenderers);
        // 防腐方块连接纹理（装了 Create 才生效）
        modEventBus.addListener(ClientSetup::onModifyBakingResult);
        modEventBus.addListener(ClientSetup::onRegisterParticleProviders);
        // ★ 酸蚀：屏幕时不时渐暗渐明（类似视角抽搐）
        NeoForge.EVENT_BUS.addListener(ClientSetup::onRenderGuiOverlay);
        // ★ 腐蚀液浮力只有水的一半：在液体里时上浮速度打对折
        NeoForge.EVENT_BUS.addListener(ClientSetup::onClientTickBuoyancy);
        // ★ 按键绑定：「按钮移动」（默认鼠标中键）
        ThemeKeys.register(modEventBus);
        NeoForge.EVENT_BUS.addListener(ClientSetup::onScreenInit);
        NeoForge.EVENT_BUS.addListener(ClientSetup::onScreenRender);
        NeoForge.EVENT_BUS.addListener(ClientSetup::onMousePressed);
        NeoForge.EVENT_BUS.addListener(ClientSetup::onKeyPressed);
        NeoForge.EVENT_BUS.addListener(ClientSetup::onClientTick);

        // ★ 界面主题（内置 WebView）：把 jar 里内置的默认主题释放到磁盘 + 记住当前主题名。
        //   ⚠️ 以前【没有任何地方】调 ThemeManager.ensureDefaultTheme()，
        //      所以 theme/default/ 一直没落到磁盘上、玩家根本看不到这个目录（旧的待办第 5 条）。
        WebViewManager.bootstrap();
    }



    /**
     * 通用终端的渲染器（GeckoLib，<b>可选</b>）。
     *
     * <p>只在装了 GeckoLib 时才注册；没装就整个跳过，模组其余功能照常。</p>
     */
    private static void onRegisterTerminalRenderers(
            net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        if (!com.deepspacedeployer.client.gecko.UniversalTerminalGeoSetup.available()) {
            com.deepspacedeployer.DeepSpaceDeployer.LOGGER.info(
                    "[深空铸造体] 没有 GeckoLib，通用终端不显示（其它功能照常）");
            return;
        }
        com.deepspacedeployer.client.gecko.UniversalTerminalGeoSetup.registerRenderers(event);
    }

    /**
     * 机器类方块（收购投送机 / 载具打印机）的 GeckoLib 渲染器。
     *
     * <p>⚠️ <b>只注册这一个</b>：它们共用同一个方块实体类型 {@code MACHINE}，
     * 而原版一个方块实体类型只能有一个渲染器 ——
     * 分别注册两个会互相覆盖（现象：两个方块都显示成同一个模型）。</p>
     */
    private static void onRegisterMachineRenderer(
            net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        if (!com.deepspacedeployer.client.gecko.UniversalTerminalGeoSetup.available()) {
            return;
        }
        event.registerBlockEntityRenderer(
                com.deepspacedeployer.registry.ModBlockEntities.MACHINE.get(),
                com.deepspacedeployer.client.gecko.MachineGeoRenderer::new);
        com.deepspacedeployer.DeepSpaceDeployer.LOGGER.info(
                "[深空铸造体] 已启用 GeckoLib 渲染：收购投送机 + 载具打印机");
        // 精构仪（装饰方块）
        event.registerBlockEntityRenderer(
                com.deepspacedeployer.registry.ModBlockEntities.PRECISION_FABRICATOR.get(),
                com.deepspacedeployer.client.gecko.PrecisionFabricatorRenderer::new);
        com.deepspacedeployer.DeepSpaceDeployer.LOGGER.info(
                "[深空铸造体] 已启用 GeckoLib 渲染：精构仪");
    }

    /**
     * 客户端初始化：把腐蚀液<b>流体</b>指定成半透明渲染层。
     *
     * <p>⚠️ 2026-10-24 修正两点（老板反馈"流起来像素变 8×8 / 看不到水底"）：</p>
     * <ol>
     *   <li><b>设置的是流体，不是方块</b>：{@code LiquidBlock} 自己是 INVISIBLE，方块渲染层设了没用；
     *       真正决定液体怎么画的是 {@code ItemBlockRenderTypes.setRenderLayer(Fluid, RenderType)}；</li>
     *   <li><b>必须要 translucent</b>：不设的话走 solid，贴图里 alpha=180 会被当成不透明，
     *       就成了"绿油漆"，看不到水底。</li>
     * </ol>
     *
     * <p>另外流动贴图已经改成 <b>32×32</b>（原版 water_flow 也是 32 宽）——
     * 16 宽的流动贴图会被渲染器按"半张图铺一格"采样，视觉上就变成 8×8 像素块。</p>
     */
    private static void onClientSetup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        // 防腐方块连接纹理的位移表必须在贴图缝合之前建好（晚了 sprite 解析出来是 null）
        if (net.neoforged.fml.ModList.get().isLoaded("create")) {
            com.deepspacedeployer.client.AntiCorrosionCtmClient.prewarm();
        }
        event.enqueueWork(() -> {
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(
                    com.deepspacedeployer.fluid.ModFluids.CORROSIVE_STILL.get(),
                    net.minecraft.client.renderer.RenderType.translucent());
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(
                    com.deepspacedeployer.fluid.ModFluids.CORROSIVE_FLOWING.get(),
                    net.minecraft.client.renderer.RenderType.translucent());
        });
    }

    /**
     * 腐蚀液浮力（老板 2026-10-24：水的一半）。
     *
     * <p>只在<b>向上</b>的速度上乘系数（默认 0.5）：上浮慢一半、下沉不变，
     * 手感就是"这液体比水稠、托不住你"。系数在 {@code corrosion.buoyancy} 里调。</p>
     */
    private static void onClientTickBuoyancy(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        net.minecraft.client.player.LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        if (!player.isInFluidType(com.deepspacedeployer.fluid.ModFluids.CORROSIVE_TYPE.get())) {
            return;
        }
        double factor = com.deepspacedeployer.Config.CORROSION_BUOYANCY.get();
        net.minecraft.world.phys.Vec3 velocity = player.getDeltaMovement();
        if (velocity.y > 0.0D) {
            player.setDeltaMovement(velocity.x, velocity.y * factor, velocity.z);
        }
    }

    /**
     * 酸蚀状态下的屏幕明暗抽搐。
     *
     * <p>两个慢波叠加做"渐暗渐明"，再叠加一个每 4 秒一次的短促抽动；
     * 用 {@code GuiGraphics.fill} 画一层暗色（带 alpha），不依赖任何贴图。</p>
     */
    private static void onRenderGuiOverlay(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        if (!mc.player.hasEffect(com.deepspacedeployer.registry.ModEffects.ACID_EROSION)) {
            return;
        }
        long t = mc.level.getGameTime();
        double wave = 0.10D + 0.07D * Math.sin(t * 0.09D) + 0.05D * Math.sin(t * 0.37D);
        long phase = t % 80L;                       // 约 4 秒一轮
        if (phase < 12L) {
            wave += 0.16D * (1.0D - phase / 12.0D);  // 短促抽搐
        }
        double alpha = Math.max(0.0D, Math.min(0.45D, wave));
        if (alpha <= 0.01D) {
            return;
        }
        int a = (int) Math.round(alpha * 255.0D);
        var graphics = event.getGuiGraphics();
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), (a << 24) | 0x0A1406);
    }

    /** 腐蚀液气泡粒子 */
    private static void onRegisterParticleProviders(
            net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(com.deepspacedeployer.registry.ModParticles.CORROSIVE_BUBBLE.get(),
                com.deepspacedeployer.client.particle.CorrosiveBubbleParticle.Provider::new);
    }

    private static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(com.deepspacedeployer.registry.ModMenus.ACID_HARVESTER.get(),
                com.deepspacedeployer.client.AcidHarvesterScreen::new);

        event.register(ModMenus.TERMINAL.get(), MachineScreen::new);
        event.register(ModMenus.CORE.get(), MachineScreen::new);
        event.register(ModMenus.MODULE_PRINTER.get(), MachineScreen::new);
        event.register(ModMenus.BUYER.get(), MachineScreen::new);
        event.register(ModMenus.TERMINAL_UI.get(), TerminalScreen::new);
        event.register(ModMenus.CURRENCY_BANK.get(), CurrencyBankScreen::new);
    }


    /**
     * 往界面上加两个入口：
     *
     * <ul>
     *   <li><b>玩家背包</b>（按 E 打开）—— 加一颗圆形「界面主题」按钮
     *       （左键点开、右键长按拖拽、按「按钮移动」键一把搬过来、位置记进配置）；</li>
     *   <li><b>ESC 暂停菜单</b> —— 只给 OP 加「价目表编辑器」。</li>
     * </ul>
     *
     * <p>⚠️ 「界面主题」按钮<b>故意不放 ESC 菜单</b>（老板 2026-10-17 的要求）：
     * 暂停菜单有自己的生命周期，在它上面开新界面会出现"不响应 / 延迟响应 /
     * 要先点『继续游戏』才弹出来"。背包界面随时可开、不暂停游戏，稳定得多。</p>
     */
    private static void onScreenInit(ScreenEvent.Init.Post event) {
        var screen = event.getScreen();

        // ① 背包界面：生存（InventoryScreen）和创造（CreativeModeInventoryScreen）都要加。
        //    ⚠️ 这是**两个不同的类**（创造模式那个直接继承 AbstractContainerScreen），
        //    只判断 InventoryScreen 的话创造模式里就看不到按钮（老板 2026-10-18 实测反馈）。
        if (screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen) {
            addThemeButton(event, (AbstractContainerScreen<?>) screen);
            return;
        }

        // ② ESC 暂停菜单：只给 OP 加价目表编辑器
        if (!(screen instanceof PauseScreen)) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !minecraft.player.hasPermissions(2)) {
            return;
        }
        event.addListener(Button.builder(Component.translatable("gui.deepspacedeployer.editor_button"), b -> {
            PacketDistributor.sendToServer(new ShopEditPayload(Company.VALUES[0].id(), 0, 0, 0, 0));
            minecraft.setScreen(new ShopEditorScreen());
        }).bounds(4, 40, 120, 20).build());
    }

    /** 把圆形主题按钮摆到背包界面上（位置从配置里读；没摆过就底部居中） */
    private static void addThemeButton(ScreenEvent.Init.Post event, AbstractContainerScreen<?> screen) {
        int[] pos = ThemeButton.loadPosition(screen.width, screen.height);
        ThemeButton button = new ThemeButton(pos[0], pos[1]);
        // 换分辨率后按钮可能跑到可视范围外 → 每次初始化先拉回来
        button.clampTo(screen.width, screen.height);
        event.addListener(button);
        // 记住它，供「按钮移动」键位使用（界面关掉后这个引用也没人再读）
        themeButton = button;
    }

    // ---------------------------------------------------------------- 「按钮移动」键位

    /**
     * 每帧记一下鼠标在 GUI 坐标里的位置。
     *
     * <p>键盘触发「按钮移动」时没有鼠标坐标可拿（{@code ScreenEvent.KeyPressed} 只给键码），
     * 所以从渲染事件里顺手存一份。</p>
     */
    private static void onScreenRender(ScreenEvent.Render.Post event) {
        if (isPlayerInventory(event.getScreen())) {
            lastMouseX = event.getMouseX();
            lastMouseY = event.getMouseY();
        }
    }

    /**
     * 鼠标按下：如果按的是「按钮移动」（默认<b>中键</b>），把主题按钮搬到鼠标位置。
     *
     * <p>⚠️ 不吞事件：原版背包里中键还有自己的用处（创造模式"复制物品"），
     * 所以只在"原版不会做别的事"时才搬 —— 见 {@link #wouldCloneItem}。</p>
     */
    private static void onMousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
        if (!isPlayerInventory(event.getScreen())) {
            return;
        }
        if (!ThemeKeys.isMoveKey(InputConstants.Type.MOUSE.getOrCreate(event.getButton()))) {
            return;
        }
        AbstractContainerScreen<?> inventory = (AbstractContainerScreen<?>) event.getScreen();
        if (wouldCloneItem(inventory)) {
            return;                 // 创造模式 + 鼠标下有物品：这一下交给原版复制
        }
        moveThemeButtonTo(inventory, event.getMouseX(), event.getMouseY());
    }

    /** 键盘按下「按钮移动」（玩家把键位改成了键盘键时走这里） */
    private static void onKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (!isPlayerInventory(event.getScreen())) {
            return;
        }
        if (!ThemeKeys.isMoveKey(InputConstants.getKey(event.getKeyCode(), event.getScanCode()))) {
            return;
        }
        moveThemeButtonTo((AbstractContainerScreen<?>) event.getScreen(), lastMouseX, lastMouseY);
    }

    /** 生存背包和创造背包（是两个不同的类） */
    private static boolean isPlayerInventory(net.minecraft.client.gui.screens.Screen screen) {
        return screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen;
    }

    /** 把按钮搬到鼠标处、拉回可视范围、写进配置 */
    private static void moveThemeButtonTo(AbstractContainerScreen<?> screen, double mouseX, double mouseY) {
        if (themeButton == null) {
            return;
        }
        themeButton.moveToCentered(mouseX, mouseY);
        themeButton.clampTo(screen.width, screen.height);
        ThemeButton.savePosition(themeButton.getX(), themeButton.getY());
    }

    /**
     * 这一下中键会不会被原版用来"复制物品"？
     *
     * <p>原版只在<b>创造模式</b>、且鼠标下面有物品的槽位时才会复制
     * （{@code AbstractContainerScreen.mouseClicked} 里的 {@code button == 2} 分支）。
     * 那种情况下让原版干活，免得玩家想复制物品却把按钮搬走了。</p>
     */
    private static boolean wouldCloneItem(AbstractContainerScreen<?> screen) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !minecraft.player.isCreative()) {
            return false;
        }
        Slot slot = screen.getSlotUnderMouse();
        return slot != null && slot.hasItem();
    }

    /**
     * 客户端每 tick：看看主题是不是被换掉了。
     *
     * <p>这里只负责"发现 + 记日志"；真正让当前界面换皮，由各界面自己查
     * {@code WebViewScreen.themeChanged()}（避免这里持有界面引用导致内存泄漏）。</p>
     */
    private static void onClientTick(ClientTickEvent.Post event) {
        WebViewManager.pollThemeChange();
    }

    private ClientSetup() {
    }

    /** 连接纹理：只有装了 Create 才加载 CTModel 那一套 */
    private static void onModifyBakingResult(net.neoforged.neoforge.client.event.ModelEvent.ModifyBakingResult event) {
        if (net.neoforged.fml.ModList.get().isLoaded("create")) {
            com.deepspacedeployer.client.AntiCorrosionCtmClient.wrapModels(event);
        }
    }




    /** 方块实体渲染器（GeckoLib 可选） */
    private static void onRegisterRenderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        if (net.neoforged.fml.ModList.get().isLoaded("geckolib")) {
            event.registerBlockEntityRenderer(com.deepspacedeployer.registry.ModBlockEntities.OIL_TANK.get(),
                    ctx -> new com.deepspacedeployer.client.OilTankRenderer());
        event.registerBlockEntityRenderer(com.deepspacedeployer.registry.ModBlockEntities.BASIC_BATTERY.get(),
                ctx -> new com.deepspacedeployer.client.BasicBatteryRenderer());
        event.registerBlockEntityRenderer(com.deepspacedeployer.registry.ModBlockEntities.NUCLEAR_ROD.get(),
                ctx -> new com.deepspacedeployer.client.NuclearRodRenderer());
        event.registerBlockEntityRenderer(com.deepspacedeployer.registry.ModBlockEntities.ELECTRIC_ENGINE.get(),
                    ctx -> new com.deepspacedeployer.client.ElectricEngineRenderer());
        event.registerBlockEntityRenderer(com.deepspacedeployer.registry.ModBlockEntities.GENERATOR.get(),
                ctx -> new com.deepspacedeployer.client.GeneratorRenderer());
        event.registerBlockEntityRenderer(com.deepspacedeployer.registry.ModBlockEntities.COPPER_COIL.get(),
                ctx -> new com.deepspacedeployer.client.CopperCoilRenderer());
        event.registerBlockEntityRenderer(com.deepspacedeployer.registry.ModBlockEntities.WIRE_CONNECTOR.get(),
                com.deepspacedeployer.client.WireConnectorRenderer::new);
        }
    }

}
