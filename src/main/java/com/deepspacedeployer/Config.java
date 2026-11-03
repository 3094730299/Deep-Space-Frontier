package com.deepspacedeployer;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * 通用配置（config/deepspacedeployer-common.toml）
 *
 * <p>这里只放"服务器全局"开关；价格、商品、收购清单都在数据包里改，不在这里。</p>
 */
public final class Config {

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    // ---------------- 世界生成 ----------------
    public static final ModConfigSpec.BooleanValue ENABLE_FACTORY_WORLDGEN = BUILDER
            .comment("是否让六家公司的工厂在世界里自然生成", "关掉之后只能用指令/刷怪蛋生成，方便测试")
            .define("worldgen.enable_factory_worldgen", true);

    public static final ModConfigSpec.DoubleValue WORLDGEN_RARITY_MULTIPLIER = BUILDER
            .comment("工厂生成稀有度倍率：1.0 = 默认；2.0 = 少一半；0.5 = 多一倍")
            .defineInRange("worldgen.rarity_multiplier", 1.0D, 0.1D, 20.0D);

    // ---------------- 经济 ----------------
    public static final ModConfigSpec.IntValue CROSS_COMPANY_EXCHANGE_FEE = BUILDER
            .comment("跨公司兑换手续费（百分比，0~50）。20 表示换 100 票据要交 20 的手续费")
            .defineInRange("economy.exchange_fee_percent", 20, 0, 50);

    public static final ModConfigSpec.IntValue REPUTATION_PER_1000_SPENT = BUILDER
            .comment("在该公司每消费多少票据，增加 1 点声望")
            .defineInRange("economy.scrip_per_reputation_point", 1000, 1, 1_000_000);

    // ---------------- 工厂 ----------------
    public static final ModConfigSpec.IntValue ASSEMBLY_SECONDS_LOW = BUILDER
            .comment("低级工厂组装一个物理结构需要多少秒")
            .defineInRange("factory.assembly_seconds_low", 20, 1, 3600);

    public static final ModConfigSpec.IntValue ASSEMBLY_SECONDS_MID = BUILDER
            .comment("中级工厂组装秒数")
            .defineInRange("factory.assembly_seconds_mid", 12, 1, 3600);

    public static final ModConfigSpec.IntValue ASSEMBLY_SECONDS_HIGH = BUILDER
            .comment("高级工厂组装秒数")
            .defineInRange("factory.assembly_seconds_high", 6, 1, 3600);

    /**
     * @deprecated 2026-11-02 起<b>代码不再检查</b>这一项：经济重构后余额挂在玩家账户上，
     * 机器开箱即用，不需要插卡"激活"。保留字段只为不让老配置文件报"未知项"。
     */
    @Deprecated
    public static final ModConfigSpec.BooleanValue REQUIRE_CARD_FOR_MACHINES = BUILDER
            .comment("【已废弃】2026-11-02 起代码不再检查：机器不再需要插卡，开箱即用。")
            .define("factory.require_bank_card", false);

    public static final ModConfigSpec.IntValue ASSEMBLY_FEE_PER_BLOCK = BUILDER
            .comment("组装费：蓝图里每个方块收多少票据（材料另算）")
            .defineInRange("factory.assembly_fee_per_block", 20, 0, 100000);

    public static final ModConfigSpec.IntValue MAX_BLUEPRINT_BLOCKS = BUILDER
            .comment("单份蓝图允许的最大方块数（防止有人放超大蓝图卡服务器）")
            .defineInRange("factory.max_blueprint_blocks", 8000, 16, 200000);

    public static final ModConfigSpec.IntValue ASSEMBLY_MAX_RADIUS = BUILDER
            .comment("组装好的结构最多离工厂多远（格）；地图选投放点的范围也是它")
            .defineInRange("factory.assembly_max_radius", 96, 4, 256);

    public static final ModConfigSpec.BooleanValue ASSEMBLE_AS_PHYSICS = BUILDER
            .comment("工厂组装完成后是否直接变成物理结构（需要装 Sable；关掉就只放方块）")
            .define("factory.assemble_as_physics", true);

    public static final ModConfigSpec.BooleanValue CREATIVE_CRATE_INFINITE = BUILDER
            .comment("工厂装配核心附近有【机械动力·创造板条箱】时：视为材料无限、不收组装费、立刻放置",
                    "关掉就恢复成「要材料 + 要钱 + 要等」的正常流程")
            .define("factory.creative_crate_infinite", true);

    public static final ModConfigSpec.IntValue CREATIVE_CRATE_RANGE = BUILDER
            .comment("找创造板条箱的半径（格）：以工厂装配核心为中心的正方体范围")
            .defineInRange("factory.creative_crate_range", 5, 1, 32);

    // ---------------- 收购站 ----------------
    /**
     * 收购节奏：每多少 tick 收一批（一格里的一批）。
     *
     * <p>老板定稿 = 10（每 0.5 秒收一批），这样投送动画（0.21 秒）放得完再收下一批。</p>
     */
    public static final ModConfigSpec.IntValue BUYER_TICKS_PER_BATCH = BUILDER
            .comment("收购站每多少 tick 收一批（一格里的一批）",
                    "10 = 每 0.5 秒收一批（老板定稿，配合投送动画）",
                    "1 = 每 tick 都收（很快，但动画会跟不上）")
            .defineInRange("buyer.ticks_per_batch", 10, 1, 200);

    public static final ModConfigSpec.IntValue BUYER_BATCHES_PER_TICK = BUILDER
            .comment("【已弃用】旧参数，保留只为兼容老配置文件；实际节奏看 buyer.ticks_per_batch")
            .defineInRange("buyer.batches_per_tick", 1, 1, 100);

    /** 单台收购机每 tick 最多处理多少个物品；超出的留在输入格排队。 */
    public static final ModConfigSpec.IntValue BUYER_ITEMS_PER_TICK = BUILDER
            .comment("单台收购投送机每 tick 最多处理多少个物品",
                    "64 = 每秒最多 1280 个；超出的留在输入格排队，不会丢")
            .defineInRange("buyer.items_per_tick", 64, 1, 10000);

    /** 全服所有收购机每 tick 合计最多处理多少个物品；超出的排队。 */
    public static final ModConfigSpec.IntValue BUYER_GLOBAL_ITEMS_PER_TICK = BUILDER
            .comment("全服所有收购投送机每 tick 合计最多处理多少个物品",
                    "2000 = 防多个收购机同时抢服务器；超出的留在各自输入格排队")
            .defineInRange("buyer.global_items_per_tick", 2000, 1, 1_000_000);

    public static final ModConfigSpec.IntValue PHYSICS_MAX_BLOCKS = BUILDER
            .comment("物理化时最多收集多少方块（太大的结构不物理化，避免卡服）")
            .defineInRange("factory.physics_max_blocks", 4096, 64, 100000);

    // ---------------- 焊接台 ----------------
    public static final ModConfigSpec.IntValue WELDER_MAX_BLOCKS = BUILDER
            .comment("焊接台一次最多把多少方块焊成一个物理结构")
            .defineInRange("welder.max_blocks", 512, 8, 20000);

    public static final ModConfigSpec.IntValue WELDER_RADIUS = BUILDER
            .comment("焊接台的搜索范围（格）")
            .defineInRange("welder.radius", 24, 2, 128);

    // ---------------- 界面主题（客户端） ----------------
    /**
     * 用哪套界面主题。
     *
     * <p>目录约定见 {@code ThemeManager}：{@code default} 是模组内置的预设，
     * {@code theme/custom/<名字>/} 是玩家自定义主题（每个文件夹一套，里面要有 index.html）。
     * 填的名字不存在时<b>安静回退到 default</b>。</p>
     */
    public static final ModConfigSpec.ConfigValue<String> UI_THEME = BUILDER
            .comment("界面主题：default = 模组内置预设；也可以填 theme/custom/ 下的文件夹名",
                    "找不到就自动回退到 default（不会报错）")
            .define("ui.theme", "default");

    /**
     * 界面主题总开关。
     *
     * <p>关掉 = 所有界面都用原来的原生界面，主题文件完全不读
     * （排查"到底是主题的问题还是模组的问题"时很有用）。</p>
     */
    public static final ModConfigSpec.BooleanValue UI_THEME_ENABLED = BUILDER
            .comment("要不要用 HTML 主题画界面",
                    "true = 用主题（默认）；false = 全部界面用原生界面",
                    "主题写坏了导致界面打不开时，把它改成 false 就能先进游戏")
            .define("ui.theme_enabled", true);

    /**
     * 「界面主题」按钮（背包界面里那颗圆形按钮）的位置。
     *
     * <p>老板 2026-10-17：默认放在<b>屏幕底部居中</b>（左上角会和 FTB 这类模组的按钮打架）；
     * 右键长按可以拖、<b>鼠标中键</b>可以把按钮一把搬到鼠标位置，都会记在这里。</p>
     *
     * <p>{@code -1} = <b>还没摆过</b>，按屏幕尺寸自动放底部居中
     * （见 {@code ThemeButton.loadPosition}）。换了分辨率也不会跑到屏幕外 ——
     * {@code ThemeButton.clampTo} 会把它拉回可视范围。</p>
     */
    public static final ModConfigSpec.IntValue THEME_BUTTON_X = BUILDER
            .comment("「界面主题」按钮的 X 坐标（-1 = 自动放底部居中；拖拽/中键摆放会自动写入）")
            .defineInRange("ui.theme_button_x", -1, -10000, 10000);

    public static final ModConfigSpec.IntValue THEME_BUTTON_Y = BUILDER
            .comment("「界面主题」按钮的 Y 坐标（-1 = 自动放底部居中；拖拽/中键摆放会自动写入）")
            .defineInRange("ui.theme_button_y", -1, -10000, 10000);

    /**
     * <b>已启用的主题列表</b>（顺序有意义：<b>最后一个</b>渲染那些没有单独指定的界面）。
     *
     * <p>资源包式的"启用"逻辑：在主题选择界面里点左边的主题 → 它跑到右边（启用）；
     * 点右边已启用的 → 取消。逗号分隔，由主题选择界面自己维护，手改也可以。</p>
     */
    public static final ModConfigSpec.ConfigValue<String> UI_THEME_LIST = BUILDER
            .comment("已启用的主题（逗号分隔；最后一个负责渲染没有单独指定的界面）",
                    "由「界面主题」界面自动维护，一般不用手改")
            .define("ui.theme_list", "default");

    /**
     * <b>高级：每个界面单独指定主题</b>。
     *
     * <p>格式 {@code 界面key=主题名;界面key=主题名}，例如
     * {@code buyer=我的主题;market=默认主题}。界面 key 见 {@code WebScreenId.key()}
     * （{@code factory_terminal} / {@code buyer} / … ）。</p>
     *
     * <p><b>非空时</b>：没列出来的界面一律用 {@code default}（这正是"高级设置"的语义）；
     * <b>为空时</b>：所有界面用 {@link #UI_THEME_LIST} 的最后一个。</p>
     *
     * <p>⚠️ 在主题选择界面里"启用其他主题"会<b>清空</b>这一项（老板 2026-10-18 定的规则）。</p>
     */
    public static final ModConfigSpec.ConfigValue<String> UI_THEME_ASSIGN = BUILDER
            .comment("高级界面设置：界面key=主题名，用分号分隔（非空时未列出的界面一律用 default）",
                    "由「界面主题 → 高级界面设置」自动维护")
            .define("ui.theme_assign", "");

    // ---------------- 高腐蚀溶液 / 溶蚀 ----------------

    /** 溶蚀系统总开关 */
    public static final ModConfigSpec.BooleanValue CORROSION_ENABLED = BUILDER
            .comment("高腐蚀溶液是否溶蚀 Sable 物理结构（关掉后腐蚀液只是一滩绿水）")
            .define("corrosion.enabled", true);

    /** 扫描周期 */
    public static final ModConfigSpec.IntValue CORROSION_SCAN_INTERVAL = BUILDER
            .comment("多少 tick 扫一次腐蚀接触面（20 = 每秒一次；调大省性能，调小更细）")
            .defineInRange("corrosion.scan_interval_ticks", 20, 1, 200);

    /** 每次扫描最多溶掉多少块 */
    public static final ModConfigSpec.IntValue CORROSION_MAX_BLOCKS_PER_SCAN = BUILDER
            .comment("每次扫描全局最多溶掉多少块（限流，防止一整片腐蚀海把服务器拖崩）")
            .defineInRange("corrosion.max_blocks_per_scan", 4, 1, 256);

    /** 本模组方块：最快 / 最慢 */
    public static final ModConfigSpec.IntValue CORROSION_SECONDS_FASTEST = BUILDER
            .comment("结构越轻溶得越快：这一档是「最快」（默认 2 秒一个方块）")
            .defineInRange("corrosion.seconds_fastest", 2, 1, 600);

    public static final ModConfigSpec.IntValue CORROSION_SECONDS_SLOWEST = BUILDER
            .comment("结构越重溶得越慢：这一档是「最慢」（默认 8 秒一个方块）")
            .defineInRange("corrosion.seconds_slowest", 8, 1, 600);

    /** 非本模组方块固定秒数 */
    public static final ModConfigSpec.IntValue CORROSION_NON_MOD_SECONDS = BUILDER
            .comment("普通方块（非本模组：原版/别家模组）固定腐蚀秒数 —— 老板定的是最慢档 8 秒")
            .defineInRange("corrosion.non_mod_seconds", 8, 1, 600);

    /** 质量映射区间 */
    public static final ModConfigSpec.DoubleValue CORROSION_MASS_PER_BLOCK_MIN = BUILDER
            .comment("Sable「平均每方块质量」到这个值（或更低）= 最快档（2 秒）")
            .defineInRange("corrosion.mass_per_block_min", 1.0D, 0.0D, 100000.0D);

    public static final ModConfigSpec.DoubleValue CORROSION_MASS_PER_BLOCK_MAX = BUILDER
            .comment("Sable「平均每方块质量」到这个值（或更高）= 最慢档（8 秒）")
            .defineInRange("corrosion.mass_per_block_max", 20.0D, 0.01D, 1000000.0D);

    /**
     * 结构最小方块数：小于这个数就不腐蚀。
     *
     * <p>Sable 对很小的物理结构（比如玩家测试用的两三块木头）在方块变动后会
     * 把整片拆成掉落物，看起来像"莫名其妙全掉了"。所以默认跳过太小的结构，
     * 并把原因写进日志；想用两块原木测试就把它改成 1。</p>
     */
    public static final ModConfigSpec.IntValue CORROSION_MIN_STRUCTURE_BLOCKS = BUILDER
            .comment("小于这么多方块的结构不腐蚀（1 = 不设下限）",
                    "小结构被 Sable 拆散的问题已经用「断裂」机制缓解，所以默认不设下限；",
                    "如果还是被整片拆掉，可以调大这个值把它跳过")
            .defineInRange("corrosion.min_structure_blocks", 1, 1, 64);

    /**
     * <b>腐蚀世界方块</b>（老板 2026-10-24 定：全部主世界生效）。
     *
     * <p>不需要 Sable，也不需要坐标换算：贴着液体的方块会被登记成候选，
     * 泡够时间就删掉并按原版掉落表掉一份。草方块/泥土/石头/所有矿石/深层矿石
     * 由 {@code #deepspacedeployer:corrosion_immune} 标签保护。</p>
     */
    public static final ModConfigSpec.BooleanValue CORROSION_WORLD_BLOCKS = BUILDER
            .comment("是否腐蚀世界里的普通方块（默认开；免疫清单见标签 corrosion_immune）")
            .define("corrosion.world_blocks", true);

    /** 腐蚀世界方块时，普通方块泡多少秒 */
    public static final ModConfigSpec.IntValue CORROSION_WORLD_BLOCK_SECONDS = BUILDER
            .comment("世界方块（非本模组）泡多少秒消失（默认 8）")
            .defineInRange("corrosion.world_block_seconds", 8, 1, 600);

    /**
     * <b>腐蚀 Sable 物理结构</b>（默认关）。
     *
     * <p>这条路要反射 Sable + 做 plot 坐标换算，还没实机验证；世界方块模式已经够用，
     * 所以默认关掉。等坐标那条彻底收口再开。</p>
     */
    public static final ModConfigSpec.BooleanValue CORROSION_STRUCTURES = BUILDER
            .comment("是否腐蚀 Sable 物理结构（默认关；世界方块模式不需要它）")
            .define("corrosion.structures", false);

    /**
     * <b>物理结构腐蚀灵敏度</b>（老板 2026-10-24：改成原来的 3/4，现在太灵敏）。
     *
     * <p>直接作用在时间上：{@code 需要秒数 = 原秒数 / 灵敏度}。
     * 0.75 = 慢 33%（8 秒变约 11 秒）；1.0 = 原始速度；越小越迟钝。</p>
     */
    public static final ModConfigSpec.DoubleValue CORROSION_STRUCTURE_SENSITIVITY = BUILDER
            .comment("物理结构腐蚀灵敏度：0.75 = 比原来慢 1/3（默认），1.0 = 原始速度")
            .defineInRange("corrosion.structure_sensitivity", 0.75D, 0.1D, 1.0D);

    /**
     * <b>掉落物会被溶液销毁</b>（老板 2026-10-24 定）。
     */
    public static final ModConfigSpec.BooleanValue CORROSION_DESTROY_ITEMS = BUILDER
            .comment("掉进腐蚀液的掉落物会被销毁（带岩浆的嗞啦声）")
            .define("corrosion.destroy_items", true);

    public static final ModConfigSpec.IntValue CORROSION_ITEM_DESTROY_SECONDS = BUILDER
            .comment("掉落物泡多少秒被销毁（默认 2 秒）")
            .defineInRange("corrosion.item_destroy_seconds", 2, 1, 60);

    // ================= 酸蚀采集器 =================
    public static final ModConfigSpec.IntValue HARVESTER_MIN_SPEED = BUILDER
            .comment("采集器最低转速（默认 64）")
            .defineInRange("harvester.min_speed", 64, 1, 512);
    public static final ModConfigSpec.IntValue HARVESTER_MAX_SPEED = BUILDER
            .comment("采集器最高转速（默认 256，决定最大范围）")
            .defineInRange("harvester.max_speed", 256, 2, 1024);
    public static final ModConfigSpec.DoubleValue HARVESTER_STRESS_COEFFICIENT = BUILDER
            .comment("应力影响值：stress = 系数 × 转速（默认 16 → 64rpm = 1024su）")
            .defineInRange("harvester.stress_coefficient", 16.0D, 0.1D, 512.0D);
    public static final ModConfigSpec.IntValue HARVESTER_MIN_RADIUS = BUILDER
            .comment("最低转速时的采集半径（默认 3 格）")
            .defineInRange("harvester.min_radius", 3, 1, 32);
    public static final ModConfigSpec.IntValue HARVESTER_MAX_RADIUS = BUILDER
            .comment("最高转速时的采集半径（默认 10 格）")
            .defineInRange("harvester.max_radius", 10, 1, 64);
    public static final ModConfigSpec.IntValue HARVESTER_BUFFER = BUILDER
            .comment("缓存容量（默认 64 个粉尘）")
            .defineInRange("harvester.buffer_size", 64, 1, 512);
    public static final ModConfigSpec.IntValue HARVESTER_WORK_INTERVAL = BUILDER
            .comment("工作间隔（tick，默认 10 = 0.5 秒一次）")
            .defineInRange("harvester.work_interval", 10, 1, 200);
    public static final ModConfigSpec.IntValue HARVESTER_BLOCKS_PER_WORK = BUILDER
            .comment("每次最多挖几块（默认 4，实际 = 4 + 转速/64）")
            .defineInRange("harvester.blocks_per_work", 4, 1, 256);

    /**
     * 腐蚀群系里的<b>水会变成腐蚀溶液</b>（老板 2026-10-24 定）。
     *
     * <p>群系 JSON 改不了流体，所以由服务端在玩家进入群系时，把附近的水就地换掉。</p>
     */
    public static final ModConfigSpec.BooleanValue CORROSION_WATER_TO_SOLUTION = BUILDER
            .comment("腐蚀群系里的水是否变成腐蚀溶液")
            .define("corrosion.water_to_solution", true);

    public static final ModConfigSpec.IntValue CORROSION_WATER_CONVERT_RADIUS = BUILDER
            .comment("换水的水平半径（格，默认 20）")
            .defineInRange("corrosion.water_convert_radius", 20, 4, 64);

    public static final ModConfigSpec.IntValue CORROSION_WATER_BLOCKS_PER_PASS = BUILDER
            .comment("每个区块每轮最多换多少格水（默认 256，调小更慢更自然）")
            .defineInRange("corrosion.water_blocks_per_pass", 256, 16, 16384);

    public static final ModConfigSpec.DoubleValue CORROSION_WATER_FILL_CHANCE = BUILDER
            .comment("每轮换掉多少比例的水（0.25 = 每轮 25%，约 5 轮铺满，边缘更自然）")
            .defineInRange("corrosion.water_fill_chance", 0.25D, 0.05D, 1.0D);

    public static final ModConfigSpec.IntValue CORROSION_WATER_CHUNKS_PER_PASS = BUILDER
            .comment("每次最多处理几个区块的水（默认 4；调大腐蚀海铺得更快）")
            .defineInRange("corrosion.water_convert_chunks", 4, 1, 64);

    public static final ModConfigSpec.IntValue CORROSION_WATER_CONVERT_INTERVAL = BUILDER
            .comment("多少 tick 换一次（默认 40 = 2 秒，调小更快更耗）")
            .defineInRange("corrosion.water_convert_interval", 40, 10, 600);

    /**
     * 免疫清单里的方块（矿物除外）会被溶液<b>缓慢变成酸蚀沉积物</b>（老板 2026-10-24）。
     */
    public static final ModConfigSpec.BooleanValue CORROSION_SEDIMENT_ENABLED = BUILDER
            .comment("溶液坑底是否缓慢\"长\"出酸蚀沉积物（在液体格里生成，不替换方块）")
            .define("corrosion.sediment_enabled", true);

    public static final ModConfigSpec.IntValue CORROSION_SEDIMENT_SECONDS = BUILDER
            .comment("每长一层沉积物需要多少秒（默认 20）")
            .defineInRange("corrosion.sediment_seconds", 15, 1, 3600);

    public static final ModConfigSpec.IntValue CORROSION_SEDIMENT_MIN_WALLS = BUILDER
            .comment("判定为\"坑底液体格\"所需的最少实心侧壁数（水平 4 面里，默认 3；2 = 连沟渠也长）")
            .defineInRange("corrosion.sediment_min_walls", 3, 1, 4);

    public static final ModConfigSpec.IntValue CORROSION_SEDIMENT_LAYER_MAX = BUILDER
            .comment("一层最多铺多少块（默认 512，防止从岸边一路铺满整片海）")
            .defineInRange("corrosion.sediment_layer_max", 512, 1, 16384);

    public static final ModConfigSpec.IntValue CORROSION_SEDIMENT_WALL_SEARCH = BUILDER
            .comment("判坑时每个方向最多找多少格墙（默认 8；坑越大要越大）")
            .defineInRange("corrosion.sediment_wall_search", 8, 1, 64);

    public static final ModConfigSpec.IntValue CORROSION_SEDIMENT_PER_SCAN = BUILDER
            .comment("每次扫描最多转变多少块为沉积物（默认 512，够铺满一整层）")
            .defineInRange("corrosion.sediment_blocks_per_scan", 512, 1, 8192);

    /**
     * 腐蚀液的<b>浮力</b>（相对水的倍数，老板 2026-10-24：水的一半）。
     *
     * <p>实现：在液体里时把<b>向上</b>的速度乘这个系数 —— 0.5 = 上浮只有水的一半，
     * 明显更"沉"；下沉速度不变。</p>
     */
    public static final ModConfigSpec.DoubleValue CORROSION_BUOYANCY = BUILDER
            .comment("腐蚀液浮力（相对水；0.5 = 一半，1.0 = 和水一样，0 = 完全上浮不起来）")
            .defineInRange("corrosion.buoyancy", 0.5D, 0.0D, 1.5D);

    /**
     * 腐蚀液里的<b>水下可见度</b>（相对水的倍数）。
     *
     * <p>原版水的可见距离是 {@code FogRenderer.WATER_FOG_DISTANCE = 96} 格。
     * 0.25 = 只有水的 1/4（24 格），也就是"比水低 3/4"。</p>
     */
    public static final ModConfigSpec.DoubleValue CORROSION_UNDERWATER_VISIBILITY = BUILDER
            .comment("腐蚀液水下可见度（相对水的倍数；0.25 = 水的 1/4 = 24 格）")
            .defineInRange("corrosion.underwater_visibility", 0.25D, 0.02D, 3.0D);

    /**
     * 世界方块腐蚀<b>每次最多消掉多少块</b>（老板 2026-10-24：写 4 会"一条一条消失"）。
     *
     * <p>调大 = 同时消失的范围更广；性能开销主要在掉落物与方块更新上。</p>
     */
    public static final ModConfigSpec.IntValue CORROSION_WORLD_BLOCKS_PER_SCAN = BUILDER
            .comment("腐蚀世界方块时每次扫描最多消掉多少块（默认 512；调小更慢更省）")
            .defineInRange("corrosion.world_blocks_per_scan", 512, 1, 8192);

    /** 玩家周围发现接触面的半径（生成出来的腐蚀海靠它尽快铺开） */
    public static final ModConfigSpec.IntValue CORROSION_DISCOVERY_RADIUS = BUILDER
            .comment("每秒在玩家周围多少格内发现新的接触面（0=关；生成出来的腐蚀海靠它快速铺开）")
            .defineInRange("corrosion.discovery_radius", 12, 0, 64);

    /** Sable 单方块质量 → 腐蚀秒数的映射区间 */
    public static final ModConfigSpec.DoubleValue CORROSION_MASS_FAST_EDGE = BUILDER
            .comment("Sable 单方块质量 <= 这个值 = 最快档（默认 0.5，Sable 的 #sable:light）")
            .defineInRange("corrosion.sable_mass_fast", 0.5D, 0.0D, 1000.0D);

    public static final ModConfigSpec.DoubleValue CORROSION_MASS_SLOW_EDGE = BUILDER
            .comment("Sable 单方块质量 >= 这个值 = 最慢档（默认 4.0，Sable 的 heavy 双台阶）")
            .defineInRange("corrosion.sable_mass_slow", 4.0D, 0.01D, 10000.0D);

    public static final ModConfigSpec.BooleanValue CORROSION_DEBUG_MASS = BUILDER
            .comment("调试：把世界方块腐蚀时读到的 Sable 质量打到日志（默认关）")
            .define("corrosion.debug_mass", false);

    /**
     * 含水方块（半砖/楼梯里的水或腐蚀液）本身能不能被腐蚀。
     *
     * <p>默认开：含水方块仍然是方块，泡在池子里就会被啃掉（连同里面的液体一起消失）。</p>
     */
    public static final ModConfigSpec.BooleanValue CORROSION_WATERLOGGED_BLOCKS = BUILDER
            .comment("含水的方块（半砖/楼梯里装水或腐蚀液）本身是否也会被腐蚀（默认开）")
            .define("corrosion.corrode_waterlogged_blocks", true);

    /**
     * 玩家泡进腐蚀液后获得「酸蚀」状态（老板 2026-10-24 定）。
     */
    public static final ModConfigSpec.BooleanValue CORROSION_PLAYER_EFFECT = BUILDER
            .comment("玩家泡在腐蚀液里时是否获得「酸蚀」状态（持续 1 分钟，牛奶洗不掉）")
            .define("corrosion.player_effect", true);

    /**
     * 泡进普通水里能不能洗掉「酸蚀」（老板 2026-10-24 定：可以）。
     *
     * <p>牛奶洗不掉，但清水能冲掉 —— 给玩家一个反制手段。</p>
     */
    public static final ModConfigSpec.BooleanValue CORROSION_WATER_CLEARS_EFFECT = BUILDER
            .comment("跳进水里是否解除「酸蚀」效果（默认开）")
            .define("corrosion.water_clears_effect", true);

    /**
     * 进入<b>腐蚀群系</b>就获得「酸蚀 I」（老板 2026-10-24 定）；浸入液体则是「酸蚀 II」。
     */
    public static final ModConfigSpec.BooleanValue CORROSION_BIOME_EFFECT = BUILDER
            .comment("进入腐蚀群系是否获得「酸蚀 I」")
            .define("corrosion.biome_effect", true);

    public static final ModConfigSpec.IntValue CORROSION_BIOME_EFFECT_SECONDS = BUILDER
            .comment("腐蚀群系给的「酸蚀 I」持续时间（秒，默认 10；在群系里会一直刷新）")
            .defineInRange("corrosion.biome_effect_seconds", 10, 1, 600);

    public static final ModConfigSpec.IntValue CORROSION_PLAYER_EFFECT_SECONDS = BUILDER
            .comment("「酸蚀」状态持续时间（秒，默认 60）")
            .defineInRange("corrosion.player_effect_seconds", 60, 1, 600);

    /**
     * 一个方块要被<b>几格</b>溶液贴着才开始腐蚀（默认 1）。
     *
     * <p>老板反馈"太敏感"之后的调节口：调到 2 表示只擦到一个面不算，
     * 至少两面被泡才腐蚀（浮在液面上通常只有底面，那就不会腐蚀了，按需选择）。</p>
     */
    public static final ModConfigSpec.IntValue CORROSION_MIN_CONTACT_FACES = BUILDER
            .comment("一个方块至少被几格溶液贴着才腐蚀（1 = 擦到就算；2 = 至少两面）")
            .defineInRange("corrosion.min_contact_faces", 1, 1, 6);

    /**
     * 溶蚀掉的方块<b>变成掉落物</b>（老板 2026-10-24 定，默认开）。
     *
     * <p>偷懒实现：从物理结构里删掉那一块之后，直接在它的<b>世界坐标</b>调
     * {@code Block.dropResources} —— 用原版掉落表，所以石头掉圆石、原木掉原木，
     * 不需要碰 Sable 的任何接口。</p>
     */
    public static final ModConfigSpec.BooleanValue CORROSION_DROP_ITEMS = BUILDER
            .comment("溶蚀掉的方块变成掉落物（关掉=什么都不掉）")
            .define("corrosion.drop_items", true);

    /**
     * 断裂机制（老板 2026-10-24 定）：方块泡够时间后先<b>从结构上断裂</b>成落沙实体，
     * 过 {@code corrosion.detach_ticks} 再消失 —— 比原地凭空消失有手感。
     */
    public static final ModConfigSpec.BooleanValue CORROSION_DETACH_ENABLED = BUILDER
            .comment("方块泡够时间后先断裂成落沙实体（关掉=原地直接消失）")
            .define("corrosion.detach_enabled", true);

    public static final ModConfigSpec.IntValue CORROSION_DETACH_TICKS = BUILDER
            .comment("断裂后多久消失（tick；20 = 1 秒）")
            .defineInRange("corrosion.detach_ticks", 20, 1, 200);

    /** 性能护栏 */
    public static final ModConfigSpec.IntValue CORROSION_MAX_SCAN_VOLUME = BUILDER
            .comment("单个物理结构的 AABB 体积超过这个数就跳过溶蚀（防止整座建筑变成物理结构时卡服）",
                    "代价 = 每次扫描要查这么多格的流体，结构大就调小；普通载具一般 1 万以内")
            .defineInRange("corrosion.max_scan_volume", 200000, 1000, 5000000);

    public static final ModConfigSpec.IntValue CORROSION_MAX_STRUCTURE_BLOCKS = BUILDER
            .comment("统计结构实心方块数的上限；超过就按最慢档处理（不再逐格数）")
            .defineInRange("corrosion.max_structure_blocks", 200000, 1000, 5000000);

    /** SPEC 必须在所有配置项之后（下面这行必须在最后） */
    public static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {
    }
}
