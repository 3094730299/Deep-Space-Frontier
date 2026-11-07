package com.deepspacedeployer.power.wire;

import com.deepspacedeployer.registry.ModBlockEntities;
import com.deepspacedeployer.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 接点的方块实体：存"这个接点连了哪几个接点"，并且每 tick 沿每条线搬电。
 *
 * <h2>换电方式（老板定的）</h2>
 * <p>接点自己<b>不带储能</b>，它只负责把电从"背后那个方块"（= {@code pos.relative(FACING)}）
 * 导到线的另一头那个方块。所以发电机/蓄电池贴在哪个面都行，接点会自动去它们的 capability 里抽。</p>
 *
 * <h2>为什么不会两头各搬一次</h2>
 * <p>一条线有两个接点，两端都会 tick。这里规定<b>只有坐标较小（{@code BlockPos.compareTo < 0}）
 * 的那端发起搬运</b>，等于每条线每 tick 只结算一次，不会来回抖。</p>
 *
 * <h2>往哪边搬</h2>
 * <p>只看"哪边存得多"：从存得多的一头抽、塞进少的一头；而且必须"能抽 / 能收"才动
 * （{@code canExtract} / {@code canReceive}），所以两块电池之间就是往平了搬，不会震荡。</p>
 */
public class WireConnectorBlockEntity extends BlockEntity {

    /** 一条线的另一端（只存位置，档位一起存） */
    public record Link(BlockPos target, WireKind kind) {
    }

    private static final String LINKS_KEY = "Links";
    private static final String POS_KEY = "pos";
    private static final String KIND_KEY = "kind";

    private final List<Link> links = new ArrayList<>();

    public WireConnectorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_CONNECTOR.get(), pos, state);
    }

    public List<Link> links() {
        return this.links;
    }

    /** 背后那个方块（被贴的方块）。 */
    public BlockPos hostPos() {
        BlockState state = getBlockState();
        Direction facing = state.hasProperty(WireConnectorBlock.FACING)
                ? state.getValue(WireConnectorBlock.FACING)
                : Direction.DOWN;
        return this.worldPosition.relative(facing);
    }

    // ---------------- 连线增删 ----------------

    /** 已经连着这个接点吗？ */
    public boolean isLinkedTo(BlockPos other) {
        for (Link link : this.links) {
            if (link.target().equals(other)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 建立连线（两端都记）。
     *
     * @return {@code true} 说明是新建的；{@code false} 说明原来就有、这次只是把线加粗了
     */
    public boolean connect(@Nullable WireConnectorBlockEntity other, WireKind kind) {
        if (other == null || this.level == null || this.level.isClientSide) {
            return false;
        }
        boolean newly = !isLinkedTo(other.worldPosition);
        if (newly) {
            this.links.add(new Link(other.worldPosition, kind));
        } else {
            replaceKind(other.worldPosition, kind);
        }
        if (!other.isLinkedTo(this.worldPosition)) {
            other.links.add(new Link(this.worldPosition, kind));
        } else {
            other.replaceKind(this.worldPosition, kind);
        }
        this.sync();
        other.sync();
        return newly;
    }

    private void replaceKind(BlockPos target, WireKind kind) {
        for (int i = 0; i < this.links.size(); i++) {
            if (this.links.get(i).target().equals(target)) {
                this.links.set(i, new Link(target, kind));
                return;
            }
        }
    }

    /** 断掉一条线（只断这一端；对端由 {@link #disconnectBoth} 负责）。 */
    public void removeLink(BlockPos target) {
        if (this.links.removeIf(link -> link.target().equals(target))) {
            this.sync();
        }
    }

    /** 断掉两端（拆接点 / 手动断线时用）。 */
    public void disconnectBoth(BlockPos target) {
        removeLink(target);
        if (this.level == null || this.level.isClientSide || !this.level.isLoaded(target)) {
            return;
        }
        if (this.level.getBlockEntity(target) instanceof WireConnectorBlockEntity other) {
            other.removeLink(this.worldPosition);
        }
    }

    /** 拆这个接点前，把它所有的线在对端也删掉。 */
    public void disconnectAll() {
        for (Link link : List.copyOf(this.links)) {
            disconnectBoth(link.target());
        }
        this.links.clear();
    }

    private void sync() {
        setChanged();
        if (this.level != null && !this.level.isClientSide) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    // ---------------- 搬电 ----------------

    public void tick() {
        if (this.level == null || this.level.isClientSide || this.links.isEmpty()) {
            return;
        }
        for (Link link : List.copyOf(this.links)) {
            if (this.worldPosition.compareTo(link.target()) >= 0) {
                continue;                     // 只让坐标小的那头发起，避免同一根线两端各搬一次
            }
            transfer(link);
        }
    }

    private void transfer(Link link) {
        Level level = this.level;
        if (level == null || !level.isLoaded(link.target())) {
            return;
        }
        if (!(level.getBlockEntity(link.target()) instanceof WireConnectorBlockEntity other)) {
            return;
        }
        IEnergyStorage from = hostStorage(this);
        IEnergyStorage to = hostStorage(other);
        if (from == null || to == null) {
            return;
        }
        int budget = link.kind().fePerTick;
        if (canMove(from, to) && from.getEnergyStored() > to.getEnergyStored()) {
            move(from, to, budget);
        } else if (canMove(to, from) && to.getEnergyStored() > from.getEnergyStored()) {
            move(to, from, budget);
        }
    }

    private static boolean canMove(IEnergyStorage from, IEnergyStorage to) {
        return from.canExtract() && to.canReceive();
    }

    /** 先模拟再真搬，别白扣。 */
    private static void move(IEnergyStorage from, IEnergyStorage to, int budget) {
        int want = Math.min(budget, from.getEnergyStored());
        if (want <= 0) {
            return;
        }
        int simulated = from.extractEnergy(want, true);
        if (simulated <= 0) {
            return;
        }
        int accepted = to.receiveEnergy(simulated, true);
        if (accepted <= 0) {
            return;
        }
        int real = from.extractEnergy(accepted, false);
        if (real > 0) {
            to.receiveEnergy(real, false);
        }
    }

    /** 背后那个方块在这一面的 FE capability。 */
    @Nullable
    private static IEnergyStorage hostStorage(WireConnectorBlockEntity connector) {
        Level level = connector.level;
        if (level == null) {
            return null;
        }
        BlockState state = connector.getBlockState();
        if (!state.hasProperty(WireConnectorBlock.FACING)) {
            return null;
        }
        Direction facing = state.getValue(WireConnectorBlock.FACING);
        BlockPos host = connector.worldPosition.relative(facing);
        if (!level.isLoaded(host)) {
            return null;
        }
        return level.getCapability(Capabilities.EnergyStorage.BLOCK, host, facing.getOpposite());
    }

    // ---------------- NBT / 同步 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        writeLinks(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        readLinks(tag);
    }

    private void writeLinks(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Link link : this.links) {
            CompoundTag entry = new CompoundTag();
            // ⚠️ 存成 long（BlockPos.asLong），NBT 里一格数字，别手搓 X/Y/Z 三个键
            entry.putLong(POS_KEY, link.target().asLong());
            entry.putString(KIND_KEY, link.kind().id);
            list.add(entry);
        }
        tag.put(LINKS_KEY, list);
    }

    private void readLinks(CompoundTag tag) {
        this.links.clear();
        ListTag list = tag.getList(LINKS_KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            BlockPos target = BlockPos.of(entry.getLong(POS_KEY));
            this.links.add(new Link(target, WireKind.byId(entry.getString(KIND_KEY))));
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        readLinks(tag);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection net,
                             net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket packet,
                             HolderLookup.Provider registries) {
        CompoundTag tag = packet.getTag();
        if (tag != null) {
            readLinks(tag);
        }
    }

    /** 拆掉方块实体时把对端的线也删掉（不然对面会留一条指向空气的线）。 */
    @Override
    public void setRemoved() {
        if (this.level != null && !this.level.isClientSide) {
            disconnectAll();
        }
        super.setRemoved();
    }

    /** 给渲染器/命令调试用：接点朝向（指向被贴的方块）。 */
    public Direction facing() {
        BlockState state = getBlockState();
        return state.hasProperty(WireConnectorBlock.FACING)
                ? state.getValue(WireConnectorBlock.FACING)
                : Direction.DOWN;
    }

    /** 便捷：这是不是我们的接点。 */
    public static boolean isConnector(BlockState state) {
        return state.is(ModBlocks.WIRE_CONNECTOR.get());
    }
}
