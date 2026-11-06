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
 * <h2>数值（2026-11-07 重算，为什么是这个数看下面的“闭环”一节）</h2>
 * <table border="1">
 *   <tr><th>项</th><th>值</th></tr>
 *   <tr><td>应力消耗</td><td>{@link #STRESS_PER_RPM} SU/RPM（256 RPM 时 131,072 SU）</td></tr>
 *   <tr><td>发电量</td><td>{@code 0.75 × |speed|} FE/t（256 RPM 时 192 FE/t）</td></tr>
 *   <tr><td>内部缓冲</td><td>{@link #ENERGY_CAPACITY} FE</td></tr>
 *   <tr><td>最大输出</td><td>{@link #MAX_OUTPUT} FE/t（四面合计）</td></tr>
 *   <tr><td>一台电动发动机能带</td><td>1024 ÷ 512 = <b>2 台</b></td></tr>
 *   <tr><td>闭环一圈</td><td>2 台 × 0.75 = 1.5 FE/t ÷ 发动机 2.5 FE/t = <b>只剩 60%（每圈亏 40%）</b></td></tr>
 * </table>
 *
 * <h2>闭环的正确算法（2026-11-07 修正，以前那套算错了）</h2>
 * <p>Create 的应力容量和应力消耗都是<b>每 RPM</b> 的量，真正结算时还要乘
 * {@code |speed|}（{@code getActualCapacityOf = capacity × |speed|}）。所以闭环比例<b>与转速无关</b>，
 * 只看“每 SU/RPM 能换多少 FE”：</p>
 * <pre>
 *   电动发动机： 1024 SU/RPM ÷ (40 FE/t ÷ 16 RPM = 2.5 FE/t 每 RPM) = 409.6（SU/RPM）/（FE/t）
 *   本发电机： 512 SU/RPM ÷ 0.75 FE/t 每 RPM = 682.7（SU/RPM）/（FE/t）
 * </pre>
 * <p>判断准则<b>只有一条</b>：发电机的 『SU·RPM 每 FE』必须 <b>&gt;</b> 发动机的
 * <b>409.6</b>（不是以前写的 25.6 —— 那个数字把发动机的 FE 当成了“每 tick”而不是
 * “每 tick 每 RPM”，算出来 45.5 &gt; 25.6 好像安全，实际上是 <b>9 倍永动</b>，
 * 老板实测“电表倒转”就是这个原因）。</p>
 *
 * <h2>铜线圈（装配系统）</h2>
 * <ul>
 *   <li><b>没装线圈 = 不接应力（{@code calculateStressApplied() == 0}）、不发电、转子不转</b></li>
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
     * <p>2026-11-07：192 → <b>512</b>。单台发电机变“重”了（一台电动发动机的容量
     * 1024 SU/RPM 恰好带 <b>2 台</b>），为的是让发电量不用砍到废铁就能把闭环做亏。
     * 理由见类注释里的“闭环的正确算法”。</p>
     */
    public static final float STRESS_PER_RPM = 512F;

    /**
     * 每 RPM 每 tick 发多少 FE。
     *
     * <p>2026-11-07：4.21875 → <b>0.75</b>。和上面的 512 SU/RPM 配起来，
     * 发电机的“SU·RPM 每 FE” = 682.7 &gt; 发动机的 409.6，闭环一圈只剩 60%。</p>
     */
    public static final double FE_PER_TICK_PER_RPM = 0.75D;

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

    /** 铜线圈装没装上（落盘；装了才接应力、才发电） */
    private boolean coil;
    /** 内部 FE 缓冲 */
    private int energy;
    /** 发电量的小数零头（0.75 FE/t 是小数，攒够 1 再进缓冲，长时间不丢速率） */
    private double genCarry;
    /** 这一 tick 已经放出去多少 FE（主推 + 外部来拉共用一个预算） */
    private int outputThisTick;

    /** 动画状态（{@link #ANIM_NONE} / {@link #ANIM_INSTALL} / {@link #ANIM_REMOVE}），只发给客户端，不落盘 */
    private int animId = ANIM_NONE;
    /** 动画结束的 tick（服务端），到了才把 {@link #coil} 落到 {@link #pendingCoil} */
    private long animEndTick;
    /** 动画结束后线圈要变成的状态 */
    private boolean pendingCoil;

    /** 闭环检测（网络里有我们的电动发动机 → 护目镜标红提醒） */
    private boolean closedLoop;

    /** 上一次成功推给客户端的电量 */
    private int syncedEnergy = -1;
    private long lastSyncTick = Long.MIN_VALUE;

    public GeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.GENERATOR.get(), pos, state);
    }

    // ---------------- 铜线圈 ----------------

    public boolean isCoilInstalled() {
        return this.coil;
    }

    /**
     * "拆掉这台机器的话，物品上应该记哪个线圈状态"。
     *
     * <p>动画播到一半被挖掉时用这个：拆动画中目标是"没线圈"（线圈已经先给玩家了），
     * 装动画中目标是"有线圈"（线圈已经在动画开始时扣掉了）—— 两边都不会刷出两份线圈。</p>
     */
    public boolean effectiveCoil() {
        return this.animId == ANIM_NONE ? this.coil : this.pendingCoil;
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
        if (this.coil == value) {
            return;
        }
        applyCoil(value);
    }

    private void applyCoil(boolean value) {
        this.coil = value;
        this.pendingCoil = value;
        this.animId = ANIM_NONE;
        setChanged();
        if (this.level != null && !this.level.isClientSide) {
            refreshStress();
            sendData();
        }
    }

    /**
     * 线圈状态变了，应力要跟着重算 —— <b>没线圈 = 不接应力</b>。
     *
     * <p>{@code KineticNetwork} 把每块从动件的 SU/RPM 缓存在 {@code members} 里，
     * 光让 {@link #calculateStressApplied()} 返回 0 网络是不知道的，必须
     * {@code updateStressFor(...)} 把新值塞回去（它内部会重算 currentStress 并 sync）。
     * 拿不到网络的（比如旁边根本没接传动轴）就什么都不用做。</p>
     */
    private void refreshStress() {
        if (this.level == null || this.level.isClientSide || !hasNetwork()) {
            return;
        }
        try {
            KineticNetwork network = getOrCreateNetwork();
            network.updateStressFor(this, calculateStressApplied());
        } catch (Throwable ignored) {
            // Create 版本差异兜底：下一 tick 的 networkDirty 也会重算一次，不至于卡死
        }
    }

    private void finishAnimationIfDue() {
        if (this.animId == ANIM_NONE || this.level == null) {
            return;
        }
        if (this.level.getGameTime() < this.animEndTick) {
            return;
        }
        this.animId = ANIM_NONE;          // 客户端收到 0 → 回到静止姿势（和动画最后一帧一致）
        if (this.pendingCoil != this.coil) {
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
        float impact = this.coil ? STRESS_PER_RPM : 0F;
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
        generate();
        pushToNeighbours();
        checkClosedLoop();
        syncEnergy();
    }

    /** 发电：{@code 0.75 × |speed|} FE/t 灌进缓冲（反转照常发电，取绝对值）。 */
    private void generate() {
        if (!this.coil) {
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
        if (!this.coil) {
            return 0;
        }
        return (int) Math.floor(FE_PER_TICK_PER_RPM * Math.abs(getSpeed()));
    }

    /**
     * 闭环提醒：本动能网络里同时挂着我们的电动发动机 → 1 FE 转一圈只剩 0.56 FE。
     *
     * <p>每秒查一次；只有服务端能查（客户端没有 {@code KineticNetwork} 对象），
     * 结果靠 NBT 同步给客户端。</p>
     */
    private void checkClosedLoop() {
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        if (this.level.getGameTime() % 20L != 0L || !hasNetwork()) {
            return;
        }
        boolean found = false;
        try {
            for (KineticBlockEntity other : getOrCreateNetwork().members.keySet()) {
                if (other instanceof ElectricEngineBlockEntity) {
                    found = true;
                    break;
                }
            }
        } catch (Throwable ignored) {
            found = false;
        }
        if (found != this.closedLoop) {
            this.closedLoop = found;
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
        // 落盘时写"动画结束后的状态"：装/拆动画播到一半被存档（区块卸载、自动保存）也不会把线圈弄丢
        tag.putBoolean("GeneratorCoil", clientPacket ? this.coil : effectiveCoil());
        tag.putInt("GeneratorEnergy", this.energy);
        if (clientPacket) {
            // 动画状态只发给客户端，不落盘：读档后应该回到静止姿势，别把 0.5 秒动画重播一遍
            tag.putInt("GeneratorAnim", this.animId);
            tag.putBoolean("GeneratorLoop", this.closedLoop);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        this.coil = tag.getBoolean("GeneratorCoil");
        this.pendingCoil = this.coil;
        this.energy = Math.max(0, Math.min(ENERGY_CAPACITY, tag.getInt("GeneratorEnergy")));
        this.animId = clientPacket ? tag.getInt("GeneratorAnim") : ANIM_NONE;
        this.closedLoop = tag.getBoolean("GeneratorLoop");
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
        tooltip.add(Component.translatable(this.coil
                        ? "deepspacedeployer.goggles.generator_coil_on"
                        : "deepspacedeployer.goggles.generator_coil_off")
                .withStyle(this.coil ? ChatFormatting.GOLD : ChatFormatting.DARK_RED));
        if (this.closedLoop) {
            tooltip.add(Component.translatable("deepspacedeployer.goggles.generator_closed_loop")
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
            return state.setAndContinue(this.coil ? IDLE_COIL_ANIM : IDLE_EMPTY_ANIM);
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
