package com.deepspacedeployer.corrosion;

import com.deepspacedeployer.Config;
import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.fluid.CorrosiveFluid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * <b>世界方块</b>的溶蚀（老板 2026-10-24 定：全部主世界生效）。
 *
 * <h2>一轮扫描做四件事</h2>
 * <ol>
 *   <li>{@link #tickPlayers}：泡在液体里 → 给「酸蚀」，跳到水里 → 解除；</li>
 *   <li>{@link #tickItems}：泡在液体里的掉落物销毁（岩浆嗞啦声）；</li>
 *   <li>{@link #tickCandidates}：候选方块<b>统一累计计时</b>，到点的按预算消掉；</li>
 *   <li>{@link #discover}：玩家周围发现新的接触面（生成的腐蚀海靠它快速铺开）。</li>
 * </ol>
 *
 * <h2>计时规则（2026-10-24 改）</h2>
 * <p>按 <b>Sable 单方块质量</b>排序：质量越大越慢。质量 0.5（Sable 的 light）→ 2 秒，
 * 质量 4.0（heavy 双台阶）→ 8 秒，中间线性；拿不到质量时退回固定秒数。</p>
 *
 * <p>⚠️ 之前"一条一条消失"是两个原因：<b>每次只准消 4 块</b>（限流太小），
 * 以及候选集靠随机 tick 发现（一大片海会断断续续）。现在两者都改了。</p>
 */
public final class WorldCorrosion {

    private static final Map<ResourceKey<Level>, Set<BlockPos>> CANDIDATES = new HashMap<>();
    private static final Map<PosKey, Integer> PROGRESS = new HashMap<>();
    /** 可能长沉积物的"液体格"候选（坑底那层液体） */
    private static final Map<ResourceKey<Level>, Set<BlockPos>> SEDIMENT_CELLS = new HashMap<>();
    private static final Map<PosKey, Integer> SEDIMENT_TIMERS = new HashMap<>();
    private static final Map<java.util.UUID, Integer> ITEM_TIMERS = new HashMap<>();

    private record PosKey(ResourceKey<Level> dimension, BlockPos pos) {
    }

    private static final int MAX_PER_LEVEL = 120000;
    private static final int MAX_PROCESS_PER_PASS = 60000;

    // ---------------- 登记 ----------------

    public static void registerAround(Level level, BlockPos fluidPos) {
        registerFluidCell(level, fluidPos);
        if (!Config.CORROSION_WORLD_BLOCKS.get()) {
            return;
        }
        for (Direction dir : Direction.values()) {
            register(level, fluidPos.relative(dir));
        }
    }

    /** 登记一个"可能长沉积物的液体格" */
    public static void registerFluidCell(Level level, BlockPos pos) {
        if (level.isClientSide || !Config.CORROSION_SEDIMENT_ENABLED.get()) {
            return;
        }
        Set<BlockPos> set = SEDIMENT_CELLS.computeIfAbsent(level.dimension(), k -> new HashSet<>());
        if (set.size() < MAX_PER_LEVEL) {
            set.add(pos.immutable());
        }
    }

    public static void register(Level level, BlockPos pos) {
        if (level.isClientSide || pos == null || !Config.CORROSION_WORLD_BLOCKS.get()) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || isFluidBlock(state)) {
            return;
        }
        if (state.is(CorrosiveErosion.CORROSION_IMMUNE)) {
            return;                         // 免疫方块（含矿物）不参与溶蚀，也不再被替换
        }
        if (!Config.CORROSION_WATERLOGGED_BLOCKS.get() && !state.getFluidState().isEmpty()) {
            return;
        }
        Set<BlockPos> set = CANDIDATES.computeIfAbsent(level.dimension(), k -> new HashSet<>());
        if (set.size() >= MAX_PER_LEVEL) {
            return;
        }
        set.add(pos.immutable());
    }

    // ---------------- 每秒一次 ----------------

    public static void tick(MinecraftServer server, long now, int interval) {
        if (!Config.CORROSION_WORLD_BLOCKS.get()) {
            return;
        }
        int budget = Math.max(1, Config.CORROSION_WORLD_BLOCKS_PER_SCAN.get());
        for (ServerLevel level : server.getAllLevels()) {
            java.util.List<Entity> snapshot = snapshotEntities(level);
            tickPlayers(level, snapshot);
            tickItems(level, interval, snapshot);
            if (budget > 0) {
                budget = tickCandidates(level, interval, budget);
            }
            tickSediment(level, interval);
        }
        discover(server);
    }

    /** 统一累计计时 + 按预算消掉（先算完所有计时，再统一消，避免"一条一条"） */
    private static int tickCandidates(ServerLevel level, int interval, int budget) {
        Set<BlockPos> set = CANDIDATES.get(level.dimension());
        if (set == null || set.isEmpty()) {
            return budget;
        }
        List<BlockPos> due = new ArrayList<>();
        int processed = 0;
        Iterator<BlockPos> it = set.iterator();
        while (it.hasNext() && processed < MAX_PROCESS_PER_PASS) {
            BlockPos pos = it.next();
            processed++;
            PosKey key = new PosKey(level.dimension(), pos);
            if (!level.isLoaded(pos)) {
                it.remove();
                PROGRESS.remove(key);
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || isFluidBlock(state)) {
                it.remove();
                PROGRESS.remove(key);
                continue;
            }
            if (!touching(level, pos)) {
                it.remove();
                PROGRESS.remove(key);
                continue;
            }
            if (state.is(CorrosiveErosion.CORROSION_IMMUNE)) {
                it.remove();
                PROGRESS.remove(key);
                continue;
            }
            int need = needTicks(level, pos, state);
            if (PROGRESS.merge(key, interval, Integer::sum) >= need) {
                due.add(pos.immutable());
            }
        }

        int removed = 0;
        for (BlockPos pos : due) {
            if (removed >= budget) {
                break;                      // 超预算的下一轮继续（计时已经够了）
            }
            PosKey key = new PosKey(level.dimension(), pos);
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                set.remove(pos);
                PROGRESS.remove(key);
                continue;
            }
            BlockEntity blockEntity = level.getBlockEntity(pos);
            com.deepspacedeployer.fluid.CorrosiveFluidLog.get(level).clear(pos);
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            if (Config.CORROSION_DROP_ITEMS.get()) {
                try {
                    Block.dropResources(state, level, pos, blockEntity);
                } catch (Throwable t) {
                    Block.popResource(level, pos, new net.minecraft.world.item.ItemStack(state.getBlock()));
                }
            }
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
                    pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, 4, 0.3D, 0.3D, 0.3D, 0.0D);
            set.remove(pos);
            PROGRESS.remove(key);
            removed++;
        }

        return budget - removed;
    }

    /**
     * 腐蚀群系里的<b>水全部换成腐蚀溶液</b>（老板 2026-10-24 定）。
     *
     * <p>群系 JSON 没有"换流体"的能力，所以由服务端做：玩家站在腐蚀群系里时，
     * 每 {@code water_convert_interval} tick 把周围 {@code water_convert_radius} 格内
     * 的<b>水源</b>方块换成我们的溶液。玩家探索到哪，腐蚀海就蔓延到哪。</p>
     */
    /** 玩家周围发现接触面：生成出来的腐蚀海靠它在一个半径内快速铺开 */
    private static void discover(MinecraftServer server) {
        int radius = Config.CORROSION_DISCOVERY_RADIUS.get();
        if (radius <= 0) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            for (net.minecraft.server.level.ServerPlayer player : level.players()) {
                BlockPos center = player.blockPosition();
                for (int dx = -radius; dx <= radius; dx++) {
                    for (int dy = -radius; dy <= radius; dy++) {
                        for (int dz = -radius; dz <= radius; dz++) {
                            BlockPos pos = center.offset(dx, dy, dz);
                            if (!level.isLoaded(pos)) {
                                continue;
                            }
                            if (CorrosiveFluid.isCorrosive(level, pos)) {
                                registerAround(level, pos);
                            }
                        }
                    }
                }
            }
        }
    }

    /** 每个方块要泡多少 tick：按 Sable 单方块质量排序（0.5 → 2 秒，4.0 → 8 秒） */
    private static int needTicks(ServerLevel level, BlockPos pos, BlockState state) {
        int fastest = Config.CORROSION_SECONDS_FASTEST.get();
        int slowest = Config.CORROSION_SECONDS_SLOWEST.get();
        double mass = SableBlockMass.mass(level, pos, state);
        if (mass < 0.0D) {
            int fallback = isOurBlock(state) ? fastest : Config.CORROSION_WORLD_BLOCK_SECONDS.get();
            return Math.max(1, fallback) * 20;
        }
        if (Config.CORROSION_DEBUG_MASS.get()) {
            DeepSpaceDeployer.LOGGER.info("[腐蚀质量] {} {} mass={}", pos, state.getBlock(), mass);
        }
        double fast = Config.CORROSION_MASS_FAST_EDGE.get();
        double slow = Config.CORROSION_MASS_SLOW_EDGE.get();
        double t = slow > fast ? (mass - fast) / (slow - fast) : 0.5D;
        t = Math.max(0.0D, Math.min(1.0D, t));
        int seconds = (int) Math.round(fastest + (slowest - fastest) * t);
        return Math.max(1, seconds) * 20;
    }

    /**
     * 在<b>溶液底部的凹坑</b>里"长"出酸蚀沉积物（老板 2026-10-24 定）。
     *
     * <p><b>不是替换方块</b>，而是把坑底那一格<b>液体</b>变成沉积物：所以坑的墙体几何不变，
     * 沉积物一层层往上堆 —— 不会因为"坑底升高一格"就让判定失效。</p>
     *
     * <p>判定"坑底液体格"：</p>
     * <ol>
     *   <li>这一格是腐蚀液；</li>
     *   <li><b>正下方是实心方块</b>（地形底，或之前堆上去的沉积物）；</li>
     *   <li>水平 4 面里至少 {@code sediment_min_walls} 面是实心（= 被坑壁围住）。
     *       平坦海床上这一层液体的四邻也是液体 → 不算坑 → 不会长；</li>
     * </ol>
     * <p>堆满一层后，上面那层液体自动变成新的"坑底"，继续往上堆，直到堆到坑沿（
     * 四邻变成液体，条件不再成立）自然停下。</p>
     */
    private static void tickSediment(ServerLevel level, int interval) {
        if (!Config.CORROSION_SEDIMENT_ENABLED.get()) {
            return;
        }
        Set<BlockPos> set = SEDIMENT_CELLS.get(level.dimension());
        if (set == null || set.isEmpty()) {
            return;
        }
        int budget = Math.max(1, Config.CORROSION_SEDIMENT_PER_SCAN.get());
        int need = Math.max(1, Config.CORROSION_SEDIMENT_SECONDS.get()) * 20;
        // 收集要转换的格子 / 要出队的格子，等循环结束再动集合（否则 CME）
        List<BlockPos> toConvert = new ArrayList<>();
        List<BlockPos> toRemove = new ArrayList<>();
        int converted = 0;
        Iterator<BlockPos> it = set.iterator();
        while (it.hasNext() && converted < budget) {
            BlockPos seed = it.next();
            PosKey key = new PosKey(level.dimension(), seed);
            if (!level.isLoaded(seed) || !CorrosiveFluid.isCorrosive(level, seed)) {
                toRemove.add(seed);
                SEDIMENT_TIMERS.remove(key);
                continue;
            }
            if (!isPitBottom(level, seed)) {
                SEDIMENT_TIMERS.remove(key);    // 不是坑底：计时清零，等地形变化
                continue;
            }
            int elapsed = SEDIMENT_TIMERS.merge(key, interval, Integer::sum);
            if (elapsed < need) {
                continue;
            }
            SEDIMENT_TIMERS.remove(key);
            // ★ 到点：一次铺满这一层
            List<BlockPos> layer = collectLayer(level, seed);
            for (BlockPos pos : layer) {
                if (converted >= budget) {
                    break;
                }
                toConvert.add(pos);
                converted++;
            }
        }
        for (BlockPos pos : toRemove) {
            set.remove(pos);
        }
        int done = 0;
        for (BlockPos pos : toConvert) {
            if (!CorrosiveFluid.isCorrosive(level, pos)) {
                continue;
            }
            level.setBlock(pos, com.deepspacedeployer.registry.ModBlocks.ACID_SEDIMENT.get().defaultBlockState(), 3);
            SEDIMENT_TIMERS.remove(new PosKey(level.dimension(), pos));
            set.remove(pos);
            done++;
        }
        if (done > 0) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
                    toConvert.get(0).getX() + 0.5D, toConvert.get(0).getY() + 0.5D, toConvert.get(0).getZ() + 0.5D,
                    12, 0.8D, 0.4D, 0.8D, 0.0D);
            DeepSpaceDeployer.LOGGER.debug("[腐蚀] 沉积一层：{} 块", done);
        }

    }


    /**
     * 这个液体格算不算"坑底"。
     *
     * <p><b>难点</b>：只用"紧贴的 4 面是否实心"判断，坑心那几格四邻全是液体 → 判不出来，
     * 结果只有坑沿会长（就是老板说的"零星几个"）。所以改成<b>径向找墙</b>：
     * 往 4 个水平方向各走最多 {@code sediment_wall_search} 格，
     * 只要那一列在"本格高度或更高"处有实心方块，就算这个方向被墙挡住了。</p>
     *
     * <p>平坦海床：半径内四个方向都找不到高于本格的墙 → 不算坑；
     * 真正的凹坑：坑壁会在半径内被找到（坑越大半径要越大）。</p>
     */
    private static boolean isPitBottom(ServerLevel level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        if (below.isAir() || !below.getFluidState().isEmpty()) {
            return false;                   // 底下还是液体 → 没到底
        }
        if (below.is(com.deepspacedeployer.registry.ModBlocks.ACID_SEDIMENT.get())) {
            return false;                   // 已经是叠在沉积物上的格子 → 不再铺第二层
        }
        int walls = 0;
        for (Direction dir : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            if (hasWall(level, pos, dir)) {
                walls++;
            }
        }
        return walls >= Math.max(1, Config.CORROSION_SEDIMENT_MIN_WALLS.get());
    }

    /** 沿 dir 方向找"墙"：这一列在本格高度或更高处有实心方块（最多找 sediment_wall_search 格） */
    private static boolean hasWall(ServerLevel level, BlockPos pos, Direction dir) {
        int reach = Math.max(1, Config.CORROSION_SEDIMENT_WALL_SEARCH.get());
        for (int step = 1; step <= reach; step++) {
            BlockPos check = pos.relative(dir, step);
            if (!level.isLoaded(check)) {
                return true;                // 没加载就当被挡住，别把未加载区当坑
            }
            for (int up = 0; up <= 1; up++) {
                BlockState state = level.getBlockState(check.above(up));
                if (!state.isAir() && state.getFluidState().isEmpty()) {
                    return true;            // 这一列有实心（地形或上一层的沉积物）
                }
            }
        }
        return false;
    }

    /**
     * 从一个坑底种子格，<b>铺满整层</b>：同一高度上相邻的"液体 + 底下实心"格全部算进来。
     *
     * <p>因为坑底比周围地面低，BFS 横向走到坑壁自然停住；再用 {@code sediment_layer_max}
     * 兜底，防止从岸边一路铺到整片海。</p>
     */
    private static List<BlockPos> collectLayer(ServerLevel level, BlockPos seed) {
        int max = Math.max(1, Config.CORROSION_SEDIMENT_LAYER_MAX.get());
        List<BlockPos> out = new ArrayList<>();
        java.util.Set<BlockPos> seen = new HashSet<>();
        java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
        queue.add(seed);
        seen.add(seed);
        while (!queue.isEmpty() && out.size() < max) {
            BlockPos pos = queue.poll();
            if (!isLayerCell(level, pos)) {
                continue;
            }
            out.add(pos);
            for (Direction dir : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                BlockPos next = pos.relative(dir);
                if (seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        return out;
    }

    /** 这一格能不能算进"同一层"：是腐蚀液，且底下是实心 */
    private static boolean isLayerCell(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos) || !CorrosiveFluid.isCorrosive(level, pos)) {
            return false;
        }
        BlockState below = level.getBlockState(pos.below());
        if (below.isAir() || !below.getFluidState().isEmpty()) {
            return false;                  // 底下还是液体 → 没到底
        }
        // ★ 底下已经是沉积物 → 这一格是"堆上去的第二层"，不再铺（老板 2026-10-25：
        //   否则会一层层往上长，最后把海填平）
        return !below.is(com.deepspacedeployer.registry.ModBlocks.ACID_SEDIMENT.get());
    }

    /** 安全地把这一帧的实体拷一份出来（之后不再碰活集合） */
    private static java.util.List<Entity> snapshotEntities(ServerLevel level) {
        java.util.List<Entity> out = new ArrayList<>();
        try {
            for (Entity entity : level.getAllEntities()) {
                out.add(entity);
            }
        } catch (Throwable t) {
            DeepSpaceDeployer.LOGGER.warn("[腐蚀] 实体快照失败（本帧跳过）：{}", t.toString());
            out.clear();
        }
        return out;
    }

    /**
     * 给<b>所有生物</b>结算「酸蚀」：老板 2026-10-24 定。
     *
     * <ul>
     *   <li><b>浸入腐蚀液</b> → 酸蚀 <b>II</b>（伤害 2、移速 -30%）；</li>
     *   <li><b>身处腐蚀群系</b> → 酸蚀 <b>I</b>（伤害 1、移速 -15%）；</li>
     *   <li>玩家跳进普通水 → 解除（牛奶无效，见 AcidErosionEffect）。</li>
     * </ul>
     *
     * <p>生物（非玩家）只判定"浸入液体"这一条，避免刷怪塔里一堆怪莫名其妙中状态。</p>
     */
    private static void tickPlayers(ServerLevel level, java.util.List<Entity> snapshot) {
        if (!Config.CORROSION_PLAYER_EFFECT.get()) {
            return;
        }
        int immersedDuration = Math.max(1, Config.CORROSION_PLAYER_EFFECT_SECONDS.get()) * 20;
        int biomeDuration = Math.max(1, Config.CORROSION_BIOME_EFFECT_SECONDS.get()) * 20;
        boolean biomeEffect = Config.CORROSION_BIOME_EFFECT.get();

        for (Entity entity : snapshot) {
            if (!(entity instanceof net.minecraft.world.entity.LivingEntity living) || living.isRemoved()) {
                continue;
            }
            boolean immersed = CorrosiveFluid.isCorrosive(level, living.blockPosition())
                    || CorrosiveFluid.isCorrosive(level, BlockPos.containing(living.getEyePosition()));
            if (immersed) {
                living.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        com.deepspacedeployer.registry.ModEffects.ACID_EROSION,
                        immersedDuration, 1, false, true, true));      // II 级
                continue;
            }
            if (!(living instanceof net.minecraft.server.level.ServerPlayer player)) {
                continue;
            }
            // 玩家：群系 → I 级；泡水 → 解除
            if (biomeEffect
                    && Config.CORROSION_BIOME_EFFECT.get()
                    && level.getBiome(player.blockPosition()).is(com.deepspacedeployer.world.ModBiomes.CORROSION_WASTES)) {
                player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        com.deepspacedeployer.registry.ModEffects.ACID_EROSION,
                        biomeDuration, 0, false, true, true));         // I 级
                continue;
            }
            if (Config.CORROSION_WATER_CLEARS_EFFECT.get()
                    && player.isInWater()
                    && player.hasEffect(com.deepspacedeployer.registry.ModEffects.ACID_EROSION)) {
                player.removeEffect(com.deepspacedeployer.registry.ModEffects.ACID_EROSION);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6F, 1.2F);
            }
        }
    }

    /** 掉落物泡在溶液里会被销毁 */
    private static void tickItems(ServerLevel level, int interval, java.util.List<Entity> snapshot) {
        if (!Config.CORROSION_DESTROY_ITEMS.get()) {
            return;
        }
        int need = Math.max(1, Config.CORROSION_ITEM_DESTROY_SECONDS.get()) * 20;
        List<ItemEntity> items = new ArrayList<>();
        for (Entity entity : snapshot) {
            if (entity instanceof ItemEntity item && !item.isRemoved()) {
                items.add(item);
            }
        }
        for (ItemEntity item : items) {
            if (!CorrosiveFluid.isCorrosive(level, item.blockPosition())) {
                ITEM_TIMERS.remove(item.getUUID());
                continue;
            }
            if (ITEM_TIMERS.merge(item.getUUID(), interval, Integer::sum) < need) {
                continue;
            }
            ITEM_TIMERS.remove(item.getUUID());
            level.playSound(null, item.getX(), item.getY(), item.getZ(),
                    SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.6F, 0.9F + level.random.nextFloat() * 0.2F);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
                    item.getX(), item.getY() + 0.2D, item.getZ(), 6, 0.2D, 0.2D, 0.2D, 0.0D);
            item.discard();
        }
    }

    private static boolean touching(Level level, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            if (CorrosiveFluid.isCorrosive(level, pos.relative(dir))) {
                return true;
            }
        }
        return level instanceof ServerLevel serverLevel
                && com.deepspacedeployer.fluid.CorrosiveFluidLog.get(serverLevel).contains(pos);
    }

    /** 是不是流体方块（水/岩浆/我们的溶液方块）；含水方块不算 */
    private static boolean isFluidBlock(BlockState state) {
        return state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock;
    }

    private static boolean isOurBlock(BlockState state) {
        net.minecraft.resources.ResourceLocation id =
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id != null && DeepSpaceDeployer.MOD_ID.equals(id.getNamespace());
    }

    // ---------------- 诊断 ----------------

    public static String describe() {
        return "世界方块模式=" + (Config.CORROSION_WORLD_BLOCKS.get() ? "开" : "关")
                + "，每次最多消 " + Config.CORROSION_WORLD_BLOCKS_PER_SCAN.get() + " 块"
                + "，质量映射 " + Config.CORROSION_MASS_FAST_EDGE.get() + "→" + Config.CORROSION_SECONDS_FASTEST.get()
                + "s / " + Config.CORROSION_MASS_SLOW_EDGE.get() + "→" + Config.CORROSION_SECONDS_SLOWEST.get() + "s"
                + "，Sable 质量接口=" + (SableBlockMass.available() ? "有" : "无")
                + "，候选 " + candidateCount() + " 个，排队计时 " + PROGRESS.size() + " 个"
                + "，掉落物=" + (Config.CORROSION_DROP_ITEMS.get() ? "开" : "关")
                + "，销毁掉进液体的物品=" + (Config.CORROSION_DESTROY_ITEMS.get() ? "开" : "关")
                + "，含水方块也腐蚀=" + (Config.CORROSION_WATERLOGGED_BLOCKS.get() ? "开" : "关")
                + "，沉积物=" + (Config.CORROSION_SEDIMENT_ENABLED.get()
                        ? (Config.CORROSION_SEDIMENT_SECONDS.get() + "s/层，坑底液体格 " + sedimentCellCount() + " 个")
                        : "关");
    }

    public static int sedimentCellCount() {
        int n = 0;
        for (Set<BlockPos> set : SEDIMENT_CELLS.values()) {
            n += set.size();
        }
        return n;
    }

    public static int candidateCount() {
        int n = 0;
        for (Set<BlockPos> set : CANDIDATES.values()) {
            n += set.size();
        }
        return n;
    }

    public static void invalidate() {
        CANDIDATES.clear();
        PROGRESS.clear();
        ITEM_TIMERS.clear();
        SEDIMENT_CELLS.clear();
        SEDIMENT_TIMERS.clear();
    }

    private WorldCorrosion() {
    }
}
