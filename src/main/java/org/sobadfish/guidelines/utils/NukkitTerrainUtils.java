package org.sobadfish.guidelines.utils;

import cn.nukkit.block.Block;
import cn.nukkit.block.BlockMossCarpet;
import cn.nukkit.block.BlockSlab;
import cn.nukkit.block.BlockStairs;
import cn.nukkit.level.Level;
import cn.nukkit.math.Vector3;

public class NukkitTerrainUtils {
    private static final int MIN_STAND_HEIGHT = 1;
    public static final float MAX_JUMP_HEIGHT = 1.5f;


    public static boolean isStandable(Level level, int x, int y, int z) {
        Block belowBlock = level.getBlock(new Vector3(x, y - 1, z));
        if (belowBlock.isAir()) {
            return false;
        }

        //
        if (!(belowBlock.isSolid() || belowBlock.isLiquid() || belowBlock instanceof BlockStairs
                || belowBlock instanceof BlockSlab || belowBlock instanceof BlockMossCarpet)) {
            return false;
        }

        // 上方空间判定：允许苔藓地毯（半透明方块）
        for (int i = 0; i < MIN_STAND_HEIGHT; i++) {
            Block aboveBlock = level.getBlock(new Vector3(x, y + i, z));
            if (aboveBlock.isSolid() && !(aboveBlock instanceof BlockStairs || aboveBlock instanceof BlockSlab
                    || aboveBlock instanceof BlockMossCarpet)) {
                return false;
            }
        }

        return y >= -256;
    }


    public static boolean isHeightAllowed(int currentY, int targetY) {
        float heightDiff = targetY - currentY;
        return heightDiff <= MAX_JUMP_HEIGHT;
    }
}