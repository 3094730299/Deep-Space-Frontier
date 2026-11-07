package com.deepspacedeployer.power.wire;

import com.deepspacedeployer.registry.ModBlockEntities;
import com.deepspacedeployer.registry.ModItems;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 电线接点（老板 2026-11-07：用"工厂仪表"那套连接方式，兼容 3 轴）。
 *
 * <h2>它是什么</h2>
 * <p>贴在任意方块<b>六个面</b>上的小接线柱（所以上下左右前后 = 3 轴都支持）。它自己不带储能，
 * 只把电从"背后那个方块"导到另一头的接点（见 {@link WireConnectorBlockEntity}）。</p>
 *
 * <h2>怎么用</h2>
 * <ol>
 *   <li>先拿<b>接点</b>贴在两个方块的面上（贴哪儿都行，被贴的方块不会被占）</li>
 *   <li>手拿<b>细电线 / 粗电线</b>右键接点 A，再右键接点 B → 连上一条线，扣 1 根线</li>
 *   <li>同一对再拿更粗的线点一次 = 升级成粗线</li>
 *   <li>潜行 + 空手右键（或潜行 + 扳手）= 拆掉这个接点（连带它所有的线）</li>
 * </ol>
 *
 * <p>⚠️ 位置：接点和拉杆一样，占的是<b>被贴方块旁边那一格空气</b>，不会覆盖机器本身；
 * 但它的碰撞箱很小（6×6 像素），所以<b>瞄得准就能直接点到它</b>去拆。</p>
 */
public class WireConnectorBlock extends Block implements EntityBlock, IWrenchable, IBE<WireConnectorBlockEntity> {

    /** 指向"被贴的方块"（= 玩家点击的那个面） */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final MapCodec<WireConnectorBlock> CODEC = simpleCodec(WireConnectorBlock::new);

    /** 每个朝向一个小盒子（6×6 像素、厚 4 像素，贴在朝外的那个面上） */
    private static final Map<Direction, VoxelShape> SHAPES = buildShapes();

    /** 服务端：谁已经点了第一个接点、等着点第二个（断开连接/下线就自然失效） */
    private static final Map<UUID, BlockPos> PENDING = new HashMap<>();

    public WireConnectorBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.DOWN));
    }

    private static Map<Direction, VoxelShape> buildShapes() {
        Map<Direction, VoxelShape> shapes = new HashMap<>();
        double lo = 5.0D / 16.0D;
        double hi = 11.0D / 16.0D;
        double depth = 4.0D / 16.0D;
        // FACING 指向被贴方块 → 小盒子贴在 FACING 的"反方向"那一面（也就是朝空气的那一面）
        shapes.put(Direction.DOWN, Shapes.box(lo, 1.0D - depth, lo, hi, 1.0D, hi));   // 贴在上面方块下面
        shapes.put(Direction.UP, Shapes.box(lo, 0.0D, lo, hi, depth, hi));           // 贴在下面方块上面
        shapes.put(Direction.NORTH, Shapes.box(lo, lo, 1.0D - depth, hi, hi, 1.0D)); // 贴在南边方块北面
        shapes.put(Direction.SOUTH, Shapes.box(lo, lo, 0.0D, hi, hi, depth));
        shapes.put(Direction.WEST, Shapes.box(1.0D - depth, lo, lo, 1.0D, hi, hi));
        shapes.put(Direction.EAST, Shapes.box(0.0D, lo, lo, depth, hi, hi));
        return Map.copyOf(shapes);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    // ---------------- 放置 / 依附 ----------------

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // 原版已经把 pos 挪到"被点方块的相邻格"了，getClickedFace() 就是被贴的那个面
        Direction face = context.getClickedFace();
        BlockState state = this.defaultBlockState().setValue(FACING, face.getOpposite());
        return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        BlockPos host = pos.relative(facing);
        return level.getBlockState(host).isFaceSturdy(level, host, facing.getOpposite());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     net.minecraft.world.level.LevelAccessor level, BlockPos pos,
                                     BlockPos neighborPos) {
        // 被贴的方块没了 → 自己也掉
        if (direction == state.getValue(FACING) && !canSurvive(state, level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.getOrDefault(state.getValue(FACING), Shapes.block());
    }

    /** 本体和电线都由方块实体渲染器画（{@code client/WireConnectorRenderer}） */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    // ---------------- 交互：接线 / 拆接点 ----------------

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
        WireKind kind = WireKind.ofItem(stack);
        if (kind == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;   // 别的物品照常（比如在旁边放方块）
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        UUID id = player.getUUID();
        BlockPos pending = PENDING.get(id);
        if (pending == null) {
            PENDING.put(id, pos);
            actionBar(player, Component.translatable("msg.deepspacedeployer.wire_selected"));
            return ItemInteractionResult.SUCCESS;
        }
        if (pending.equals(pos)) {
            PENDING.remove(id);
            actionBar(player, Component.translatable("msg.deepspacedeployer.wire_cancelled"));
            return ItemInteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pending) instanceof WireConnectorBlockEntity from)
                || !(level.getBlockEntity(pos) instanceof WireConnectorBlockEntity to)) {
            PENDING.put(id, pos);
            actionBar(player, Component.translatable("msg.deepspacedeployer.wire_selected"));
            return ItemInteractionResult.SUCCESS;
        }
        double distance = Math.sqrt(from.getBlockPos().distSqr(to.getBlockPos()));
        if (distance > kind.maxDistance) {
            actionBar(player, Component.translatable("msg.deepspacedeployer.wire_too_far",
                    (int) kind.maxDistance));
            return ItemInteractionResult.SUCCESS;      // 保留起点，换个近点的再接
        }
        boolean newly = from.connect(to, kind);
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        PENDING.remove(id);
        actionBar(player, Component.translatable(newly
                        ? "msg.deepspacedeployer.wire_linked"
                        : "msg.deepspacedeployer.wire_upgraded",
                kind.displayName(), kind.fePerTick));
        return ItemInteractionResult.SUCCESS;
    }

    /** 空手右键：潜行 = 拆接点；不潜行 = 提示怎么接线。 */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            if (player.isShiftKeyDown()) {
                detach(level, pos, state, player);
            } else {
                actionBar(player, Component.translatable("msg.deepspacedeployer.wire_hint"));
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** 扳手 + 潜行：拆接点（潜行时原版不会调 useItemOn，只会走到 IWrenchable 这里）。 */
    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        Player player = context.getPlayer();
        Level level = context.getLevel();
        if (player == null || !(level instanceof net.minecraft.server.level.ServerLevel)) {
            return InteractionResult.SUCCESS;
        }
        detach(level, context.getClickedPos(), state, player);
        return InteractionResult.SUCCESS;
    }

    private void detach(Level level, BlockPos pos, BlockState state, Player player) {
        PENDING.remove(player.getUUID());
        if (level.getBlockEntity(pos) instanceof WireConnectorBlockEntity connector) {
            connector.disconnectAll();          // 对端的线一起删
        }
        if (!player.isCreative()) {
            Block.popResource(level, pos, new ItemStack(ModItems.WIRE_CONNECTOR.get()));
        }
        level.removeBlock(pos, false);
        level.playSound(null, pos, state.getSoundType().getBreakSound(),
                net.minecraft.sounds.SoundSource.BLOCKS, 0.6F, 1.4F);
        actionBar(player, Component.translatable("msg.deepspacedeployer.wire_detached"));
    }

    private static void actionBar(Player player, Component message) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.displayClientMessage(message, true);
        }
    }

    // ---------------- 方块实体 ----------------

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireConnectorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                 BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;                        // 搬电只在服务端
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof WireConnectorBlockEntity connector) {
                connector.tick();
            }
        };
    }

    @Override
    public Class<WireConnectorBlockEntity> getBlockEntityClass() {
        return WireConnectorBlockEntity.class;
    }

    /** 供 {@link com.deepspacedeployer.registry.ModBlockEntities} 反查（IBE 习惯用法）。 */
    @Override
    public BlockEntityType<? extends WireConnectorBlockEntity> getBlockEntityType() {
        return ModBlockEntities.WIRE_CONNECTOR.get();
    }
}
