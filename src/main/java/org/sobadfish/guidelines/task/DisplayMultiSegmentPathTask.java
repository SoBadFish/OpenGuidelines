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
    private final AtomicBoolean isFindingSegment = new AtomicBoolean(false);
    // 缓存：节点→终点的可通行路径距离
    private static final Map<String, Double> NODE_TO_END_PATH_DISTANCE_CACHE = new ConcurrentHashMap<>();
    // 缓存：玩家→节点的可通行路径距离（实时更新）
    private final Map<String, Double> playerToNodePathDistanceCache = new ConcurrentHashMap<>();
    // 已完成的节点（到达后移除，避免重复指引）
    private final List<GuideLineNode> completedNodes = new ArrayList<>();

    private List<NodePoint> playerToCurrentTargetPath = new ArrayList<>(); // 玩家 -》当前目标节点（可通行路径）
    private List<NodePoint> currentTargetToEndPath = new ArrayList<>(); // 当前目标节点→终点（可通行路径）
    private final List<NodePoint> totalPath = new ArrayList<>(); // 最终可通行路线
    private final List<NodePoint> particleSpawnPoints = new ArrayList<>(); // 粒子发射点
    private final List<Double> pathSegmentLengths = new ArrayList<>(); // 每段可通行路径的长度（相邻节点间）
    private final double playerToEndPathDistance = 0.0; // 玩家→终点的可通行路径距离

    // 配置参数
    private static final double NODE_TRIGGER_DISTANCE = 3; // 到达节点的判定距离
    private static final int PATH_RETRY_COUNT = 3; // 增加重试次数，确保路径加载成功

    private static final double PARTICLE_INTERVAL = 0.5; // 每3格可通行路径显示粒子运动路径
    private static final double CORNER_MIN_PATH_LENGTH = 0.5; // 拐角前后路径段最小长度
    private static final double CORNER_DEVIATION_THRESHOLD = 0.3; // 拐角偏离阈值
    private GuideLineNode endNode; // 终点节点
    private GuideLineNode currentTargetNode; // 当前目标节点（动态切换）
    private List<GuideLineNode> validNodeChain; // 有效节点链（未完成的节点+终点）
    private NodePoint lastPlayerPosition;
    private int pathRetryCount = 0;

    public DisplayMultiSegmentPathTask(OpenGuidelinesMainClass owner, Player player, List<GuideLineNode> fullNodeChain, String targetName) {
        super(owner);
        this.player = player;
        this.fullNodeChain = fullNodeChain;
        this.targetName = targetName;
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
        String playerToOldTargetCacheKey = targetName + "-realtime-player-" + player.getUniqueId() + "-" + (completedNodes.isEmpty() ? "" : getNodeCacheKey(completedNodes.get(completedNodes.size() - 1)));
        owner.PATH_CACHE.remove(playerToOldTargetCacheKey);

        // 清除“旧目标节点→终点”的缓存
        StringBuilder oldGlobalCacheKey = new StringBuilder(targetName + "-global-");
        for (int i = validNodeChain.indexOf(currentTargetNode) - 1; i >= 0; i--) {
            oldGlobalCacheKey.append(getNodeCacheKey(validNodeChain.get(i))).append("-");
        }
        oldGlobalCacheKey.append(getNodeCacheKey(endNode));
        owner.PATH_CACHE.remove(oldGlobalCacheKey.toString());

        // 清空旧路径列表
        playerToCurrentTargetPath.clear();
        currentTargetToEndPath.clear();
        totalPath.clear();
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
            String cacheKey = targetName + "-node-to-end-" + getNodeCacheKey(node);
            if (owner.PATH_CACHE.containsKey(cacheKey)) {
                // 从路径缓存计算距离
                List<NodePoint> path = owner.PATH_CACHE.get(cacheKey);
                double distance = calculatePathTotalLength(path);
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
                                double distance = calculatePathTotalLength(path);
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

        // 1. 添加玩家→当前目标节点的路径（保留更多节点，避免过滤过度）
        if (!playerToCurrentTargetPath.isEmpty()) {
            for (NodePoint point : playerToCurrentTargetPath) {
                if (point.distance(lastPlayerPosition) > 0.1) { // 降低过滤阈值，保留更多路径点
                    totalPath.add(point);
                }
            }
        }

        // 2. 添加当前目标节点→终点的路径（宽松去重，确保后续路线完整）
        if (!currentTargetToEndPath.isEmpty()) {
            for (NodePoint point : currentTargetToEndPath) {
                boolean isDuplicate = false;
                for (NodePoint existing : totalPath) {
                    if (point.distance(existing) < 1.0) { // 增大去重阈值，避免误判重复
                        isDuplicate = true;
                        break;
                    }
                }
                if (!isDuplicate) {
                    totalPath.add(point);
                }
            }
        }

        // 特殊处理：若路径过短，直接添加当前目标节点和终点（确保路线不中断）
        if (totalPath.size() < 2 && currentTargetNode != null) {
            if (!totalPath.contains(currentTargetNode.position)) {
                totalPath.add(currentTargetNode.position);
            }
            if (!totalPath.contains(endNode.position)) {
                totalPath.add(endNode.position);
            }
        }
    }

    /**
     * 计算每段可通行路径的长度（相邻节点间，寻路算法保证无障碍物）
     */
    private void calculatePathSegmentLengths() {
        pathSegmentLengths.clear();
        if (totalPath.size() < 2) return;

        for (int i = 0; i < totalPath.size() - 1; i++) {
            NodePoint prev = totalPath.get(i);
            NodePoint curr = totalPath.get(i + 1);
            // 寻路算法的相邻节点是可通行的，直线距离=实际路径段长度
            double segmentLength = prev.distance(curr);
            pathSegmentLengths.add(segmentLength);
        }
    }

    /**
     * 生成粒子发射点（按可通行路径距离，过滤过近拐角）
     */
    private void generateParticleSpawnPoints() {
        particleSpawnPoints.clear();
        if (totalPath.size() < 2 || pathSegmentLengths.isEmpty()) return;

        double accumulatedPathLength = 0.0;
        NodePoint previousPoint = totalPath.get(0);
        particleSpawnPoints.add(previousPoint); // 起点必加

        for (int i = 0; i < pathSegmentLengths.size(); i++) {
            double segmentLength = pathSegmentLengths.get(i);
            accumulatedPathLength += segmentLength;
            NodePoint currentPoint = totalPath.get(i + 1);

            // 每累计3格可通行路径，添加发射点（支持不足3格时也添加，避免断点）
            if (accumulatedPathLength >= PARTICLE_INTERVAL || i == pathSegmentLengths.size() - 1) {
                // 检查是否为过近拐角（用路径段长度判断，而非直线距离）
                if (!isTooCloseCornerByPath(i + 1)) {
                    particleSpawnPoints.add(currentPoint);
                }
                // 不足3格时不重置累计长度，确保后续能继续累加
                if (accumulatedPathLength >= PARTICLE_INTERVAL) {
                    accumulatedPathLength = 0.0;
                }
            }

            previousPoint = currentPoint;
        }

        // 终点必加（确保路线收尾）
        NodePoint endPoint = totalPath.get(totalPath.size() - 1);
        if (!particleSpawnPoints.contains(endPoint) && !isTooCloseCornerByPath(totalPath.size() - 1)) {
            particleSpawnPoints.add(endPoint);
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
        if (particleSpawnPoints.size() < 2) return;

        Level level = player.getLevel();
        for (int i = 0; i < particleSpawnPoints.size() - 1; i++) {
            NodePoint spawnPoint = particleSpawnPoints.get(i);
            NodePoint nextSpawnPoint = particleSpawnPoints.get(i + 1);
            // 2. 归一化方向向量
            double dirX = nextSpawnPoint.x - spawnPoint.x;
            double dirY = nextSpawnPoint.y - spawnPoint.y;
            double dirZ = nextSpawnPoint.z - spawnPoint.z;
            double dirLength = Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
            if (dirLength < 0.001) {
                continue; // 方向无效，跳过
            }


            GenerateParticleUtils.addGuidelinesParticle(
                    level,
                    spawnPoint.asPoint().add(0, 0.15, 0),
                    player
            );
        }
    }


    /**
     * 计算一条路径的总可通行长度
     */
    private double calculatePathTotalLength(List<NodePoint> path) {
        double totalLength = 0.0;
        for (int i = 0; i < path.size() - 1; i++) {
            totalLength += path.get(i).distance(path.get(i + 1));
        }
        return totalLength;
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
        String cacheKey = targetName + "-realtime-player-" + player.getUniqueId() + "-" + getNodeCacheKey(currentTargetNode);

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
                        playerToCurrentTargetPath = new ArrayList<>(path);
                    } else {
                        // 路径失败，用直线节点列表兜底（确保路线不中断）
                        playerToCurrentTargetPath.clear();
                        playerToCurrentTargetPath.add(playerPos);
                        playerToCurrentTargetPath.add(currentTargetNode.position);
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
            currentTargetToEndPath.clear();
            // 直接添加终点，确保路线完整
            currentTargetToEndPath.add(endNode.position);
            return;
        }

        // 生成缓存key
        StringBuilder keyBuilder = new StringBuilder(targetName + "-global-");
        for (int i = 0; i < nextNodeChain.size(); i++) {
            keyBuilder.append(getNodeCacheKey(nextNodeChain.get(i)));
            if (i < nextNodeChain.size() - 1) {
                keyBuilder.append("-");
            }
        }
        String cacheKey = keyBuilder.toString();

        // 强制刷新时清除旧缓存
        if (forceRefresh) {
            owner.PATH_CACHE.remove(cacheKey);
        }

        NodePoint start = currentTargetNode.position;
        NodePoint end = endNode.position;

        submitAsyncPathFindTask(
                start,
                end,
                cacheKey,
                true, // 缓存（节点位置固定）
                true,
                (path) -> {
                    if (path != null && !path.isEmpty()) {
                        currentTargetToEndPath = new ArrayList<>(path);
                    } else {
                        // 路径失败，用节点链直线兜底（确保后续路线可见）
                        currentTargetToEndPath.clear();
                        for (GuideLineNode node : nextNodeChain) {
                            currentTargetToEndPath.add(node.position);
                        }
                    }
                }
        );
    }

    /**
     * 异步寻路任务提交（支持回调）
     */
    private void submitAsyncPathFindTask(NodePoint start, NodePoint end, String cacheKey, boolean needCache, boolean isGlobalPath, PathCallback callback) {
        if (needCache && owner.PATH_CACHE.containsKey(cacheKey)) {
            callback.onPathFound(new ArrayList<>(owner.PATH_CACHE.get(cacheKey)));
            pathRetryCount = 0;
            return;
        }

        if (isFindingSegment.compareAndSet(false, true)) {
            AsyncPathFindTask pathFindTask = new AsyncPathFindTask(
                    player.getLevel(),
                    start,
                    end,
                    path -> {
                        try {
                            if (path != null && !path.isEmpty()) {
                                if (needCache) {
                                    owner.PATH_CACHE.put(cacheKey, path);
                                }
                                callback.onPathFound(new ArrayList<>(path));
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
        void onPathFound(List<NodePoint> path);
    }

    /**
     * 生成节点的唯一缓存key（避免同名节点冲突）
     */
    private String getNodeCacheKey(GuideLineNode node) {
        return node.nodeName + "_" + node.getX() + "_" + node.getY() + "_" + node.getZ();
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
        playerToCurrentTargetPath.clear();
        currentTargetToEndPath.clear();
        completedNodes.clear();
        playerToNodePathDistanceCache.clear();
        isFindingSegment.set(false);
        validNodeChain = null;
        currentTargetNode = null;
        endNode = null;
        lastPlayerPosition = null;
        pathRetryCount = 0;
    }



}