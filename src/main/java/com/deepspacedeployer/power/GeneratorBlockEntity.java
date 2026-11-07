package com.deepspacedeployer.power;

import com.deepspacedeployer.registry.ModBlockEntities;
import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;
import java.util.Locale;

/**
 * 基础发电机：把 Create 的动能换成 FE（{@link KineticBlockEntity} = 吃应力的从动件）。
 *
 * <h2>数值（2026-11-07 定稿：比 CC&amp;A 的交流发电机强一点，闭环仍亏 40%）</h2>
 * <table border="1">
 *   <tr><th>项</th><th>值</th><th>对照：CC&amp;A 交流发电机</th></tr>
 *   <tr><td>应力消耗</td><td>{@link #STRESS_PER_RPM} SU/RPM（256 RPM 时 262,144 SU）</td><td>64 SU/RPM</td></tr>
 *   <tr><td>发电量</td><td>{@code 1.5 × |speed|} FE/t（256 RPM 时 <b>384 FE/t</b>）</td><td>360 FE/t</td></tr>
 *   <tr><td>16 RPM 时</td><td>24 FE/t</td><td>22.5 FE/t</td></tr>
 *   <tr><td>内部缓冲</td><td>{@link #ENERGY_CAPACITY} FE</td><td>—</td></tr>
 *   <tr><td>最大输出</td><td>{@link #MAX_OUTPUT} FE/t（四面合计）</td><td>—</td></tr>
 *   <tr><td>一台电动发动机能带</td><td>1024 ÷ 1024 = <b>1 台</b></td><td>—</td></tr>
 *   <tr><td>闭环一圈</td><td>1 台 × 1.5 = 1.5 FE/t ÷ 发动机 2.5 FE/t = <b>60%（每圈亏 40%）</b></td><td>9 倍永动 ❌</td></tr>
 * </table>
 *
 * <h2>闭环的正确算法（2026-11-07 修正，以前那套算错了）</h2>
 * <p>Create 的应力容量和应力消耗都是<b>每 RPM</b> 的量，真正结算时还要乘
 * {@code |speed|}（{@code getActualCapacityOf = capacity × |speed|}）。所以闭环比例<b>与转速无关</b>，
 * 只看“每 SU/RPM 能换多少 FE”：</p>
 * <pre>
 *   电动发动机： 1024 SU/RPM ÷ (40 FE/t ÷ 16 RPM = 2.5 FE/t 每 RPM) = 409.6（SU/RPM）/（FE/t）
 *   本发电机： 1024 SU/RPM ÷ 1.5 FE/t 每 RPM = 682.7（SU/RPM）/（FE/t）
 * </pre>
 * <p>判断准则<b>只有一条</b>：发电机的 『SU·RPM 每 FE』必须 <b>&gt;</b> 发动机的
 * <b>409.6</b>（不是以前写的 25.6 —— 那个数字把发动机的 FE 当成了“每 tick”而不是
 * “每 tick 每 RPM”，算出来 45.5 &gt; 25.6 好像安全，实际上是 <b>9 倍永动</b>，
 * 老板实测“电表倒转”就是这个原因）。</p>
 * <p><b>想再调强弱时注意：这条比例是死的，能动的只是“一台发电机多大”。</b>
 * 应力 ÷ 每RPM发电量 必须一直是 <b>682.7</b>（= 409.6 × 1.667）：</p>
 * <pre>
 *   512 SU/RPM + 0.75 FE/t 每RPM → 192 FE/t @256（上一版，比 CC&amp;A 弱 → 老板不满意）
 *  1024 SU/RPM + 1.5  FE/t 每RPM → 384 FE/t @256（现版，一台电动发动机带一台）
 *  2048 SU/RPM + 3.0  FE/t 每RPM → 768 FE/t @256（两台阶梯：要两台发动机或更大的动能装置）
 * </pre>
 * <p>想“同样的 FE 但少吃应力”，只有一条路：把<b>发动机</b>的耗电提上去（它现在
 * 1024 SU/RPM 只卖 2.5 FE/t 每 RPM，太便宜），不能只动发电机。</p>
 *
 * <h2>铜线圈（装配系统）</h2>
 * <ul>
 *   <li><b>没装线圈 = 中间没有传动杆</b>：前后两面都<b>不接轴</b>（
 *       {@link GeneratorBlock#hasShaftTowards}）、不接应力（{@code calculateStressApplied() == 0}）、
 *       不发电、转子不转，整条轴线在它这里断开</li>
 *   <li>手持铜线圈右键 → 播 {@code 装} 动画（0.5 秒）→ 播完才真的"装上"</li>
 *   <li>扳手右键（不潜行）→ 播 {@code 拆} 动画 → 播完线圈进背包</li>
 *   <li>动画期间<b>锁交互</b>（{@link #isAnimationLocked()}），右键一律不响应</li>
 *   <li>静止姿势：{@code 已装} / {@code 未装} 两段单帧动画（新放下、区块重载时用）。
 *       别改成"渲染器里手动改骨骼"——那会和动画抢同一条骨骼通道</li>
 * </ul>
 */
public class GeneratorBlockEntity extends KineticBlockEntity implements EnergyBlockAccess, GeoAnimatable {

    // ---------------- 数值 ----------------

    /**
     * 应力消耗（SU/RPM）。
     *
     * <p>2026-11-07：192 → 512 → <b>1024</b>。发电量和应力<b>同比例</b>往上抬（见下面的常量），
     * 所以"每 SU 换多少 FE"不变、闭环仍亏 40%，抬的只是"一台发电机有多大"：
     * 现在一台电动发动机（1024 SU/RPM）刚好带一台，单台 384 FE/t @256 RPM。</p>
     */
    public static final float STRESS_PER_RPM = 1024F;

    /**
     * 每 RPM 每 tick 发多少 FE。
     *
     * <p>2026-11-07：4.21875 → 0.75 → <b>1.5</b>。和上面的 1024 SU/RPM 配起来，
     * 发电机的"SU·RPM 每 FE" = 682.7 &gt; 发动机的 409.6，闭环一圈仍是 60%。</p>
     */
    public static final double FE_PER_TICK_PER_RPM = 1.5D;

    /** 内部缓冲（与电动发动机同量级） */
    public static final int ENERGY_CAPACITY = 256_000;

    /** 最大输出（四面合计，与蓄电池一致） */
    public static final int MAX_OUTPUT = 2_000;

    /** 装 / 拆动画的长度：0.5 秒 = 10 tick */
    public static final int ANIM_TICKS = 10;
    /** 动画播完再多等 2 tick，让客户端那 0.5 秒真的播完，别被状态切换截断 */
    private static final int ANIM_MARGIN_TICKS = 2;

    public static final int ANIM_NONE = 0;
    public static final int ANIM_INSTALL = 1;
    public static final int ANIM_REMOVE = 2;

    /** 客户端同步节流：最快每 N tick 推一次（电量每 tick 都在变） */
    private static final int SYNC_INTERVAL = 10;
    /** 电量变化超过容量的 1/200 就提前同步一次，免得护目镜读数一格一格跳 */
    private static final int SYNC_THRESHOLD = ENERGY_CAPACITY / 200;

    // ---------------- 动画（GeckoLib） ----------------

    private static final RawAnimation INSTALL_ANIM =
            RawAnimation.begin().then("装", Animation.LoopType.HOLD_ON_LAST_FRAME);
    private static final RawAnimation REMOVE_ANIM =
            RawAnimation.begin().then("拆", Animation.LoopType.HOLD_ON_LAST_FRAME);
    /** 静止：装动画的最后一帧（线圈在位） */
    private static final RawAnimation IDLE_COIL_ANIM =
            RawAnimation.begin().then("已装", Animation.LoopType.HOLD_ON_LAST_FRAME);
    /** 静止：拆动画的最后一帧（没装线圈的样子） */
    private static final RawAnimation IDLE_EMPTY_ANIM =
            RawAnimation.begin().then("未装", Animation.LoopType.HOLD_ON_LAST_FRAME);

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    // ---------------- 状态 ----------------

    /*
     * ⚠️ 线圈状态不在这里，在 **方块状态** {@link GeneratorBlock#COIL} 里（因为它决定
     * 传动轴接不接）；读用 {@link #isCoilInstalled()}。
     */
    /** 内部 FE 缓冲 */
    private int energy;
    /** 发电量的小数零头（1.5 FE/t 是小数，攒够 1 再进缓冲，长时间不丢速率） */
    private double genCarry;
    /** 这一 tick 已经放出去多少 FE（主推 + 外部来拉共用一个预算） */
    private int outputThisTick;

    /** 动画状态（{@link #ANIM_NONE} / {@link #ANIM_INSTALL} / {@link #ANIM_REMOVE}），只发给客户端，不落盘 */
    private int animId = ANIM_NONE;
    /** 动画结束的 tick（服务端），到了才把 方块状态落到 {@link #pendingCoil} */
    private long animEndTick;
    /** 动画结束后线圈要变成的状态 */
    private boolean pendingCoil;

    /**
     * 这根轴是不是电马达驱动的（{@link FeLoopGuard#drivenByElectricMotor}，每 10 tick 查一次）。
     * 是的话<b>一度电都不发</b> —— 这是结构性断路，不靠数值算平衡。
     */
    private boolean motorDriven;
    private long motorGuardTick = -1000L;

    /** 上一次成功推给客户端的电量 */
    private int syncedEnergy = -1;
    private long lastSyncTick = Long.MIN_VALUE;

    public GeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.GENERATOR.get(), pos, state);
    }

    // ---------------- 铜线圈 ----------------

    public boolean isCoilInstalled() {
        // 优先读世界里的真实状态（BE 缓存的 blockState 可能被 setblock 之类改过而没刷新）；
        // 物品栗里的假方块实体没有 level，就用构造时给的状态
        BlockState state = this.level != null ? this.level.getBlockState(this.worldPosition) : getBlockState();
        return state.hasProperty(GeneratorBlock.COIL) && state.getValue(GeneratorBlock.COIL);
    }

    /**
     * "拆掉这台机器的话，物品上应该记哪个线圈状态"。
     *
     * <p>动画播到一半被挖掉时用这个：拆动画中目标是"没线圈"（线圈已经先给玩家了），
     * 装动画中目标是"有线圈"（线圈已经在动画开始时扣掉了）—— 两边都不会刷出两份线圈。</p>
     */
    public boolean effectiveCoil() {
        return this.animId == ANIM_NONE ? isCoilInstalled() : this.pendingCoil;
    }

    /** 动画正在播（0.5 秒）→ 这段时间不接受任何右键。 */
    public boolean isAnimationLocked() {
        return this.animId != ANIM_NONE;
    }

    /**
     * 开始播"装"或"拆"动画。
     *
     * <p>真正的状态在动画播完（{@link #finishAnimationIfDue()}）才落地，这样视觉和逻辑一致。</p>
     */
    public void startCoilAnimation(boolean installing) {
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        this.animId = installing ? ANIM_INSTALL : ANIM_REMOVE;
        this.pendingCoil = installing;
        this.animEndTick = this.level.getGameTime() + ANIM_TICKS + ANIM_MARGIN_TICKS;
        setChanged();
        sendData();
    }

    /** 放下 / 读档时直接给定线圈状态（不播动画）。 */
    public void setCoilInstalled(boolean value) {
        if (isCoilInstalled() == value) {
            return;
        }
        applyCoil(value);
    }

    /**
     * 线圈状态变了 → 翻方块状态（应力、轴的连接、客户端同步全跟着走）。
     *
     * <p>⚠️ 别再手写 {@code KineticNetwork.updateStressFor(...)} 那一套：现在线圈状态是方块状态，
     * {@link KineticBlockEntity#switchToBlockState} 会先摘网络 / {@code detachKinetics()} 断开，
     * 下一 tick 重新传播时 Create 自己会调 {@link #calculateStressApplied()} 把 512 / 0 算进去。</p>
     */
    private void applyCoil(boolean value) {
        this.pendingCoil = value;
        this.animId = ANIM_NONE;
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        BlockState state = getBlockState();
        if (state.hasProperty(GeneratorBlock.COIL) && state.getValue(GeneratorBlock.COIL) != value) {
            // ⚠️ 走 Create 自己的路子：因为 GeneratorBlock.areStatesKineticallyEquivalent() 对线圈状态返回 false，
            //    它会先把我们从网络里摘掉 + detachKinetics() 断开传播，再 setBlock，
            //    由 updateIndirectNeighbourShapes 标脏 → 下一 tick attachKinetics() 重新传播。
            //    （手写的话很容易漏掉断开，旁边那半条轴会保持旧转速）
            KineticBlockEntity.switchToBlockState(this.level, this.worldPosition,
                    state.setValue(GeneratorBlock.COIL, value));
            refreshBlockState();          // BE 缓存的 blockState 要跟上
            this.updateSpeed = true;      // 安全网：下一 tick 一定重新接一次
        }
        setChanged();
        sendData();
    }

    /**
     * 线圈状态被<b>外部</b>改了（指令 {@code setblock}、别的模组、结构生成…）时补一次动能重连。
     *
     * <p>我们自己的装/拆走 {@link KineticBlockEntity#switchToBlockState}，它内部已经
     * "摘网络 + detachKinetics"；这个方法给外部改动兜底，逻辑一样，重复调用是幂等的。</p>
     */
    public void onCoilStateChangedExternally() {
        this.pendingCoil = isCoilInstalled();
        this.animId = ANIM_NONE;
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        if (hasNetwork()) {
            getOrCreateNetwork().remove(this);
        }
        detachKinetics();
        removeSource();
        this.updateSpeed = true;              // 下一 tick 重新传播
        refreshBlockState();
        setChanged();
        sendData();
    }

    private void finishAnimationIfDue() {
        if (this.animId == ANIM_NONE || this.level == null) {
            return;
        }
        if (this.level.getGameTime() < this.animEndTick) {
            return;
        }
        this.animId = ANIM_NONE;          // 客户端收到 0 → 回到静止姿势（和动画最后一帧一致）
        if (this.pendingCoil != isCoilInstalled()) {
            applyCoil(this.pendingCoil);
        }
        setChanged();
        sendData();
    }

    // ---------------- Create 动能 ----------------

    /**
     * 应力消耗（SU/RPM）。<b>没装线圈返回 0</b>：不接应力、网络也不会为它扣容量。
     */
    @Override
    public float calculateStressApplied() {
        float impact = isCoilInstalled() ? STRESS_PER_RPM : 0F;
        this.lastStressApplied = impact;      // 护目镜 / 存档要用（父类字段）
        return impact;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level == null) {
            return;
        }
        this.outputThisTick = 0;              // 每 tick 重置输出预算
        if (this.level.isClientSide) {
            return;
        }
        finishAnimationIfDue();
        refreshMotorGuard();
        generate();
        pushToNeighbours();
        syncEnergy();
    }

    /** 发电：{@code 1.5 × |speed|} FE/t 灌进缓冲（反转照常发电，取绝对值）。 */
    private void generate() {
        if (this.motorDriven) {
            // 这根轴是电马达驱动的：不发电（否则就是“电 → 转 → 电”的永动）
            this.genCarry = 0.0D;
            return;
        }
        if (!isCoilInstalled()) {
            this.genCarry = 0.0D;
            return;
        }
        float speed = Math.abs(getSpeed());   // 过载时父类返回 0，跟着不发电
        if (speed <= 0F) {
            return;
        }
        if (this.energy >= ENERGY_CAPACITY) {
            this.genCarry = 0.0D;             // 满了就别攒零头，免得溢出后又突然吐一堆
            return;
        }
        this.genCarry += FE_PER_TICK_PER_RPM * speed;
        int add = (int) this.genCarry;
        if (add <= 0) {
            return;
        }
        this.genCarry -= add;
        this.energy = (int) Math.min(ENERGY_CAPACITY, (long) this.energy + add);
        setChanged();
    }

    /** 当前转速下每 tick 发多少 FE（护目镜显示用）。 */
    public int fePerTick() {
        if (this.motorDriven || !isCoilInstalled()) {
            return 0;
        }
        return (int) Math.floor(FE_PER_TICK_PER_RPM * Math.abs(getSpeed()));
    }

    /**
     * 每 10 tick 问一次 {@link FeLoopGuard}：这根轴的源头是不是电马达。
     *
     * <p>结果变了一起同步给客户端（护目镜要显示为什么不发电）。</p>
     */
    private void refreshMotorGuard() {
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        long now = this.level.getGameTime();
        if (now - this.motorGuardTick < 10L) {
            return;
        }
        if (!hasNetwork()) {
            // 看不到网络（刚放下去 / 网络正在重连）→ **保留上一次判定**，不要在断网的空档里放行一票电
            return;
        }
        this.motorGuardTick = now;
        boolean driven = FeLoopGuard.drivenByElectricMotor(this);
        if (driven != this.motorDriven) {
            this.motorDriven = driven;
            this.genCarry = 0.0D;
            setChanged();
            sendData();
        }
    }

    // ---------------- 电力（FE） ----------------

    /**
     * 传动轴面（正 / 背面）：和 {@code FACING} 同轴的那两面 —— 这两面不给电，只进动能。
     */
    public static boolean isShaftSide(BlockState state, Direction side) {
        if (side == null) {
            return false;
        }
        if (!(state.getBlock() instanceof GeneratorBlock)) {
            return false;
        }
        Direction facing = state.getValue(GeneratorBlock.HORIZONTAL_FACING);
        return side.getAxis() == facing.getAxis();
    }

    /** 输出面：<b>除了两个轴面以外的四面</b>（左右 + 上下）—— 老板 2026-11-06 要求两侧必须能出电。 */
    public static boolean isOutputSide(BlockState state, Direction side) {
        return side != null && !isShaftSide(state, side);
    }

    @Override
    public boolean exposesEnergyTo(Direction side) {
        return side == null || isOutputSide(getBlockState(), side);
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        if (toExtract <= 0) {
            return 0;
        }
        int budget = MAX_OUTPUT - this.outputThisTick;
        if (budget <= 0) {
            return 0;
        }
        int taken = Math.min(Math.min(toExtract, budget), this.energy);
        if (taken <= 0) {
            return 0;
        }
        if (!simulate) {
            this.energy -= taken;
            this.outputThisTick += taken;
            setChanged();
        }
        return taken;
    }

    /** 只出电，不收电（想储电请接基础蓄电池）。 */
    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        return 0;
    }

    /**
     * 主动往相邻的储电方块推电（<b>和蓄电池的"主动输出"同一个套路</b>）。
     *
     * <p>为什么光有 capability 不够：CC&amp;A 的连接器 / Mek 的线缆各有 Push/Pull 模式，
     * 配错了就是一瓦都不过去（老板实测反馈"两侧没法输出电力"）。这里干脆贴上来就给，
     * 贴着放一块蓄电池就能看到它在充电，不用配线。</p>
     *
     * <p>只从输出面（非轴面）推，总量仍然受 {@link #MAX_OUTPUT} 限制 ——
     * 和外部线缆来拉共用同一个 {@code outputThisTick} 预算。</p>
     */
    private void pushToNeighbours() {
        if (this.level == null || this.energy <= 0) {
            return;
        }
        int budget = MAX_OUTPUT - this.outputThisTick;
        for (Direction side : Direction.values()) {
            if (budget <= 0 || this.energy <= 0) {
                break;
            }
            if (!isOutputSide(getBlockState(), side)) {
                continue;
            }
            BlockPos target = this.worldPosition.relative(side);
            if (!this.level.isLoaded(target)) {
                continue;
            }
            int sent = pushTo(target, side.getOpposite(), Math.min(budget, this.energy));
            if (sent > 0) {
                this.energy -= sent;
                this.outputThisTick += sent;
                budget -= sent;
                setChanged();
            }
        }
    }

    /** 先查 NeoForge 的 FE 表，查不到再查 Mek 的（Mek 的机器/线缆只认自己那张表）。 */
    private int pushTo(BlockPos target, Direction face, int amount) {
        if (amount <= 0) {
            return 0;
        }
        IEnergyStorage sink = this.level.getCapability(Capabilities.EnergyStorage.BLOCK, target, face);
        if (sink != null && sink.canReceive()) {
            int accepted = sink.receiveEnergy(amount, false);
            if (accepted > 0) {
                return accepted;
            }
        }
        if (ModList.get().isLoaded("mekanism")) {
            return MekEnergyCompat.pushInto(this.level, target, face, amount);
        }
        return 0;
    }

    @Override
    public int getEnergyStored() {
        return this.energy;
    }

    @Override
    public int getMaxEnergyStored() {
        return ENERGY_CAPACITY;
    }

    @Override
    public boolean canExtract() {
        return true;
    }

    @Override
    public boolean canReceive() {
        return false;
    }

    @Override
    public void setEnergyDirect(long value) {
        int next = (int) Math.max(0L, Math.min(ENERGY_CAPACITY, value));
        if (next == this.energy) {
            return;
        }
        this.energy = next;
        setChanged();
    }

    public int energy() {
        return this.energy;
    }

    private void syncEnergy() {
        if (this.level == null || this.energy == this.syncedEnergy) {
            return;                          // 电量没变就别发包（护目镜读数够用就行）
        }
        long now = this.level.getGameTime();
        boolean far = Math.abs(this.energy - this.syncedEnergy) >= SYNC_THRESHOLD;
        if (far || now - this.lastSyncTick >= SYNC_INTERVAL) {
            this.lastSyncTick = now;
            this.syncedEnergy = this.energy;
            sendData();
        }
    }

    // ---------------- NBT ----------------

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        // 线圈状态存在**方块状态**里（随世界存档），这里不用再写一遍
        tag.putInt("GeneratorEnergy", this.energy);
        if (clientPacket) {
            // 动画状态只发给客户端，不落盘：读档后应该回到静止姿势，别把 0.5 秒动画重播一遍
            tag.putInt("GeneratorAnim", this.animId);
            tag.putBoolean("GeneratorMotorDriven", this.motorDriven);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        this.pendingCoil = isCoilInstalled();
        this.energy = Math.max(0, Math.min(ENERGY_CAPACITY, tag.getInt("GeneratorEnergy")));
        this.animId = clientPacket ? tag.getInt("GeneratorAnim") : ANIM_NONE;
        this.motorDriven = tag.getBoolean("GeneratorMotorDriven");
        this.genCarry = 0.0D;
        this.syncedEnergy = this.energy;
    }

    // ---------------- 护目镜 ----------------

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);      // 转速 / 应力那几行
        tooltip.add(Component.translatable("block.deepspacedeployer.generator")
                .withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.translatable("deepspacedeployer.goggles.generator_speed",
                        format((long) Math.abs(getSpeed())))
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("deepspacedeployer.goggles.generator_fe",
                        format(fePerTick()), format(MAX_OUTPUT))
                .withStyle(ChatFormatting.GREEN));
        tooltip.add(Component.translatable("deepspacedeployer.goggles.generator_buffer",
                        format(this.energy), format(ENERGY_CAPACITY))
                .withStyle(ChatFormatting.YELLOW));
        boolean coil = isCoilInstalled();
        tooltip.add(Component.translatable(coil
                        ? "deepspacedeployer.goggles.generator_coil_on"
                        : "deepspacedeployer.goggles.generator_coil_off")
                .withStyle(coil ? ChatFormatting.GOLD : ChatFormatting.DARK_RED));
        if (this.motorDriven) {
            tooltip.add(Component.translatable("deepspacedeployer.goggles.generator_motor_driven")
                    .withStyle(ChatFormatting.RED));
        }
        return true;
    }

    private static String format(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    // ---------------- GeckoLib ----------------

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "assembly", 0, state -> {
            if (this.animId == ANIM_INSTALL) {
                return state.setAndContinue(INSTALL_ANIM);
            }
            if (this.animId == ANIM_REMOVE) {
                return state.setAndContinue(REMOVE_ANIM);
            }
            // 静止姿势也走路动画：渲染器里手动改骨骼会和动画抢通道，别那么做
            return state.setAndContinue(isCoilInstalled() ? IDLE_COIL_ANIM : IDLE_EMPTY_ANIM);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    @Override
    public double getTick(Object animatable) {
        // 物品栏里的假方块实体没有 level：固定 0 tick，静止动画正好停在第一帧
        return this.level == null ? 0.0D : this.level.getGameTime();
    }
}
