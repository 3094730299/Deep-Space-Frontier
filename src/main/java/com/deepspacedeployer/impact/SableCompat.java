package com.deepspacedeployer.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

import java.util.List;
import java.util.function.Predicate;

/**
 * Bridges the drill to Sable's moving physics structures (used by Create:
 * Aeronautics). A motor bolted to a structure does not necessarily find its target in
 * the neighbouring cell: the structure may be rotated or hovering, so the block that is
 * "in front" in world space can live in the main level or in another structure.
 *
 * <p>Sable is a soft dependency. Nothing here touches a Sable class unless the mod is
 * present, so the drill keeps working without Aeronautics installed.
 */
public final class SableCompat {

    private static final boolean AVAILABLE = ModList.get().isLoaded("sable");

    /** Safety cap on how many block positions a single cross-structure scan may visit. */
    private static final int MAX_SCAN_VOLUME = 512;

    private SableCompat() {
    }

    public static boolean isAvailable() {
        return AVAILABLE;
    }

    /** True when the given position belongs to a physics structure rather than the main level. */
    public static boolean isInSubLevel(Level level, BlockPos pos) {
        if (!AVAILABLE) {
            return false;
        }
        try {
            return SableBridge.inSubLevel(level, pos);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** True when both positions live in the same physics structure. */
    public static boolean isSameStructure(Level level, BlockPos a, BlockPos b) {
        if (!AVAILABLE) {
            return false;
        }
        try {
            return SableBridge.sameStructure(level, a, b);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * True when the two positions are on the same physics body, counting the main level as one.
     *
     * <p>Two blocks standing in the hangar are on no body at all, but they are on the same one, and
     * a ship is allowed to be wired up before it is launched - the core simply has nothing to do
     * until there is a structure around it to compute for.
     */
    public static boolean isSameBody(Level level, BlockPos a, BlockPos b) {
        if (!AVAILABLE) {
            return true;
        }
        try {
            return SableBridge.sameBody(level, a, b);
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * Where a block inside a physics structure sits out in the world, or null when that position is
     * not part of one. A machine built into a structure keeps its own coordinates, so a saw on a
     * vehicle sees air where the tree it is driving through is standing; this maps back out to
     * world coordinates, the same transform the drill uses the other way round.
     */
    public static BlockPos localToWorld(Level level, BlockPos local) {
        if (!AVAILABLE) {
            return null;
        }
        try {
            return SableBridge.localToWorld(level, local);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Where a block's centre sits out in the world, whether it belongs to a structure or not. */
    public static net.minecraft.world.phys.Vec3 worldCenter(Level level, BlockPos pos) {
        if (!AVAILABLE) {
            return net.minecraft.world.phys.Vec3.atCenterOf(pos);
        }
        try {
            net.minecraft.world.phys.Vec3 world = SableBridge.worldCenter(level, pos);
            return world == null ? net.minecraft.world.phys.Vec3.atCenterOf(pos) : world;
        } catch (Throwable ignored) {
            return net.minecraft.world.phys.Vec3.atCenterOf(pos);
        }
    }

    /**
     * A world point expressed in the local frame of whatever structure holds {@code frame}, as an
     * offset from {@code frame}'s own centre. A cable's renderer draws in its block's frame, so the
     * far end has to be handed over in that frame no matter which structure it is bolted to; in the
     * main level the local frame is the world, so the offset is a plain subtraction.
     */
    public static net.minecraft.world.phys.Vec3 toLocalOffset(Level level, BlockPos frame,
                                                              net.minecraft.world.phys.Vec3 world) {
        if (!AVAILABLE) {
            return world.subtract(net.minecraft.world.phys.Vec3.atCenterOf(frame));
        }
        try {
            net.minecraft.world.phys.Vec3 local = SableBridge.toLocal(level, frame, world);
            return local == null
                    ? world.subtract(net.minecraft.world.phys.Vec3.atCenterOf(frame))
                    : local.subtract(net.minecraft.world.phys.Vec3.atCenterOf(frame));
        } catch (Throwable ignored) {
            return world.subtract(net.minecraft.world.phys.Vec3.atCenterOf(frame));
        }
    }

    /**
     * Collects breakable positions the impact face covers in world space, on top of the
     * plain neighbouring scan: terrain in the main level and blocks owned by other
     * structures. Positions returned live in {@code level}'s coordinate space. Blocks of
     * the structure the motor itself sits on are never returned.
     */
    public static void collectCrossStructureTargets(Level level, BlockPos planeCenter, Direction facing,
                                                    Predicate<BlockPos> breakable, List<BlockPos> out) {
        if (!AVAILABLE) {
            return;
        }
        try {
            SableBridge.collect(level, planeCenter, facing, breakable, out);
        } catch (Throwable ignored) {
            // A physics engine hiccup must never take the motor's tick down.
        }
    }

    /**
     * Kept in its own class so the JVM only resolves Sable's classes on the path where
     * Sable is actually installed.
     */
    private static final class SableBridge {

        static boolean inSubLevel(Level level, BlockPos pos) {
            return dev.ryanhcode.sable.Sable.HELPER.getContaining(level, pos) != null;
        }

        static boolean sameStructure(Level level, BlockPos a, BlockPos b) {
            var containing = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, a);
            return containing != null && containing == dev.ryanhcode.sable.Sable.HELPER.getContaining(level, b);
        }

        static boolean sameBody(Level level, BlockPos a, BlockPos b) {
            return dev.ryanhcode.sable.Sable.HELPER.getContaining(level, a)
                    == dev.ryanhcode.sable.Sable.HELPER.getContaining(level, b);
        }

        static net.minecraft.world.phys.Vec3 worldCenter(Level level, BlockPos local) {
            var structure = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, local);
            if (structure == null) {
                return net.minecraft.world.phys.Vec3.atCenterOf(local);
            }
            net.minecraft.world.phys.Vec3 centre = net.minecraft.world.phys.Vec3.atCenterOf(local);
            var box = new dev.ryanhcode.sable.companion.math.BoundingBox3d(
                    new net.minecraft.world.phys.AABB(centre, centre));
            box.transform(structure.logicalPose());
            return new net.minecraft.world.phys.Vec3(box.minX(), box.minY(), box.minZ());
        }

        static net.minecraft.world.phys.Vec3 toLocal(Level level, BlockPos frame,
                                                     net.minecraft.world.phys.Vec3 world) {
            var structure = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, frame);
            if (structure == null) {
                return null;
            }
            var box = new dev.ryanhcode.sable.companion.math.BoundingBox3d(
                    new net.minecraft.world.phys.AABB(world, world));
            box.transformInverse(structure.logicalPose());
            return new net.minecraft.world.phys.Vec3(box.minX(), box.minY(), box.minZ());
        }

        static BlockPos localToWorld(Level level, BlockPos local) {
            var structure = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, local);
            if (structure == null) {
                return null;
            }
            var box = new dev.ryanhcode.sable.companion.math.BoundingBox3d(
                    new net.minecraft.world.phys.AABB(local));
            box.transform(structure.logicalPose());
            return BlockPos.containing(box.minX(), box.minY(), box.minZ());
        }

        static void collect(Level level, BlockPos planeCenter, Direction facing,
                            Predicate<BlockPos> breakable, List<BlockPos> out) {
            var containing = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, planeCenter);

            var localBox = new dev.ryanhcode.sable.companion.math.BoundingBox3d(faceBox(planeCenter, facing));
            var worldBox = new dev.ryanhcode.sable.companion.math.BoundingBox3d(localBox);
            if (containing != null) {
                worldBox.transform(containing.logicalPose());
            }

            // Terrain in the main level.
            collectInBox(level, worldBox, null, breakable, out);

            // Blocks owned by other structures overlapping the same world-space volume.
            for (var other : dev.ryanhcode.sable.Sable.HELPER.getAllIntersecting(level, worldBox)) {
                if (other == containing) {
                    continue;
                }
                var otherLocal = new dev.ryanhcode.sable.companion.math.BoundingBox3d(worldBox);
                otherLocal.transformInverse(other.logicalPose());
                collectInBox(level, otherLocal, other, breakable, out);
            }
        }

        private static void collectInBox(Level level, dev.ryanhcode.sable.companion.math.BoundingBox3dc box,
                                         Object owner, Predicate<BlockPos> breakable, List<BlockPos> out) {
            int minX = (int) Math.floor(box.minX());
            int minY = (int) Math.floor(box.minY());
            int minZ = (int) Math.floor(box.minZ());
            int maxX = (int) Math.floor(box.maxX());
            int maxY = (int) Math.floor(box.maxY());
            int maxZ = (int) Math.floor(box.maxZ());

            long volume = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
            if (volume > MAX_SCAN_VOLUME) {
                return;
            }

            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        cursor.set(x, y, z);
                        if (!level.isLoaded(cursor)) {
                            continue;
                        }
                        // Only take blocks that really belong to the level or structure we are scanning,
                        // so the transformed boxes cannot pull in unrelated storage coordinates.
                        if (dev.ryanhcode.sable.Sable.HELPER.getContaining(level, cursor) != owner) {
                            continue;
                        }
                        BlockPos pos = cursor.immutable();
                        if (breakable.test(pos)) {
                            out.add(pos);
                        }
                    }
                }
            }
        }

        /** The 3x3 impact face, one block thick, centred on the drill tip's forward cell. */
        private static net.minecraft.world.phys.AABB faceBox(BlockPos planeCenter, Direction facing) {
            double x = planeCenter.getX();
            double y = planeCenter.getY();
            double z = planeCenter.getZ();
            return switch (facing.getAxis()) {
                case X -> new net.minecraft.world.phys.AABB(x, y - 1, z - 1, x + 1, y + 2, z + 2);
                case Y -> new net.minecraft.world.phys.AABB(x - 1, y, z - 1, x + 2, y + 1, z + 2);
                case Z -> new net.minecraft.world.phys.AABB(x - 1, y - 1, z, x + 2, y + 2, z + 1);
            };
        }
    }
}
