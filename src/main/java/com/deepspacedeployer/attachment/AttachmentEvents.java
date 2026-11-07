package com.deepspacedeployer.attachment;

import com.deepspacedeployer.power.wire.WireKind;
import com.deepspacedeployer.registry.ModItems;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 配件系统的游戏内表现：贴/拆/接线 + 面板瞄准 + 服务端 tick + 进视野同步 + 调试命令。
 *
 * <h2>交互（老板定的）</h2>
 * <ul>
 *   <li><b>拿接点右键方块面</b> → 在那个面上贴一个接点（不占格子，方块本身不动）</li>
 *   <li><b>拿电线右键接点 A，再右键接点 B</b> → 连一根线（扣 1 根）</li>
 *   <li><b>潜行 + 右键接点</b> → 拆掉这个接点（连带它所有的线）</li>
 *   <li><b>拿镐子/扳手/空手左键接点</b> → 只拆接点，不挖宿主方块</li>
 * </ul>
 *
 * <p>⚠️ 接点没有方块，所以原版的 {@code BlockState#getShape} 里没有它 —— 瞄准全靠
 * {@link Attachments#findTargeted} 自己算，命中之后要把事件<b>取消掉</b>，
 * 否则宿主方块自己的交互（开 GUI、放方块、被挖）也会跟着触发。</p>
 */
public final class AttachmentEvents {

    /** 服务端：谁点了第一个接点、在等第二个 */
    private static final Map<UUID, AttachmentKey> PENDING = new HashMap<>();

    private AttachmentEvents() {
    }

    public static void register(IEventBus bus) {
        bus.addListener(AttachmentEvents::onRightClickBlock);
        bus.addListener(AttachmentEvents::onLeftClickBlock);
        bus.addListener(AttachmentEvents::onLevelTick);
        bus.addListener(AttachmentEvents::onChunkWatch);
        bus.addListener(AttachmentEvents::onChunkUnload);
        bus.addListener(AttachmentEvents::onPlayerLogout);
        bus.addListener(AttachmentEvents::onRegisterCommands);
    }

    // ---------------- 右键：贴接点 / 接线 / 拆 ----------------

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Level level = event.getLevel();
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        AttachmentKey targeted = Attachments.findTargeted(level, player);

        if (targeted != null) {
            boolean handled = handleOnAttachment(level, player, stack, targeted);
            if (handled) {
                // 吃掉这次右键：别让宿主方块也跟着响应
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
            }
            return;
        }

        if (!stack.is(ModItems.WIRE_CONNECTOR.get())) {
            return;
        }
        // 贴一个新接点：宿主 = 右键打到的那个方块本身，面 = 打到的那一面
        Direction face = event.getFace();
        if (face == null) {
            return;
        }
        if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
            AttachmentKey key = new AttachmentKey(event.getPos(), face);
            if (AttachmentStore.get(serverLevel).has(key)) {
                actionBar(player, Component.translatable("msg.deepspacedeployer.attachment_occupied"));
            } else {
                Attachments.put(serverLevel, key, new Attachment(AttachmentType.WIRE_CONNECTOR));
                if (!player.isCreative()) {
                    stack.shrink(1);
                }
                actionBar(player, Component.translatable("msg.deepspacedeployer.attachment_placed"));
            }
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** 准星正对某个接点时的处理。返回 true = 这次右键归我们管。 */
    private static boolean handleOnAttachment(Level level, Player player, ItemStack stack,
                                              AttachmentKey key) {
        WireKind wire = WireKind.ofItem(stack);
        if (level.isClientSide) {
            // 客户端只负责"吃掉事件"，真正的改动在服务端
            return wire != null || player.isShiftKeyDown() || stack.isEmpty();
        }
        ServerLevel serverLevel = (ServerLevel) level;

        if (player.isShiftKeyDown()) {
            Attachments.remove(serverLevel, key);
            if (!player.isCreative()) {
                net.minecraft.world.level.block.Block.popResource(level, key.pos(),
                        new ItemStack(ModItems.WIRE_CONNECTOR.get()));
            }
            PENDING.remove(player.getUUID());
            actionBar(player, Component.translatable("msg.deepspacedeployer.attachment_removed"));
            return true;
        }
        if (wire == null) {
            actionBar(player, Component.translatable("msg.deepspacedeployer.wire_hint"));
            return true;                                  // 吃掉，别让宿主机器开 GUI
        }
        AttachmentKey pending = PENDING.get(player.getUUID());
        if (pending == null) {
            PENDING.put(player.getUUID(), key);
            actionBar(player, Component.translatable("msg.deepspacedeployer.wire_selected"));
            return true;
        }
        if (pending.equals(key)) {
            PENDING.remove(player.getUUID());
            actionBar(player, Component.translatable("msg.deepspacedeployer.wire_cancelled"));
            return true;
        }
        if (Attachments.get(level, pending) == null) {
            PENDING.put(player.getUUID(), key);
            actionBar(player, Component.translatable("msg.deepspacedeployer.wire_selected"));
            return true;
        }
        double distance = Math.sqrt(pending.pos().distSqr(key.pos()));
        if (distance > wire.maxDistance) {
            actionBar(player, Component.translatable("msg.deepspacedeployer.wire_too_far",
                    (int) wire.maxDistance));
            return true;
        }
        boolean newly = Attachments.link(serverLevel, pending, key, wire);
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        PENDING.remove(player.getUUID());
        actionBar(player, Component.translatable(newly
                        ? "msg.deepspacedeployer.wire_linked"
                        : "msg.deepspacedeployer.wire_upgraded",
                wire.displayName(), wire.fePerTick));
        return true;
    }

    // ---------------- 左键：只拆接点 ----------------

    private static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) {
            return;
        }
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (!canPickOff(stack)) {
            return;
        }
        AttachmentKey targeted = Attachments.findTargeted(event.getLevel(), player);
        if (targeted == null) {
            return;
        }
        if (!event.getLevel().isClientSide && event.getLevel() instanceof ServerLevel serverLevel) {
            Attachments.remove(serverLevel, targeted);
            if (!player.isCreative()) {
                net.minecraft.world.level.block.Block.popResource(event.getLevel(), targeted.pos(),
                        new ItemStack(ModItems.WIRE_CONNECTOR.get()));
            }
            PENDING.remove(player.getUUID());
            actionBar(player, Component.translatable("msg.deepspacedeployer.attachment_removed"));
        }
        event.setCanceled(true);                          // 别把宿主方块挖了
    }

    /**
     * 什么工具能"抠"下接点：空手、镐子、扳手。
     *
     * <p>扳手不做硬依赖（不 import Create 的物品类），用物品 id 里有没有 "wrench" 判
     * —— Create 的扳手就是 {@code create:wrench}，别的模组的扳手一般也这么起名。</p>
     */
    private static boolean canPickOff(ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        if (stack.is(net.minecraft.tags.ItemTags.PICKAXES)) {
            return true;
        }
        return stack.getItem().getDescriptionId().contains("wrench");
    }

    // ---------------- tick / 同步 ----------------

    private static void onLevelTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel serverLevel && !serverLevel.isClientSide) {
            Attachments.tick(serverLevel);
        }
    }

    private static void onChunkWatch(net.neoforged.neoforge.event.level.ChunkWatchEvent.Watch event) {
        Attachments.sendChunkTo(event.getLevel(), event.getPlayer(), event.getPos());
    }

    private static void onChunkUnload(net.neoforged.neoforge.event.level.ChunkEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            ClientAttachments.clearChunk(event.getChunk().getPos());
        }
    }

    private static void onPlayerLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING.remove(event.getEntity().getUUID());
    }

    // ---------------- 调试命令（也方便 RCON 测） ----------------

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("dshattach")
                .requires(source -> source.hasPermission(2));

        // /dshattach add <pos> <face>
        root.then(Commands.literal("add")
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("face", StringArgumentType.word())
                                .executes(ctx -> {
                                    ServerLevel level = ctx.getSource().getLevel();
                                    BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
                                    Direction face = parseFace(StringArgumentType.getString(ctx, "face"));
                                    if (face == null) {
                                        ctx.getSource().sendFailure(Component.literal("面只能是 up/down/north/south/east/west"));
                                        return 0;
                                    }
                                    AttachmentKey key = new AttachmentKey(pos, face);
                                    Attachments.put(level, key, new Attachment(AttachmentType.WIRE_CONNECTOR));
                                    ctx.getSource().sendSuccess(() -> Component.literal("已贴接点 " + key), true);
                                    return 1;
                                }))));

        // /dshattach remove <pos> <face>
        root.then(Commands.literal("remove")
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("face", StringArgumentType.word())
                                .executes(ctx -> {
                                    ServerLevel level = ctx.getSource().getLevel();
                                    BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
                                    Direction face = parseFace(StringArgumentType.getString(ctx, "face"));
                                    if (face == null) {
                                        ctx.getSource().sendFailure(Component.literal("面只能是 up/down/north/south/east/west"));
                                        return 0;
                                    }
                                    Attachments.remove(level, new AttachmentKey(pos, face));
                                    ctx.getSource().sendSuccess(() -> Component.literal("已拆接点 " + pos), true);
                                    return 1;
                                }))));

        // /dshattach link <posA> <faceA> <posB> <faceB> <thin|thick>
        root.then(Commands.literal("link")
                .then(Commands.argument("posA", BlockPosArgument.blockPos())
                        .then(Commands.argument("faceA", StringArgumentType.word())
                                .then(Commands.argument("posB", BlockPosArgument.blockPos())
                                        .then(Commands.argument("faceB", StringArgumentType.word())
                                                .then(Commands.argument("kind", StringArgumentType.word())
                                                        .executes(ctx -> {
                                                            ServerLevel level = ctx.getSource().getLevel();
                                                            Direction faceA = parseFace(StringArgumentType.getString(ctx, "faceA"));
                                                            Direction faceB = parseFace(StringArgumentType.getString(ctx, "faceB"));
                                                            if (faceA == null || faceB == null) {
                                                                ctx.getSource().sendFailure(Component.literal("面只能是 up/down/north/south/east/west"));
                                                                return 0;
                                                            }
                                                            AttachmentKey a = new AttachmentKey(
                                                                    BlockPosArgument.getLoadedBlockPos(ctx, "posA"), faceA);
                                                            AttachmentKey b = new AttachmentKey(
                                                                    BlockPosArgument.getLoadedBlockPos(ctx, "posB"), faceB);
                                                            WireKind kind = WireKind.byId(StringArgumentType.getString(ctx, "kind"));
                                                            boolean newly = Attachments.link(level, a, b, kind);
                                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                                    (newly ? "已连线 " : "已升级 ") + a + " <-> " + b
                                                                            + "（" + kind.id + "）"), true);
                                                            return 1;
                                                        })))))));

        // /dshattach list
        root.then(Commands.literal("list").executes(ctx -> {
            ServerLevel level = ctx.getSource().getLevel();
            var store = AttachmentStore.get(level);
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "本世界共 " + store.keys().size() + " 个配件"), false);
            store.entries().forEach((key, attachment) -> {
                StringBuilder line = new StringBuilder("  " + key + " " + attachment.type().id);
                for (Attachment.Link link : attachment.links()) {
                    line.append(" -> ").append(link.target()).append("(").append(link.kind().id).append(")");
                }
                ctx.getSource().sendSuccess(() -> Component.literal(line.toString()), false);
            });
            return 1;
        }));

        // /dshattach clear
        root.then(Commands.literal("clear").executes(ctx -> {
            ServerLevel level = ctx.getSource().getLevel();
            var store = AttachmentStore.get(level);
            int count = store.keys().size();
            for (AttachmentKey key : store.keys()) {
                store.remove(key);
            }
            ctx.getSource().sendSuccess(() -> Component.literal("已清掉 " + count + " 个配件（客户端刷新靠重新进视野）"), true);
            return 1;
        }));

        event.getDispatcher().register(root);
    }

    @Nullable
    private static Direction parseFace(String name) {
        for (Direction direction : Direction.values()) {
            if (direction.getName().equalsIgnoreCase(name)) {
                return direction;
            }
        }
        return switch (name.toLowerCase(java.util.Locale.ROOT)) {
            case "north" -> Direction.NORTH;
            case "south" -> Direction.SOUTH;
            case "east" -> Direction.EAST;
            case "west" -> Direction.WEST;
            case "up" -> Direction.UP;
            case "down" -> Direction.DOWN;
            default -> null;
        };
    }

    private static void actionBar(Player player, Component message) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.displayClientMessage(message, true);
        }
    }
}
