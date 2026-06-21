package org.sobadfish.guidelines.path;

import cn.nukkit.block.Block;
import cn.nukkit.block.BlockCobweb;
import cn.nukkit.block.BlockDoor;
import cn.nukkit.block.BlockGlassPane;
import cn.nukkit.block.BlockLadder;
import cn.nukkit.block.BlockMossCarpet;
import cn.nukkit.block.BlockSlab;
import cn.nukkit.block.BlockStairs;
import cn.nukkit.block.BlockVine;
import cn.nukkit.level.Level;
import org.sobadfish.guidelines.item.NodePoint;

public class TerrainSnapshot {
    private final int minX;
    private final int minY;
    private final int minZ;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final TerrainCell[] cells;

    private TerrainSnapshot(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ, TerrainCell[] cells) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.cells = cells;
    }

    public static TerrainSnapshot capture(Level level, NodePoint start, NodePoint end, SearchProfile profile) {
        int startX = Math.round(start.x);
        int startY = Math.round(start.y);
        int startZ = Math.round(start.z);
        int endX = Math.round(end.x);
        int endY = Math.round(end.y);
        int endZ = Math.round(end.z);

        int paddingX = profile.getHorizontalPadding();
        int paddingY = profile.getVerticalPadding();

        int minX = Math.min(startX, endX) - paddingX;
        int maxX = Math.max(startX, endX) + paddingX;
        int minY = Math.min(startY, endY) - paddingY;
        int maxY = Math.max(startY, endY) + paddingY + 2;
        int minZ = Math.min(startZ, endZ) - paddingX;
        int maxZ = Math.max(startZ, endZ) + paddingX;

        int sizeX = maxX - minX + 1;
        int sizeY = maxY - minY + 1;
        int sizeZ = maxZ - minZ + 1;
        TerrainCell[] cells = new TerrainCell[sizeX * sizeY * sizeZ];

        int index = 0;
        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    cells[index++] = toCell(level.getBlock(x, y, z));
                }
            }
        }
        return new TerrainSnapshot(minX, minY, minZ, sizeX, sizeY, sizeZ, cells);
    }

    private static TerrainCell toCell(Block block) {
        boolean openDoor = block instanceof BlockDoor && ((BlockDoor) block).isOpen();
        return new TerrainCell(
                block.isSolid() && !openDoor,
                block.canPassThrough() || block.isAir(),
                block.isLiquid(),
                block instanceof BlockLadder || block instanceof BlockVine,
                block instanceof BlockCobweb,
                openDoor,
                block instanceof BlockSlab,
                block instanceof BlockStairs,
                block instanceof BlockMossCarpet,
                block instanceof BlockGlassPane
        );
    }

    public TerrainCell getCell(int x, int y, int z) {
        if (!contains(x, y, z)) {
            return TerrainCell.OUT_OF_BOUNDS;
        }
        return cells[indexOf(x, y, z)];
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x < minX + sizeX
                && y >= minY && y < minY + sizeY
                && z >= minZ && z < minZ + sizeZ;
    }

    public boolean isBodyPassable(int x, int y, int z, SearchProfile profile) {
        return getCell(x, y, z).isBodyPassable(profile.isAllowLiquid());
    }

    public boolean canOccupy(int x, int y, int z, SearchProfile profile) {
        return isBodyPassable(x, y, z, profile) && isBodyPassable(x, y + 1, z, profile);
    }

    public boolean canStandAt(int x, int y, int z, SearchProfile profile) {
        return canOccupy(x, y, z, profile) && getCell(x, y - 1, z).isSupportiveSurface();
    }

    public boolean canClimbAt(int x, int y, int z, SearchProfile profile) {
        if (!profile.isAllowClimb() || !canOccupy(x, y, z, profile)) {
            return false;
        }
        return getCell(x, y, z).isClimbable() || getCell(x, y + 1, z).isClimbable() || getCell(x, y - 1, z).isClimbable();
    }

    public boolean isLiquidAt(int x, int y, int z) {
        return getCell(x, y, z).isLiquid() || getCell(x, y + 1, z).isLiquid();
    }

    public MoveMode resolveMode(int x, int y, int z, SearchProfile profile) {
        if (canClimbAt(x, y, z, profile)) {
            return MoveMode.CLIMBABLE;
        }
        if (profile.isAllowLiquid() && isLiquidAt(x, y, z) && canOccupy(x, y, z, profile)) {
            return MoveMode.LIQUID;
        }
        return MoveMode.GROUND;
    }

    public boolean isNavigable(int x, int y, int z, SearchProfile profile) {
        return canStandAt(x, y, z, profile) || canClimbAt(x, y, z, profile)
                || (profile.isAllowLiquid() && isLiquidAt(x, y, z) && canOccupy(x, y, z, profile));
    }

    public boolean canMoveDiagonal(int x, int y, int z, Direction direction, SearchProfile profile) {
        if (!direction.diagonal) {
            return true;
        }
        return canOccupy(x + direction.dx, y, z, profile)
                && canOccupy(x, y, z + direction.dz, profile);
    }

    public NodePoint resolveNearestNavigable(NodePoint point, SearchProfile profile, int radius) {
        int baseX = Math.round(point.x);
        int baseY = Math.round(point.y);
        int baseZ = Math.round(point.z);
        NodePoint bestPoint = null;
        double bestScore = Double.MAX_VALUE;

        for (int y = baseY + 2; y >= baseY - 3; y--) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    int x = baseX + dx;
                    int z = baseZ + dz;
                    if (!isNavigable(x, y, z, profile)) {
                        continue;
                    }
                    double score = dx * dx + dz * dz + Math.abs(y - baseY) * 1.5;
                    if (score < bestScore) {
                        bestScore = score;
                        bestPoint = new NodePoint(x, y, z);
                    }
                }
            }
        }
        return bestPoint;
    }

    public boolean isTrajectoryClear(double startX,
                                     double startY,
                                     double startZ,
                                     double endX,
                                     double endY,
                                     double endZ,
                                     double arcHeight,
                                     SearchProfile profile) {
        int samples = 10;
        for (int i = 1; i <= samples; i++) {
            double t = i / (double) samples;
            double x = lerp(startX, endX, t);
            double z = lerp(startZ, endZ, t);
            double y = lerp(startY, endY, t) + arcHeight * 4.0 * t * (1.0 - t);
            int blockX = (int) Math.round(x);
            int blockY = (int) Math.round(y);
            int blockZ = (int) Math.round(z);
            if (!canOccupy(blockX, blockY, blockZ, profile)) {
                return false;
            }
        }
        return true;
    }

    private double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private int indexOf(int x, int y, int z) {
        int localX = x - minX;
        int localY = y - minY;
        int localZ = z - minZ;
        return (localY * sizeZ + localZ) * sizeX + localX;
    }
}
