package org.sobadfish.guidelines.utils;

import cn.nukkit.block.*;
import cn.nukkit.level.Level;
import org.sobadfish.guidelines.item.NodePoint;

import java.util.*;

public class JpsPathFinder {
    // 移动方向数组（保留原有方向）
    private static final int[][] DIRECTIONS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1},
            {1, 0, 1}, {1, 0, -1}, {-1, 0, 1}, {-1, 0, -1},
            {0, 1, 0}, {0, -1, 0},
            {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0}
    };

    // 寻路参数配置（调整：放宽探索限制，恢复寻路能力）
    private static final int MAX_JUMP_DISTANCE = 500; // 从200放宽到500
    public static final int MAX_RECURSION_DEPTH = 1000; // 从500放宽到1000
    private static final int MAX_PATH_LENGTH = 500;
    private static final int HORIZONTAL_STOP_STEP = 5; // 从3恢复到5，允许更多水平探索

    // 寻路核心属性
    private final Level level;
    private final NodePoint start;
    private final NodePoint end;
    private final Map<NodePoint, NodePoint> nodeCache = new HashMap<>();
    private final PriorityQueue<NodePoint> openList = new PriorityQueue<>(Comparator.comparingDouble(n -> n.f));


    public JpsPathFinder(Level level, NodePoint start, NodePoint end) {
        this.level = level;
        this.start = getOrCreateNode(start.x, start.y, start.z);
        this.end = getOrCreateNode(end.x, end.y, end.z);
        this.start.g = 0;
        this.start.h = calculateHeuristic(this.start, this.end);
        this.start.f = this.start.g + this.start.h;
        this.openList.add(this.start);
        this.start.isOpen = true;
    }

    /**
     * 执行寻路算法（调整：放宽距离限制）
     */
    public List<NodePoint> findPath() {
        if (!isPassable(start, 0)) {
            clearCache();
            return null;
        }
        if (!isPassable(end, 0)) {
            clearCache();
            return null;
        }
        // 调整：放宽距离限制，使用欧几里得距离
        float straightDistance = start.distanceEuclidean(end);
        if (straightDistance > MAX_JUMP_DISTANCE * 2) { // 从1倍放宽到2倍
            clearCache();
            return null;
        }

        int iterationCount = 0;
        final int MAX_ITERATIONS = 10000; // 增加迭代次数，确保复杂路径能被找到

        while (!openList.isEmpty() && iterationCount < MAX_ITERATIONS) {
            iterationCount++;
            NodePoint current = openList.poll();
            current.isOpen = false;

            if (current.equals(end)) {
                List<NodePoint> rawPath = reconstructPath(current);
                List<NodePoint> smoothPath = smoothPath(rawPath);
                clearCache();
                return smoothPath;
            }

            current.isClosed = true;
            List<NodePoint> jumpPoints = findJumpPoints(current);

            for (NodePoint jumpPoint : jumpPoints) {
                if (jumpPoint.isClosed) {
                    continue;
                }

                float newG = current.g + current.distanceEuclidean(jumpPoint);
                if (!jumpPoint.isOpen || newG < jumpPoint.g) {
                    jumpPoint.parent = current;
                    jumpPoint.g = newG;
                    jumpPoint.h = calculateHeuristic(jumpPoint, end);
                    jumpPoint.f = jumpPoint.g + jumpPoint.h;

                    if (!jumpPoint.isOpen) {
                        openList.add(jumpPoint);
                        jumpPoint.isOpen = true;
                    } else {
                        openList.remove(jumpPoint);
                        openList.add(jumpPoint);
                    }
                }
            }
        }

        clearCache();
        return null;
    }

    /**
     * 查找当前节点的所有跳点（关键调整：移除跳点过滤，恢复完整探索能力）
     */
    private List<NodePoint> findJumpPoints(NodePoint current) {
        List<NodePoint> jumpPoints = new ArrayList<>();
        for (int[] dir : DIRECTIONS) {
            int dx = dir[0], dy = dir[1], dz = dir[2];
            NodePoint jumpPoint = jump(current, dx, dy, dz, 0, 0, 0);
            // 调整：移除了对跳点距离终点远近的过滤，确保所有潜在路径都被探索
            if (jumpPoint != null && !jumpPoint.isClosed) {
                jumpPoints.add(jumpPoint);
            }
        }
        return jumpPoints;
    }

    /**
     * 跳点搜索核心逻辑（关键调整：放宽终止条件，确保能找到绕路）
     */
    private NodePoint jump(NodePoint current, int dx, int dy, int dz, int distance, int depth, int noForceStep) {
        if (distance >= MAX_JUMP_DISTANCE || depth >= MAX_RECURSION_DEPTH) {
            return null;
        }

        // 调整：保留水平移动的基本终止条件，但移除了过于严格的距离判断
        if (dy == 0 && noForceStep >= HORIZONTAL_STOP_STEP) {
            float currentDist = current.distanceEuclidean(end);
            int nextX = Math.round(current.x) + dx;
            int nextY = Math.round(current.y) + dy;
            int nextZ = Math.round(current.z) + dz;
            NodePoint nextTemp = getOrCreateNode(nextX, nextY, nextZ);
            float nextDist = nextTemp.distanceEuclidean(end);
            // 只在明确远离终点时才终止，避免过早放弃可能的绕路
            if (nextDist > currentDist * 1.2) { // 从1.0放宽到1.2
                return null;
            }
        }

        int currentX = Math.round(current.x);
        int currentY = Math.round(current.y);
        int currentZ = Math.round(current.z);
        int nextX = currentX + dx;
        int nextY = currentY + dy;
        int nextZ = currentZ + dz;
        NodePoint nextNode = getOrCreateNode(nextX, nextY, nextZ);

        if (!isPassable(nextNode, dy)) {
            return null;
        }

        if (nextNode.equals(end)) {
            return nextNode;
        }

        boolean hasForce = hasForcedNeighbors(nextNode, dx, dy, dz);
        if (hasForce) {
            return nextNode;
        }

        // 调整：恢复对斜向和垂直移动的完整递归检查，这是找到绕路的关键
        if (dx != 0 && dz != 0) {
            // 斜向移动时，必须检查轴向是否有跳点，这是JPS找到“之”字形路径的关键
            if (jump(nextNode, dx, 0, 0, distance + 1, depth + 1, 0) != null ||
                    jump(nextNode, 0, 0, dz, distance + 1, depth + 1, 0) != null) {
                return nextNode;
            }
        }

        if (dy != 0) {
            // 垂直移动时，检查水平方向是否有跳点，允许上下移动时的横向探索
            if (jump(nextNode, dx, 0, dz, distance + 1, depth + 1, 0) != null) {
                return nextNode;
            }
        }

        // 继续沿着当前方向跳跃
        return jump(nextNode, dx, dy, dz, distance + 1, depth + 1, noForceStep + 1);
    }

    /**
     * 检查是否存在强制邻居（保留，这是JPS的核心）
     */
    private boolean hasForcedNeighbors(NodePoint nextNode, int dx, int dy, int dz) {
        int x = Math.round(nextNode.x);
        int y = Math.round(nextNode.y);
        int z = Math.round(nextNode.z);

        if (dx != 0 || dz != 0) {
            if (isPassable(getOrCreateNode(x, y + 1, z), 1) &&
                    !isPassable(getOrCreateNode(x, y + 2, z), 1)) {
                return true;
            }
            if (isPassable(getOrCreateNode(x, y - 1, z), -1) &&
                    !isPassable(getOrCreateNode(x, y - 2, z), -1)) {
                return true;
            }

            if (dx != 0 && dz != 0) {
                if (isPassable(getOrCreateNode(x + dx, y, z), 0) &&
                        !isPassable(getOrCreateNode(x, y, z + dz), 0)) {
                    return true;
                }
                if (isPassable(getOrCreateNode(x, y, z + dz), 0) &&
                        !isPassable(getOrCreateNode(x + dx, y, z), 0)) {
                    return true;
                }
            }
        }

        Block currentBlock = level.getBlock(x, y, z);
        Block aboveBlock = level.getBlock(x, y + 1, z);
        if ((dx != 0 || dz != 0) && dy == 0) {
            if ((currentBlock instanceof BlockLadder || currentBlock instanceof BlockVine ||
                    aboveBlock instanceof BlockLadder || aboveBlock instanceof BlockVine) &&
                    isPassable(getOrCreateNode(x, y + 1, z), 1)) {
                return true;
            }
        }

        if (dy != 0) {
            int[][] horizontalDirs = {{1,0,0}, {-1,0,0}, {0,0,1}, {0,0,-1}};
            for (int[] dir : horizontalDirs) {
                NodePoint neighbor = getOrCreateNode(x + dir[0], y, z + dir[2]);
                if (isPassable(neighbor, 0) &&
                        !isPassable(getOrCreateNode(x + dir[0], y + dy, z + dir[2]), dy)) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * 判断节点是否可通（保留，这是基础）
     */
    private boolean isPassable(NodePoint node, int dy) {
        int x = Math.round(node.x);
        int y = Math.round(node.y);
        int z = Math.round(node.z);

        Block current = level.getBlock(x, y, z);
        Block above = level.getBlock(x, y + 1, z);
        Block below = level.getBlock(x, y - 1, z);

        if (current instanceof BlockGlassPane || above instanceof BlockGlassPane) {
            return false;
        }
        if (isOpenDoor(current) || isOpenDoor(above)) {
            return true;
        }
        if (current instanceof BlockLadder || above instanceof BlockLadder || below instanceof BlockLadder
                || current instanceof BlockVine || above instanceof BlockVine || below instanceof BlockVine
                || current instanceof BlockCobweb || above instanceof BlockCobweb
                || current.isLiquid() || above.isLiquid()) {
            return true;
        }

        if (!NukkitTerrainUtils.isStandable(level, x, y, z)) {
            return false;
        }

        int solidCount = 0;
        if (isSolidAndBlock(current)) {
            solidCount++;
        }
        if (isSolidAndBlock(above)) {
            solidCount++;
        }
        if (solidCount > 1) {
            return false;
        }

        NodePoint parentNode = node.parent;
        if (parentNode != null) {
            int parentY = Math.round(parentNode.y);
            int heightDiff = y - parentY;

            if (dy == 1) {
                if (isSolidAndBlock(above)) {
                    return false;
                }
                if (heightDiff > 0 && !NukkitTerrainUtils.isHeightAllowed(parentY, y)) {
                    return false;
                }
            }
        }

        return hasSupport(below);
    }

    /**
     * 路径平滑处理（保留，这是优化路径的关键）
     */
    private List<NodePoint> smoothPath(List<NodePoint> rawPath) {
        List<NodePoint> smoothPath = new ArrayList<>();
        if (rawPath.size() <= 1) {
            return rawPath;
        }

        // 先进行直线检测，精简路径
        smoothPath.add(rawPath.get(0));
        NodePoint lastAdded = rawPath.get(0);

        for (int i = 1; i < rawPath.size() - 1; i++) {
            NodePoint current = rawPath.get(i);
            NodePoint next = rawPath.get(i + 1);

            if (!isStraightPathPassable(lastAdded, next)) {
                smoothPath.add(current);
                lastAdded = current;
            }
        }

        smoothPath.add(rawPath.get(rawPath.size() - 1));

        // 对精简后的路径进行插值
        List<NodePoint> finalPath = new ArrayList<>();
        for (int i = 0; i < smoothPath.size() - 1; i++) {
            NodePoint prev = smoothPath.get(i);
            NodePoint next = smoothPath.get(i + 1);
            finalPath.add(prev);

            float distance = prev.distanceEuclidean(next);
            if (distance > 2) {
                int maxStep = Math.max(Math.max(Math.abs(Math.round(next.x - prev.x)),
                                Math.abs(Math.round(next.y - prev.y))),
                        Math.abs(Math.round(next.z - prev.z)));
                if (maxStep > 1) {
                    for (int step = 1; step < maxStep; step++) {
                        float interX = prev.x + (next.x - prev.x) * step / (float) maxStep;
                        float interY = prev.y + (next.y - prev.y) * step / (float) maxStep;
                        float interZ = prev.z + (next.z - prev.z) * step / (float) maxStep;
                        finalPath.add(getOrCreateNode(interX, interY, interZ));
                    }
                }
            }
        }
        finalPath.add(smoothPath.get(smoothPath.size() - 1));

        return finalPath;
    }

    /**
     * 检查两点之间是否可以直线通行（保留）
     */
    private boolean isStraightPathPassable(NodePoint from, NodePoint to) {
        int steps = (int) Math.ceil(from.distanceEuclidean(to));
        if (steps == 0) return true;

        for (int step = 1; step <= steps; step++) {
            float x = from.x + (to.x - from.x) * step / (float) steps;
            float y = from.y + (to.y - from.y) * step / (float) steps;
            float z = from.z + (to.z - from.z) * step / (float) steps;

            NodePoint checkPoint = getOrCreateNode(x, y, z);
            if (!isPassable(checkPoint, Math.round(to.y - from.y))) {
                return false;
            }
        }
        return true;
    }

    // 以下方法保持不变
    private boolean isOpenDoor(Block block) {
        return block instanceof BlockDoor && ((BlockDoor) block).isOpen();
    }

    private boolean isSolidAndBlock(Block block) {
        return block.isSolid() && !block.canPassThrough() &&
                !(block instanceof BlockDoor) && !(block instanceof BlockLadder) &&
                !(block instanceof BlockVine) && !(block instanceof BlockCobweb) &&
                !(block instanceof BlockStairs) && !(block instanceof BlockSlab) &&
                !block.isLiquid();
    }

    private boolean hasSupport(Block block) {
        return block.isSolid() || block.isLiquid() ||
                block instanceof BlockDoor || block instanceof BlockLadder ||
                block instanceof BlockVine;
    }

    /**
     * 启发函数（保留优化后的欧几里得距离）
     */
    private float calculateHeuristic(NodePoint a, NodePoint b) {
        float dx = Math.abs(a.x - b.x);
        float dy = Math.abs(a.y - b.y);
        float dz = Math.abs(a.z - b.z);

        // 保留欧几里得距离，这能提供更精准的方向指引
        return (float) Math.sqrt(dx*dx + dy*dy + dz*dz) * 10;
    }

    private List<NodePoint> reconstructPath(NodePoint endNode) {
        List<NodePoint> path = new ArrayList<>();
        NodePoint current = endNode;
        int count = 0;
        while (current != null && count < MAX_PATH_LENGTH) {
            path.add(current);
            current = current.parent;
            count++;
        }
        Collections.reverse(path);
        return path;
    }

    private NodePoint getOrCreateNode(float x, float y, float z) {
        int intX = Math.round(x);
        int intY = Math.round(y);
        int intZ = Math.round(z);
        NodeKey key = new NodeKey(intX, intY, intZ);
        return nodeCache.computeIfAbsent(key.node, k -> new NodePoint(intX, intY, intZ));
    }

    private static class NodeKey {
        private final NodePoint node;

        public NodeKey(int x, int y, int z) {
            this.node = new NodePoint(x, y, z);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            NodeKey nodeKey = (NodeKey) o;
            return node.x == nodeKey.node.x && node.y == nodeKey.node.y && node.z == nodeKey.node.z;
        }

        @Override
        public int hashCode() {
            return Objects.hash(node.x, node.y, node.z);
        }
    }

    public void clearCache() {
        nodeCache.clear();
        openList.clear();
    }
}