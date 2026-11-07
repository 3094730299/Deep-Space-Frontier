package com.deepspacedeployer.power;

import com.deepspacedeployer.registry.ModBlockEntities;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 基础电力发动机（Create 动能方块 + FE 电力）。
 *
 * <ul>
 *   <li>转速：初始 16，扳手每档 ±1，范围 0~256</li>
 *   <li>耗电：{@code fe/t = 40 × speed / 16}（40 = 电动马达同款，线性增加）</li>
 *   <li>应力：1024 SU（= 电动马达 1024）</li>
 *   <li>没电 → 不输出转速（0 RPM）</li>
 *   <li>六面都能接电（CC&amp;A 的电线、Mek 的电缆从任意一面贴上来都算）</li>
 * </ul>
 */
public class ElectricEngineBlockEntity extends GeneratingKineticBlockEntity
        implements EnergyBlockAccess, GeoAnimatable {

    private static final RawAnimation START_ANIM =
            RawAnimation.begin().then("启动", Animation.LoopType.HOLD_ON_LAST_FRAME);
    private static final RawAnimation STOP_ANIM =
            RawAnimation.begin().then("停机", Animation.LoopType.HOLD_ON_LAST_FRAME);

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    public static final int MIN_SPEED = 0;
    public static final int MAX_SPEED = 256;
    public static final int INITIAL_SPEED = 16;

    /** 16 RPM 时的耗电（= 电动马达的 40 FE/t） */
    public static final int BASE_FE_PER_TICK = 40;   // 原 400 → 80（÷5）→ 40（再砍一半）
    /** 内部缓存（256 RPM 满速下够撑约 400 秒） */
    public static final int ENERGY_CAPACITY = 256 * 1000;
    public static final int MAX_RECEIVE = 20000;

    private int speed = INITIAL_SPEED;
    private int energy;
    /** 上一 tick 有没有真的在转（有电 + 有转速） */
    private boolean running;

    /** 动画状态：0=没通过电（放置时，不播动画）/ 1=运转中 / 2=通过电又断了（播停机） */
    public static final int ANIM_IDLE = 0;
    public static final int ANIM_RUNNING = 1;
    public static final int ANIM_STOPPED = 2;
    private int animState = ANIM_IDLE;

    /** 扳手反转过的旋转方向 */
    private boolean reversed;

    /** 连续缺电的 tick 数：短暂缺电不停机（否则启动动画会被反复打断重播） */
    private int starvedTicks;
    private static final int STARVE_TOLERANCE = 10;


    /** 转速面板（Create 的 ScrollValueBehaviour） */
    private EngineSpeedBehaviour speedBehaviour;

    public ElectricEngineBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ELECTRIC_ENGINE.get(), pos, state);
    }

    @Override
    public void addBehaviours(java.util.List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        this.speedBehaviour = new EngineSpeedBehaviour(this, this);
        behaviours.add(this.speedBehaviour);
    }

    public int speed() {
        return this.speed;
    }

    /** 改转速：夹到 0~256，并通知 Create 网络重算 */
    public void setSpeed(int value) {
        int next = Math.max(MIN_SPEED, Math.min(MAX_SPEED, value));
        if (next == this.speed) {
            return;
        }
        this.speed = next;
        this.running = false;          // 下一 tick 重新判定
        this.updateGeneratedRotation();
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    /** 当前转速要吃多少 FE/t（向上取整） */
    public int fePerTick() {
        if (this.speed <= 0) {
            return 0;
        }
        return (int) Math.ceil(BASE_FE_PER_TICK * (double) this.speed / INITIAL_SPEED);
    }

    /** 调试/护目镜用：这一 tick 有没有真的在转 */
    public boolean isEngineRunning() {
        return this.running;
    }

    /** 给 Mekanism 兼容层用：直接设能量（夹到 0..容量） */
    public void setEnergyDirect(long value) {
        this.energy = (int) Math.max(0L, Math.min(ENERGY_CAPACITY, value));
        setChanged();
    }

    public int energy() {
        return this.energy;
    }

    // ---------------- GeckoLib ----------------

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "engine", 0, state -> {
            if (this.animState == ANIM_RUNNING) {
                return state.setAndContinue(START_ANIM);
            }
            if (this.animState == ANIM_STOPPED) {
                return state.setAndContinue(STOP_ANIM);
            }
            return PlayState.STOP;          // 放置但没通过电：保持默认姿势，不播动画
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    @Override
    public double getTick(Object animatable) {
        return this.level == null ? 0.0D : this.level.getGameTime();
    }

    // ---------------- Create 动能 ----------------

    @Override
    public float getGeneratedSpeed() {
        if (!this.running) {
            return 0F;
        }
        return this.speed * spinSign() * (this.reversed ? -1F : 1F);
    }

    /**
     * 输出方向：朝正半轴（北/东）为 +，朝负半轴（南/西）为 −。
     *
     * <p>这样同一根轴上反着放的两台引擎，Create 网络里的转速符号相反，
     * 连着的机械动力传动杆也就跟着反着转（视觉和动力学一致）。</p>
     */
    /** 当前是不是反转状态 */
    public boolean isReversed() {
        return this.reversed;
    }

    /** 扳手右键：翻转旋转方向（不需要改转速，也不会重置动画状态） */
    public void toggleReversed() {
        this.reversed = !this.reversed;
        this.updateGeneratedRotation();
        setChanged();
        if (this.level != null && !this.level.isClientSide) {
            this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 3);
        }
    }

    public float spinSign() {
        Direction facing;
        try {
            facing = this.getBlockState().getValue(com.deepspacedeployer.power.ElectricEngineBlock.FACING);
        } catch (Throwable t) {
            return 1F;
        }
        return facing.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1F : -1F;
    }

    @Override
    public float calculateAddedStressCapacity() {
        // 电动马达 1024 SU × 1
        return this.speed <= 0 ? 0F : 1024F;   // 原 10240 → 2048（÷5）→ 1024（再砍一半）
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level == null) {
            return;
        }
        int need = fePerTick();
        boolean wasRunning = this.running;
        if (this.speed <= 0) {
            this.running = false;
        } else if (need <= 0) {
            this.running = true;
        } else if (this.level.isClientSide) {
            // 客户端只按同步来的状态显示（能量 / 缺电计数 / 动画状态都由服务端算好再同步）
        } else {
            // 不够就先自己从贴着放的储电方块里抽（各家的蓄电池不一定愿意往侧面送，见方法注释）
            if (this.energy < need) {
                pullFromNeighbours(need);
            }
            if (this.energy >= need) {
                this.energy -= need;
                this.running = true;
                this.starvedTicks = 0;
            } else {
                // ⚠️ 2026-11-07：**付不起这一 tick 的账 → 这一 tick 就不输出转速**。
                //   以前这里是"连续缺电 STARVE_TOLERANCE(10) tick 才停机"，那 10 tick 是**白转**的；
                //   一旦轴线上挂着发电机（闭环），白转转出来的电又喂回发动机 → 永动机
                //   （老板实测："只要还剩一点电就变成永动机"，根因就是这段迟滞）。
                //   现在迟滞只留给**动画**（下面的 starvedTicks），绝不影响转速输出。
                this.running = false;
                this.starvedTicks = Math.min(STARVE_TOLERANCE, this.starvedTicks + 1);
            }
            setChanged();
        }
        if (wasRunning != this.running) {
            this.updateGeneratedRotation();
        }
        if (!this.level.isClientSide) {
            // 动画状态机（只在服务端算，客户端用同步来的 EngineAnim）：
            //   付了钱 → 运转中；断电超过迟滞 → 停机；放置（没通过电）保持 ANIM_IDLE
            if (this.running) {
                this.animState = ANIM_RUNNING;
            } else if ((this.speed <= 0 || this.starvedTicks >= STARVE_TOLERANCE)
                    && this.animState == ANIM_RUNNING) {
                this.animState = ANIM_STOPPED;
            }
        }
    }

    // ---------------- 电力（FE） ----------------

    /**
     * 主动取电：从六个邻居里"能被抽"的储电方块抽一点，攒够约 1 秒的用量。
     *
     * <p>为什么发动机要自己抽：别的模组的蓄电池不见得肯往侧面送电 —— 比如 CC&amp;A 的
     * 模块化蓄电池 {@code tickOutput} 只处理 {@code TOP}/{@code BOTTOM} 两个面，
     * 贴它侧面时它永远不会输出；但它的储能六面都能被外部抽取，所以这边主动取就通了。</p>
     *
     * <p>只在"电量不够这一 tick 的消耗"时才抽，攒到 {@code need × 20} 就停，不会把邻居抽干。</p>
     */
    private void pullFromNeighbours(int need) {
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        int target = Math.min(ENERGY_CAPACITY, need * 20);
        if (this.energy >= target) {
            return;
        }
        int want = Math.min(MAX_RECEIVE, target - this.energy);
        for (Direction side : Direction.values()) {
            if (want <= 0) {
                break;
            }
            BlockPos targetPos = this.worldPosition.relative(side);
            if (!this.level.isLoaded(targetPos)) {
                continue;
            }
            Direction face = side.getOpposite();
            int got = 0;
            IEnergyStorage source = this.level.getCapability(
                    Capabilities.EnergyStorage.BLOCK, targetPos, face);
            if (source != null && source.canExtract()) {
                got = source.extractEnergy(want, false);
            }
            if (got <= 0 && ModList.get().isLoaded("mekanism")) {
                got = MekEnergyCompat.pullFrom(this.level, targetPos, face, want);
            }
            if (got > 0) {
                this.energy = Math.min(ENERGY_CAPACITY, this.energy + got);
                want -= got;
            }
        }
    }

    public boolean isEnergySide(Direction side) {
        // 2026-11-05：供电面全部放开 —— 原来排除正面（"电力只从正面左边那一面输入"），
        // 结果贴在正面那块的电线/电缆查不到能量。现在六面都给。
        return true;
    }

    /** {@link EnergyBlockAccess} 的实现：和 {@link #isEnergySide} 同一个判断，别再写两套。 */
    @Override
    public boolean exposesEnergyTo(Direction side) {
        return isEnergySide(side);
    }

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        if (toReceive <= 0) {
            return 0;
        }
        int room = ENERGY_CAPACITY - this.energy;
        int accepted = Math.min(Math.min(toReceive, MAX_RECEIVE), room);
        if (accepted <= 0) {
            return 0;
        }
        if (!simulate) {
            this.energy += accepted;
            setChanged();
        }
        return accepted;
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        return 0;                     // 只进不出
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
        return false;
    }

    @Override
    public boolean canReceive() {
        return true;
    }

    /** 给能力注册用：只有那一面才暴露能量接口 */
    public IEnergyStorage energyStorage(Direction side) {
        return isEnergySide(side) ? this : null;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("EngineSpeed", this.speed);
        tag.putInt("EngineEnergy", this.energy);
        tag.putBoolean("EngineRunning", this.running);
        tag.putInt("EngineAnim", this.animState);
        tag.putBoolean("EngineReversed", this.reversed);

    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        this.speed = Math.max(MIN_SPEED, Math.min(MAX_SPEED,
                tag.contains("EngineSpeed") ? tag.getInt("EngineSpeed") : INITIAL_SPEED));
        this.energy = Math.max(0, Math.min(ENERGY_CAPACITY,
                tag.contains("EngineEnergy") ? tag.getInt("EngineEnergy") : 0));
        this.running = tag.getBoolean("EngineRunning");
        this.animState = tag.getInt("EngineAnim");
        this.reversed = tag.getBoolean("EngineReversed");
        if (this.speedBehaviour != null) {
            this.speedBehaviour.setValue(this.speed);
        }
    }

    /** 能力注册时用得到：别让编译器抱怨没被引用的常量 */
    public static int capacity() {
        return ENERGY_CAPACITY;
    }

    /** 能力注册用的类型引用（避免 ModCapabilities 里再 import 一遍） */
    public static net.neoforged.neoforge.capabilities.BlockCapability<IEnergyStorage, Direction> capability() {
        return Capabilities.EnergyStorage.BLOCK;
    }
}
