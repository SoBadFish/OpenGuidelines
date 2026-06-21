package org.sobadfish.guidelines.task;

import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.block.Block;
import cn.nukkit.level.Level;
import cn.nukkit.scheduler.AsyncTask;
import cn.nukkit.scheduler.PluginTask;
import org.sobadfish.guidelines.OpenGuidelinesMainClass;
import org.sobadfish.guidelines.item.GuideLineNode;
import org.sobadfish.guidelines.item.NodePoint;
import org.sobadfish.guidelines.path.ActionType;
import org.sobadfish.guidelines.path.SearchProfile;
import org.sobadfish.guidelines.path.SearchPath;
import org.sobadfish.guidelines.path.TerrainSnapshot;
import org.sobadfish.guidelines.utils.GenerateParticleUtils;


import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 最终优化版：适配粒子方法特性（自带3个同方向间隔粒子）+ 节点自动切换 + 后续路线完整显示
 */
public class DisplayMultiSegmentPathTask extends PluginTask<OpenGuidelinesMainClass> {

    private final Player player;

    public Level startLevel;
    private final List<GuideLineNode> fullNodeChain; // 完整节点链
    private final String targetName;
    private final SearchProfile searchProfile;
    private final String cacheNamespace;
    private final AtomicBoolean isFindingSegment = new AtomicBoolean(false);
    // 缓存：节点→终点的可通行路径距离
    private static final Map<String, Double> NODE_TO_END_PATH_DISTANCE_CACHE = new ConcurrentHashMap<>();
    // 缓存：玩家→节点的可通行路径距离（实时更新）
    private final Map<String, Double> playerToNodePathDistanceCache = new ConcurrentHashMap<>();
    // 已完成的节点（到达后移除，避免重复指引）
    private final List<GuideLineNode> completedNodes = new ArrayList<>();

    private SearchPath playerToCurrentTargetPath = emptySearchPath(); // 玩家 -》当前目标节点（可通行路径）
    private SearchPath currentTargetToEndPath = emptySearchPath(); // 当前目标节点→终点（可通行路径）
    private final List<NodePoint> totalPath = new ArrayList<>(); // 最终可通行路线
    private final List<ActionType> totalPathPointActions = new ArrayList<>();
    private final List<NodePoint> particleSpawnPoints = new ArrayList<>(); // 粒子发射点
    private final List<Double> pathSegmentLengths = new ArrayList<>(); // 每段可通行路径的长度（相邻节点间）
    private final List<ActionType> pathSegmentActionTypes = new ArrayList<>(); // 每段路径的动作类型
    private final double playerToEndPathDistance = 0.0; // 玩家→终点的可通行路径距离
    private double totalPathLength = 0.0;
    private double particleFlowOffset = 0.0;
    private int pathRefreshTicker = 0;

    // 配置参数
    private static final double NODE_TRIGGER_DISTANCE = 3; // 到达节点的判定距离
    private static final int PATH_RETRY_COUNT = 3; // 增加重试次数，确保路径加载成功

    private static final double PARTICLE_INTERVAL = 0.8; // 粒子沿路径的间隔
    private static final double PARTICLE_FLOW_STEP = 0.18; // 每次刷新时粒子沿路径前进的距离
    private static final double PARTICLE_VERTICAL_OFFSET = 0.25; // 粒子抬高，避免贴地
    private static final double PATH_REFRESH_DISTANCE = 1.25; // 玩家移动一定距离后刷新前半段路径
    private static final int PATH_REFRESH_INTERVAL = 5; // 定时兜底刷新，避免路径起点滞后
    private static final double CORNER_MIN_PATH_LENGTH = 0.5; // 拐角前后路径段最小长度
    private static final double CORNER_DEVIATION_THRESHOLD = 0.3; // 拐角偏离阈值
    private GuideLineNode endNode; // 终点节点
    private GuideLineNode currentTargetNode; // 当前目标节点（动态切换）
    private List<GuideLineNode> validNodeChain; // 有效节点链（未完成的节点+终点）
    private NodePoint lastPlayerPosition;
    private int pathRetryCount = 0;

    public DisplayMultiSegmentPathTask(OpenGuidelinesMainClass owner,
                                       Player player,
                                       List<GuideLineNode> fullNodeChain,
                                       String targetName,
                                       SearchProfile searchProfile) {
        super(owner);
        this.player = player;
        this.fullNodeChain = fullNodeChain;
        this.targetName = targetName;
        this.searchProfile = searchProfile;
        this.cacheNamespace = targetName + "-" + searchProfile.name();
        this.lastPlayerPosition = new NodePoint((float) player.getX(), (float) player.getY(), (float) player.getZ());

        // 初始化终点节点
        this.endNode = fullNodeChain.get(fullNodeChain.size() - 1);
        // 预加载所有节点到终点的可通行路径距离
        preloadNodeToEndPathDistance();
        startLevel = player.getLevel();
        // 第一次初始化有效节点链和当前目标节点
        refreshValidNodeChain();
        switchToNextTargetNode(); // 初始切换到第一个目标节点
        // 加载初始路线
        loadFullPath(true); // 强制加载，确保路径完整
        // 发送初始提示
        sendInitialGuideMessage();
    }

    @Override
    public void onRun(int i) {
        if (!player.isOnline()) {
            clearResources();
            owner.closeByPlayer(player);
            return;
        }
        //不在同一个地图 结束
        if(player.getLevel() != startLevel){
            clearResources();
            owner.closeByPlayer(player);
            return;
        }

        // 到达终点，结束任务
        if (player.distance(endNode.position.asPoint()) <= NODE_TRIGGER_DISTANCE) {
            OpenGuidelinesMainClass.sendMessageToObject("已到达「" + targetName + "」附近", player);
            clearResources();
            owner.closeByPlayer(player);
            return;
        }
        refreshRealtimePathIfNeeded();
        // 合并路线→计算路径段长度→生成粒子发射点→显示粒子
        mergePath();
        calculatePathSegmentLengths();
        generateParticleSpawnPoints();
        displayPathParticles();
        // 显示实时状态提示
        displayRealTimeStatus();
    }


    /**
     * 切换到下一个目标节点（从有效节点链中选最近的未完成节点）
     */
    private void switchToNextTargetNode() {
        if (validNodeChain.isEmpty()) {
            currentTargetNode = endNode;
            return;
        }

        // 从有效节点链中找“未完成”且“玩家可通行距离最近”的节点
        GuideLineNode nextTarget = null;
        double minPathDistance = Double.MAX_VALUE;

        for (GuideLineNode node : validNodeChain) {
            if (completedNodes.contains(node) || node.equals(endNode)) {
                continue;
            }

            double pathDistance = playerToNodePathDistanceCache.getOrDefault(
                    getNodeCacheKey(node),
                    player.distance(node.position.asPoint())
            );

            if (pathDistance < minPathDistance) {
                minPathDistance = pathDistance;
                nextTarget = node;
            }
        }

        // 若没有其他节点，直接指向终点
        currentTargetNode = nextTarget != null ? nextTarget : endNode;

        // 切换节点后，清空旧路径缓存（避免复用过期路径）
        clearOldPathCache();
    }

    /**
     * 清空旧路径缓存（切换节点时调用）
     */
    private void clearOldPathCache() {
        if (currentTargetNode == null) return;

        // 清除“玩家→旧目标节点”的缓存
        String playerToOldTargetCacheKey = cacheNamespace + "-realtime-player-" + player.getUniqueId() + "-" + (completedNodes.isEmpty() ? "" : getNodeCacheKey(completedNodes.get(completedNodes.size() - 1)));
        owner.PATH_CACHE.remove(playerToOldTargetCacheKey);

        // 清除“旧目标节点→终点”的缓存
        StringBuilder oldGlobalCacheKey = new StringBuilder(cacheNamespace + "-global-");
        for (int i = validNodeChain.indexOf(currentTargetNode) - 1; i >= 0; i--) {
            oldGlobalCacheKey.append(getNodeCacheKey(validNodeChain.get(i))).append("-");
        }
        oldGlobalCacheKey.append(getNodeCacheKey(endNode));
        owner.PATH_CACHE.remove(oldGlobalCacheKey.toString());

        // 清空旧路径列表
        playerToCurrentTargetPath = emptySearchPath();
        currentTargetToEndPath = emptySearchPath();
        totalPath.clear();
        totalPathPointActions.clear();
    }

    /**
     * 预加载所有节点到终点的可通行路径距离（缓存，全局复用）
     */
    private void preloadNodeToEndPathDistance() {
        for (GuideLineNode node : fullNodeChain) {
            if (node.equals(endNode)) {
                NODE_TO_END_PATH_DISTANCE_CACHE.put(getNodeCacheKey(node), 0.0);
                continue;
            }
            // 生成缓存key
            String cacheKey = cacheNamespace + "-node-to-end-" + getNodeCacheKey(node);
            if (owner.PATH_CACHE.containsKey(cacheKey)) {
                // 从路径缓存计算距离
                SearchPath path = owner.PATH_CACHE.get(cacheKey);
                double distance = calculatePathTotalLength(path.getPoints());
                NODE_TO_END_PATH_DISTANCE_CACHE.put(getNodeCacheKey(node), distance);
            } else {
                // 异步计算路径并缓存距离
                submitAsyncPathFindTask(
                        node.position,
                        endNode.position,
                        cacheKey,
                        true,
                        true,
                        (path) -> {
                            if (path != null && !path.isEmpty()) {
                                double distance = calculatePathTotalLength(path.getPoints());
                                NODE_TO_END_PATH_DISTANCE_CACHE.put(getNodeCacheKey(node), distance);
                            } else {
                                // 路径计算失败，用直线距离兜底（避免功能失效）
                                double straightDistance = node.position.distance(endNode.position);
                                NODE_TO_END_PATH_DISTANCE_CACHE.put(getNodeCacheKey(node), straightDistance);
                            }
                        }
                );

            }
        }
    }


    /**
     * 刷新有效节点链
     */
    private void refreshValidNodeChain() {
        validNodeChain = new ArrayList<>();
        double currentPlayerToEndDistance = playerToEndPathDistance > 0
                ? playerToEndPathDistance
                : player.distance(endNode.position.asPoint());

        // 过滤逻辑：未完成的节点 + 节点→终点的可通行距离 < 玩家→终点的可通行距离
        for (GuideLineNode node : fullNodeChain) {
            if (completedNodes.contains(node)) {
                continue; // 跳过已完成的节点
            }

            double nodeToEndDistance = NODE_TO_END_PATH_DISTANCE_CACHE.getOrDefault(getNodeCacheKey(node), Double.MAX_VALUE);
            // 保留未完成的节点和终点
            if (nodeToEndDistance < currentPlayerToEndDistance || node.equals(endNode)) {
                validNodeChain.add(node);
            }
        }

        // 确保终点始终在链中
        if (!validNodeChain.contains(endNode)) {
            validNodeChain.add(endNode);
        }
    }

    /**
     * 合并完整可通行路线（优化去重逻辑，避免后续路径被过滤）
     */
    private void mergePath() {
        totalPath.clear();
        totalPathPointActions.clear();
        NodePoint currentPlayerPosition = getCurrentPlayerPosition();
        totalPath.add(currentPlayerPosition);
        totalPathPointActions.add(ActionType.WALK);

        // 1. 添加玩家→当前目标节点的路径（保留更多节点，避免过滤过度）
        if (!playerToCurrentTargetPath.isEmpty()) {
            List<NodePoint> points = playerToCurrentTargetPath.getPoints();
            List<ActionType> actions = playerToCurrentTargetPath.getPointActions();
            for (int index = 0; index < points.size(); index++) {
                NodePoint point = points.get(index);
                if (point.distanceEuclidean(currentPlayerPosition) > 0.2) {
                    totalPath.add(point);
                    totalPathPointActions.add(getActionAt(actions, index));
                }
            }
        }

        // 2. 添加当前目标节点→终点的路径（宽松去重，确保后续路线完整）
        if (!currentTargetToEndPath.isEmpty()) {
            List<NodePoint> points = currentTargetToEndPath.getPoints();
            List<ActionType> actions = currentTargetToEndPath.getPointActions();
            for (int index = 0; index < points.size(); index++) {
                NodePoint point = points.get(index);
                boolean isDuplicate = false;
                for (NodePoint existing : totalPath) {
                    if (point.distance(existing) < 1.0) { // 增大去重阈值，避免误判重复
                        isDuplicate = true;
                        break;
                    }
                }
                if (!isDuplicate) {
                    totalPath.add(point);
                    totalPathPointActions.add(getActionAt(actions, index));
                }
            }
        }

        // 特殊处理：若路径过短，直接添加当前目标节点和终点（确保路线不中断）
        if (totalPath.size() < 2 && currentTargetNode != null) {
            if (!totalPath.contains(currentTargetNode.position)) {
                totalPath.add(currentTargetNode.position);
                totalPathPointActions.add(ActionType.WALK);
            }
            if (!totalPath.contains(endNode.position)) {
                totalPath.add(endNode.position);
                totalPathPointActions.add(ActionType.WALK);
            }
        }
    }

    /**
     * 计算每段可通行路径的长度（相邻节点间，寻路算法保证无障碍物）
     */
    private void calculatePathSegmentLengths() {
        pathSegmentLengths.clear();
        pathSegmentActionTypes.clear();
        totalPathLength = 0.0;
        if (totalPath.size() < 2) return;

        for (int i = 0; i < totalPath.size() - 1; i++) {
            NodePoint prev = totalPath.get(i);
            NodePoint curr = totalPath.get(i + 1);
            double segmentLength = prev.distanceEuclidean(curr);
            if (segmentLength < 0.001) {
                continue;
            }
            pathSegmentLengths.add(segmentLength);
            pathSegmentActionTypes.add(getSegmentActionType(i));
            totalPathLength += segmentLength;
        }
    }

    /**
     * 生成粒子发射点（按路径偏移采样，制造向前流动的视觉效果）
     */
    private void generateParticleSpawnPoints() {
        particleSpawnPoints.clear();
        if (totalPath.size() < 2 || pathSegmentLengths.isEmpty() || totalPathLength < 0.001) {
            return;
        }

        for (double distance = particleFlowOffset; distance <= totalPathLength; distance += PARTICLE_INTERVAL) {
            particleSpawnPoints.add(samplePointByDistance(distance));
        }

        NodePoint endPoint = totalPath.get(totalPath.size() - 1);
        if (particleSpawnPoints.isEmpty() || !particleSpawnPoints.get(particleSpawnPoints.size() - 1).equals(endPoint)) {
            particleSpawnPoints.add(endPoint);
        }

        particleFlowOffset += PARTICLE_FLOW_STEP;
        if (particleFlowOffset >= PARTICLE_INTERVAL) {
            particleFlowOffset -= PARTICLE_INTERVAL;
        }
    }

    /**
     * 基于可通行路径段长度，判断是否为过近拐角
     */
    private boolean isTooCloseCornerByPath(int currentIndex) {
        if (currentIndex <= 0 || currentIndex >= totalPath.size() - 1) {
            return false; // 起点/终点不算拐角
        }

        // 前后路径段的实际长度（可通行距离）
        int prevSegmentIndex = currentIndex - 2;
        int nextSegmentIndex = currentIndex - 1;
        double prevPathLength = (prevSegmentIndex >= 0 && prevSegmentIndex < pathSegmentLengths.size())
                ? pathSegmentLengths.get(prevSegmentIndex)
                : Double.MAX_VALUE;
        double nextPathLength = nextSegmentIndex < pathSegmentLengths.size()
                ? pathSegmentLengths.get(nextSegmentIndex)
                : Double.MAX_VALUE;

        // 1. 前后路径段长度是否过短（可通行距离）
        if (prevPathLength > CORNER_MIN_PATH_LENGTH && nextPathLength > CORNER_MIN_PATH_LENGTH) {
            return false; // 路径长度足够，不是过近拐角
        }

        // 2. 是否为拐角（偏离直线）
        NodePoint prevPrev = totalPath.get(currentIndex - 1);
        NodePoint current = totalPath.get(currentIndex);
        NodePoint nextNext = totalPath.get(currentIndex + 1);
        double deviation = calculateCornerDeviation(prevPrev, current, nextNext);
        return deviation > CORNER_DEVIATION_THRESHOLD;
    }

    /**
     * 计算拐角偏离度（当前点到前后节点连线的垂直距离）
     */
    private double calculateCornerDeviation(NodePoint a, NodePoint b, NodePoint c) {
        double abX = b.x - a.x;
        double abY = b.y - a.y;
        double abZ = b.z - a.z;
        double bcX = c.x - b.x;
        double bcY = c.y - b.y;
        double bcZ = c.z - b.z;

        // 叉乘长度（判断方向变化）
        double crossX = abY * bcZ - abZ * bcY;
        double crossY = abZ * bcX - abX * bcZ;
        double crossZ = abX * bcY - abY * bcX;
        double crossLength = Math.sqrt(crossX * crossX + crossY * crossY + crossZ * crossZ);

        // 向量ab长度
        double abLength = Math.sqrt(abX * abX + abY * abY + abZ * abZ);

        return abLength == 0 ? 0 : crossLength / abLength;
    }

    /**
     * 核心优化：粒子发射逻辑（适配方法特性：自带3个同方向间隔粒子）
     * 移除手动循环，直接计算1组运动向量，让自带的3个粒子均匀覆盖可通行路径
     */
    private void displayPathParticles() {
        if (particleSpawnPoints.isEmpty() || totalPath.size() < 2) return;

        Level level = player.getLevel();
        for (NodePoint spawnPoint : particleSpawnPoints) {
            double sampledDistance = findNearestDistanceOnPath(spawnPoint);
            NodePoint direction = sampleDirectionByDistance(sampledDistance);
            ActionType actionType = sampleActionTypeByDistance(sampledDistance);
            GenerateParticleUtils.addGuidelinesParticle(
                    level,
                    spawnPoint.asPoint().add(0, PARTICLE_VERTICAL_OFFSET, 0),
                    player,
                    actionType,
                    direction.x,
                    direction.y,
                    direction.z
            );
        }
    }


    /**
     * 计算一条路径的总可通行长度
     */
    private double calculatePathTotalLength(List<NodePoint> path) {
        double totalLength = 0.0;
        for (int i = 0; i < path.size() - 1; i++) {
            totalLength += path.get(i).distanceEuclidean(path.get(i + 1));
        }
        return totalLength;
    }

    private void refreshRealtimePathIfNeeded() {
        NodePoint currentPlayerPosition = getCurrentPlayerPosition();
        pathRefreshTicker++;
        boolean movedEnough = lastPlayerPosition == null
                || currentPlayerPosition.distanceEuclidean(lastPlayerPosition) >= PATH_REFRESH_DISTANCE;
        boolean needTimedRefresh = pathRefreshTicker >= PATH_REFRESH_INTERVAL;
        boolean needBootstrap = playerToCurrentTargetPath.isEmpty();

        if (!needBootstrap && !movedEnough && !needTimedRefresh) {
            return;
        }

        lastPlayerPosition = currentPlayerPosition;
        pathRefreshTicker = 0;
        loadPlayerToCurrentTargetPath(true);
        if (currentTargetToEndPath.isEmpty()) {
            loadCurrentTargetToEndPath(false);
        }
    }

    private NodePoint getCurrentPlayerPosition() {
        return new NodePoint((float) player.getX(), (float) player.getY(), (float) player.getZ());
    }

    private NodePoint samplePointByDistance(double targetDistance) {
        if (totalPath.isEmpty()) {
            return getCurrentPlayerPosition();
        }
        if (totalPath.size() == 1 || targetDistance <= 0) {
            return totalPath.get(0);
        }

        double traversed = 0.0;
        int segmentPointer = 0;
        for (int i = 0; i < totalPath.size() - 1 && segmentPointer < pathSegmentLengths.size(); i++) {
            NodePoint start = totalPath.get(i);
            NodePoint end = totalPath.get(i + 1);
            double segmentLength = pathSegmentLengths.get(segmentPointer++);
            if (traversed + segmentLength >= targetDistance) {
                double localDistance = targetDistance - traversed;
                double ratio = segmentLength <= 0.001 ? 0.0 : localDistance / segmentLength;
                return interpolate(start, end, ratio);
            }
            traversed += segmentLength;
        }
        return totalPath.get(totalPath.size() - 1);
    }

    private NodePoint sampleDirectionByDistance(double targetDistance) {
        if (totalPath.size() < 2) {
            return new NodePoint(0, 0, 0);
        }

        double traversed = 0.0;
        int segmentPointer = 0;
        for (int i = 0; i < totalPath.size() - 1 && segmentPointer < pathSegmentLengths.size(); i++) {
            NodePoint start = totalPath.get(i);
            NodePoint end = totalPath.get(i + 1);
            double segmentLength = pathSegmentLengths.get(segmentPointer++);
            if (traversed + segmentLength >= targetDistance || i == totalPath.size() - 2) {
                return normalizeDirection(start, end);
            }
            traversed += segmentLength;
        }
        return normalizeDirection(totalPath.get(totalPath.size() - 2), totalPath.get(totalPath.size() - 1));
    }

    private double findNearestDistanceOnPath(NodePoint point) {
        if (totalPath.size() < 2 || pathSegmentLengths.isEmpty()) {
            return 0.0;
        }

        double traversed = 0.0;
        double nearestDistance = 0.0;
        double nearestDistanceSquared = Double.MAX_VALUE;
        int segmentPointer = 0;

        for (int i = 0; i < totalPath.size() - 1 && segmentPointer < pathSegmentLengths.size(); i++) {
            NodePoint start = totalPath.get(i);
            NodePoint end = totalPath.get(i + 1);
            double segmentLength = pathSegmentLengths.get(segmentPointer++);
            if (segmentLength < 0.001) {
                continue;
            }

            ProjectionResult projection = projectPointToSegment(point, start, end);
            if (projection.distanceSquared < nearestDistanceSquared) {
                nearestDistanceSquared = projection.distanceSquared;
                nearestDistance = traversed + (segmentLength * projection.t);
            }
            traversed += segmentLength;
        }

        return nearestDistance;
    }

    private ProjectionResult projectPointToSegment(NodePoint point, NodePoint start, NodePoint end) {
        double abX = end.x - start.x;
        double abY = end.y - start.y;
        double abZ = end.z - start.z;
        double apX = point.x - start.x;
        double apY = point.y - start.y;
        double apZ = point.z - start.z;
        double abLengthSquared = abX * abX + abY * abY + abZ * abZ;
        if (abLengthSquared < 0.000001) {
            return new ProjectionResult(0.0, distanceSquared(point, start));
        }

        double t = (apX * abX + apY * abY + apZ * abZ) / abLengthSquared;
        t = Math.max(0.0, Math.min(1.0, t));
        NodePoint projected = interpolate(start, end, t);
        return new ProjectionResult(t, distanceSquared(point, projected));
    }

    private NodePoint interpolate(NodePoint start, NodePoint end, double ratio) {
        double clampedRatio = Math.max(0.0, Math.min(1.0, ratio));
        float x = (float) (start.x + (end.x - start.x) * clampedRatio);
        float y = (float) (start.y + (end.y - start.y) * clampedRatio);
        float z = (float) (start.z + (end.z - start.z) * clampedRatio);
        return new NodePoint(x, y, z);
    }

    private NodePoint normalizeDirection(NodePoint start, NodePoint end) {
        double dx = end.x - start.x;
        double dy = end.y - start.y;
        double dz = end.z - start.z;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 0.000001) {
            return new NodePoint(0, 0, 0);
        }
        return new NodePoint((float) (dx / length), (float) (dy / length), (float) (dz / length));
    }

    private double distanceSquared(NodePoint first, NodePoint second) {
        double dx = first.x - second.x;
        double dy = first.y - second.y;
        double dz = first.z - second.z;
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * 加载完整可通行路线（支持强制刷新）
     */
    private void loadFullPath(boolean forceRefresh) {
        if (currentTargetNode == null || validNodeChain.isEmpty()) return;

        // 1. 加载玩家→当前目标节点的实时路径（强制刷新时清除缓存）
        loadPlayerToCurrentTargetPath(forceRefresh);

        // 2. 加载当前目标节点→终点的全局路径（强制刷新时清除缓存）
        loadCurrentTargetToEndPath(forceRefresh);
    }

    /**
     * 加载玩家→当前目标节点的路径（实时计算，支持强制刷新）
     */
    private void loadPlayerToCurrentTargetPath(boolean forceRefresh) {
        NodePoint playerPos = new NodePoint((float) player.getX(), (float) player.getY(), (float) player.getZ());
        String cacheKey = cacheNamespace + "-realtime-player-" + player.getUniqueId() + "-" + getNodeCacheKey(currentTargetNode);

        // 强制刷新时清除旧缓存
        if (forceRefresh) {
            owner.PATH_CACHE.remove(cacheKey);
        }

        submitAsyncPathFindTask(
                playerPos,
                currentTargetNode.position,
                cacheKey,
                false, // 不缓存（玩家位置实时变）
                false,
                (path) -> {
                    if (path != null && !path.isEmpty()) {
                        playerToCurrentTargetPath = path;
                    } else {
                        // 路径失败，用直线节点列表兜底（确保路线不中断）
                        playerToCurrentTargetPath = createFallbackPath(playerPos, currentTargetNode.position, ActionType.WALK);
                    }
                }
        );
    }

    /**
     * 加载当前目标节点→终点的路径（缓存，支持强制刷新）
     */
    private void loadCurrentTargetToEndPath(boolean forceRefresh) {
        int targetIndex = validNodeChain.indexOf(currentTargetNode);
        if (targetIndex == -1) return;

        List<GuideLineNode> nextNodeChain = validNodeChain.subList(targetIndex, validNodeChain.size());
        if (nextNodeChain.size() <= 1) {
            currentTargetToEndPath = emptySearchPath();
            // 直接添加终点，确保路线完整
            currentTargetToEndPath = createFallbackPath(currentTargetNode.position, endNode.position, ActionType.WALK);
            return;
        }
        List<NodePoint> assembledPath = new ArrayList<>();
        List<ActionType> assembledActions = new ArrayList<>();
        boolean hasAllSegments = true;
        boolean hasScheduledMissingSegment = false;

        for (int i = 0; i < nextNodeChain.size() - 1; i++) {
            GuideLineNode fromNode = nextNodeChain.get(i);
            GuideLineNode toNode = nextNodeChain.get(i + 1);
            String segmentCacheKey = buildSegmentCacheKey(fromNode, toNode);

            if (forceRefresh) {
                owner.PATH_CACHE.remove(segmentCacheKey);
            }

            SearchPath cachedSegment = owner.PATH_CACHE.get(segmentCacheKey);
            if (cachedSegment != null && !cachedSegment.isEmpty()) {
                appendPathSegment(assembledPath, assembledActions, cachedSegment);
                continue;
            }

            hasAllSegments = false;
            if (!hasScheduledMissingSegment) {
                hasScheduledMissingSegment = true;
                submitAsyncPathFindTask(
                        fromNode.position,
                        toNode.position,
                        segmentCacheKey,
                        true,
                        true,
                        path -> {
                        }
                );
            }
        }

        if (hasAllSegments && !assembledPath.isEmpty()) {
            currentTargetToEndPath = new SearchPath(assembledPath, assembledActions);
            return;
        }

        currentTargetToEndPath = emptySearchPath();
        for (GuideLineNode node : nextNodeChain) {
            appendPathPoint(currentTargetToEndPath, node.position, ActionType.WALK);
        }
    }

    /**
     * 异步寻路任务提交（支持回调）
     */
    private void submitAsyncPathFindTask(NodePoint start, NodePoint end, String cacheKey, boolean needCache, boolean isGlobalPath, PathCallback callback) {
        if (needCache && owner.PATH_CACHE.containsKey(cacheKey)) {
            callback.onPathFound(owner.PATH_CACHE.get(cacheKey));
            pathRetryCount = 0;
            return;
        }

        if (isFindingSegment.compareAndSet(false, true)) {
            TerrainSnapshot snapshot = TerrainSnapshot.capture(player.getLevel(), start, end, searchProfile);
            AsyncPathFindTask pathFindTask = new AsyncPathFindTask(
                    snapshot,
                    start,
                    end,
                    searchProfile,
                    path -> {
                        try {
                            if (path != null && !path.isEmpty()) {
                                if (needCache) {
                                    owner.PATH_CACHE.put(cacheKey, path);
                                }
                                callback.onPathFound(path);
                                pathRetryCount = 0;
                            } else {
                                if (pathRetryCount < PATH_RETRY_COUNT) {
                                    pathRetryCount++;
                                    NodePoint retryStart = new NodePoint(
                                            start.x + (end.x - start.x) * 0.1f,
                                            start.y + (end.y - start.y) * 0.1f,
                                            start.z + (end.z - start.z) * 0.1f
                                    );
                                    submitAsyncPathFindTask(retryStart, end, cacheKey, needCache, isGlobalPath, callback);
                                } else {
                                    String targetName = isGlobalPath ? endNode.nodeName : currentTargetNode.nodeName;
                                    callback.onPathFound(null);
                                    pathRetryCount = 0;
                                }
                            }
                        } finally {
                            isFindingSegment.set(false);
                        }
                    }
            );
            Server.getInstance().getScheduler().scheduleAsyncTask(owner, pathFindTask);
        }
    }

    /**
     * 路径回调接口
     */
    private interface PathCallback {
        void onPathFound(SearchPath path);
    }

    private static class ProjectionResult {
        private final double t;
        private final double distanceSquared;

        private ProjectionResult(double t, double distanceSquared) {
            this.t = t;
            this.distanceSquared = distanceSquared;
        }
    }

    /**
     * 生成节点的唯一缓存key（避免同名节点冲突）
     */
    private String getNodeCacheKey(GuideLineNode node) {
        return node.nodeName + "_" + node.getX() + "_" + node.getY() + "_" + node.getZ();
    }

    private String buildSegmentCacheKey(GuideLineNode fromNode, GuideLineNode toNode) {
        return cacheNamespace + "-segment-" + getNodeCacheKey(fromNode) + "-" + getNodeCacheKey(toNode);
    }

    private void appendPathSegment(List<NodePoint> target, List<ActionType> actions, SearchPath segment) {
        List<NodePoint> segmentPoints = segment.getPoints();
        List<ActionType> segmentActions = segment.getPointActions();
        for (int i = 0; i < segmentPoints.size(); i++) {
            NodePoint point = segmentPoints.get(i);
            ActionType actionType = getActionAt(segmentActions, i);
            if (target.isEmpty() || !target.get(target.size() - 1).equals(point)) {
                target.add(point);
                actions.add(actionType);
            }
        }
    }

    private SearchPath emptySearchPath() {
        return new SearchPath(new ArrayList<>(), new ArrayList<>());
    }

    private SearchPath createFallbackPath(NodePoint start, NodePoint end, ActionType actionType) {
        List<NodePoint> points = new ArrayList<>();
        List<ActionType> actions = new ArrayList<>();
        points.add(start);
        actions.add(actionType);
        if (!start.equals(end)) {
            points.add(end);
            actions.add(actionType);
        }
        return new SearchPath(points, actions);
    }

    private void appendPathPoint(SearchPath path, NodePoint point, ActionType actionType) {
        List<NodePoint> points = new ArrayList<>(path.getPoints());
        List<ActionType> actions = new ArrayList<>(path.getPointActions());
        if (points.isEmpty() || !points.get(points.size() - 1).equals(point)) {
            points.add(point);
            actions.add(actionType);
        }
        currentTargetToEndPath = new SearchPath(points, actions);
    }

    private ActionType getActionAt(List<ActionType> actions, int index) {
        if (actions == null || actions.isEmpty()) {
            return ActionType.WALK;
        }
        if (index < 0) {
            return actions.get(0);
        }
        if (index >= actions.size()) {
            return actions.get(actions.size() - 1);
        }
        return actions.get(index);
    }

    private ActionType getSegmentActionType(int segmentIndex) {
        return getActionAt(totalPathPointActions, segmentIndex + 1);
    }

    private ActionType sampleActionTypeByDistance(double targetDistance) {
        if (pathSegmentActionTypes.isEmpty()) {
            return ActionType.WALK;
        }
        if (targetDistance <= 0) {
            return pathSegmentActionTypes.get(0);
        }

        double traversed = 0.0;
        for (int i = 0; i < pathSegmentLengths.size() && i < pathSegmentActionTypes.size(); i++) {
            double segmentLength = pathSegmentLengths.get(i);
            if (traversed + segmentLength >= targetDistance || i == pathSegmentActionTypes.size() - 1) {
                return pathSegmentActionTypes.get(i);
            }
            traversed += segmentLength;
        }
        return pathSegmentActionTypes.get(pathSegmentActionTypes.size() - 1);
    }

    /**
     * 实时状态提示（显示当前目标和后续路线）
     */
    private void displayRealTimeStatus() {
        if (currentTargetNode == null) return;

        // 玩家到当前目标节点的可通行距离
        double toCurrentTarget = playerToNodePathDistanceCache.getOrDefault(
                getNodeCacheKey(currentTargetNode),
                player.distance(currentTargetNode.position.asPoint())
        );
        // 玩家到终点的可通行距离
        double toEnd = playerToEndPathDistance > 0 ? playerToEndPathDistance : player.distance(endNode.position.asPoint());

        // 显示ActionBar（明确当前目标和后续路线）
        player.sendActionBar( " 到终点：" + (int) toEnd + "米");
    }

    /**
     * 初始引导提示（显示完整路线）
     */
    private void sendInitialGuideMessage() {
        if (currentTargetNode == null || validNodeChain.isEmpty()) return;

        StringBuilder routeText = new StringBuilder("开始引导");
        for (GuideLineNode node : validNodeChain) {
            if (!node.equals(endNode)) {
                routeText.append("→「").append(node.nodeName).append("」");
            } else {
                routeText.append("→「终点」");
            }
        }
        OpenGuidelinesMainClass.sendMessageToObject(routeText.toString(), player);
    }

    /**
     * 清理资源
     */
    private void clearResources() {
        totalPath.clear();
        particleSpawnPoints.clear();
        pathSegmentLengths.clear();
        playerToCurrentTargetPath = emptySearchPath();
        currentTargetToEndPath = emptySearchPath();
        completedNodes.clear();
        playerToNodePathDistanceCache.clear();
        isFindingSegment.set(false);
        validNodeChain = null;
        currentTargetNode = null;
        endNode = null;
        lastPlayerPosition = null;
        pathRetryCount = 0;
        totalPathLength = 0.0;
        particleFlowOffset = 0.0;
        pathRefreshTicker = 0;
    }



}
