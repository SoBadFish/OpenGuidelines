package org.sobadfish.guidelines;

import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.entity.EntityHuman;
import cn.nukkit.level.Level;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.scheduler.TaskHandler;
import cn.nukkit.utils.TextFormat;
import org.sobadfish.guidelines.commands.GuideLinesCommand;
import org.sobadfish.guidelines.item.EndPoint;
import org.sobadfish.guidelines.item.GuideLineNode;
import org.sobadfish.guidelines.item.NodePoint;
import org.sobadfish.guidelines.path.SearchProfile;
import org.sobadfish.guidelines.path.SearchPath;
import org.sobadfish.guidelines.task.DisplayMultiSegmentPathTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class OpenGuidelinesMainClass extends PluginBase {


    // 核心变更：存储「终点名称→终点对象（含节点链）」
    public Map<String, EndPoint> END_POINT_MAP = new ConcurrentHashMap<>();

    public static OpenGuidelinesMainClass INSTANCE;
    public static final String PLUGIN_NAME = "&f[&b寻路&f]";
    public LinkedHashMap<String, TaskHandler> PLAYER_GUIDELINES_TASK = new LinkedHashMap<>();

    // 路径缓存：key=终点名-节点1-节点2，value=缓存路径（复用分段路径）
    public Map<String, SearchPath> PATH_CACHE = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        INSTANCE = this;
        saveDefaultConfig();
        reloadConfig();
        loadEndPoints();
        this.getServer().getCommandMap().register("guideline", new GuideLinesCommand("gl"));
        sendMessageToConsole("&a指引路线插件加载成功 author: 1586235767 ");
    }

    /**
     * 从配置文件加载终点和节点链
     */
    public void loadEndPoints() {
        END_POINT_MAP.clear();
        Map<String, Object> config = getConfig().getAll();

        for (Map.Entry<String, Object> entry : config.entrySet()) {
            String endPointName = entry.getKey();
            Object value = entry.getValue();

            if (value instanceof Map) {
                Map<String, Object> endPointConfig = (Map<String, Object>) value;
                String worldName = (String) endPointConfig.getOrDefault("world", "world");
                String profileName = (String) endPointConfig.getOrDefault("searchProfile", SearchProfile.PARKOUR_LIGHT.name());
                List<Map<String, Object>> nodesConfig = (List<Map<String, Object>>) endPointConfig.getOrDefault("nodes", new ArrayList<>());

                // 获取世界
                Level world = Server.getInstance().getLevelByName(worldName);
                if (world == null) {
                    sendMessageToConsole("&c配置错误：终点「" + endPointName + "」的世界「" + worldName + "」不存在");
                    continue;
                }

                // 创建终点对象
                EndPoint endPoint = new EndPoint(endPointName, world);
                endPoint.searchProfile = SearchProfile.fromName(profileName);

                // 加载节点链
                for (int i = 0; i < nodesConfig.size(); i++) {
                    Map<String, Object> nodeConfig = nodesConfig.get(i);
                    String nodeName = (String) nodeConfig.getOrDefault("nodeName", "节点" + (i + 1));
                    String location = (String) nodeConfig.getOrDefault("location", "0:0:0");

                    // 解析坐标
                    String[] coords = location.split(":");
                    if (coords.length != 3) {
                        sendMessageToConsole("&c配置错误：终点「" + endPointName + "」的节点「" + nodeName + "」坐标格式错误");
                        continue;
                    }

                    try {
                        float x = Float.parseFloat(coords[0]);
                        float y = Float.parseFloat(coords[1]);
                        float z = Float.parseFloat(coords[2]);
                        GuideLineNode node = new GuideLineNode(nodeName, x, y, z);
                        endPoint.addNode(node);
                    } catch (NumberFormatException e) {
                        sendMessageToConsole("&c配置错误：终点「" + endPointName + "」的节点「" + nodeName + "」坐标无效");
                    }
                }

                // 添加到终点地图
                END_POINT_MAP.put(endPointName, endPoint);
                sendMessageToConsole("&a加载终点：「" + endPointName + "」（世界：" + worldName + "，节点数：" + endPoint.nodeChain.size() + "）");
            }
        }

        sendMessageToConsole("&a共加载 " + END_POINT_MAP.size() + " 个终点");
    }

    /**
     * 创建新终点（空节点链）
     */
    public boolean createEndPoint(String endPointName, Level world) {
        if (END_POINT_MAP.containsKey(endPointName)) {
            return false; // 终点已存在
        }
        EndPoint endPoint = new EndPoint(endPointName, world);
        END_POINT_MAP.put(endPointName, endPoint);
        saveEndPointToConfig(endPoint); // 保存到配置
        sendMessageToConsole("&a创建终点：「" + endPointName + "」（世界：" + world.getFolderName() + "）");
        return true;
    }

    /**
     * 给指定终点添加节点（添加到节点链末尾）
     */
    public boolean addNodeToEndPoint(String endPointName, GuideLineNode node) {
        EndPoint endPoint = END_POINT_MAP.get(endPointName);
        if (endPoint == null) {
            return false; // 终点不存在
        }
        endPoint.addNode(node);
        saveEndPointToConfig(endPoint); // 保存到配置
        // 清除该终点的路径缓存
        clearEndPointCache(endPointName);
        sendMessageToConsole("&a给终点「" + endPointName + "」添加节点：「" + node.nodeName + "」（坐标：" + node.getX() + ":" + node.getY() + ":" + node.getZ() + "）");
        return true;
    }

    /**
     * 修改指定终点下的节点
     */
    public boolean editEndPointNode(String endPointName, int nodeIndex, GuideLineNode newNode) {
        EndPoint endPoint = END_POINT_MAP.get(endPointName);
        if (endPoint == null) {
            return false; // 终点不存在
        }
        boolean success = endPoint.editNode(nodeIndex, newNode);
        if (success) {
            saveEndPointToConfig(endPoint);
            clearEndPointCache(endPointName);
            sendMessageToConsole("&a修改终点「" + endPointName + "」的节点[" + nodeIndex + "]为：「" + newNode.nodeName + "」");
        }
        return success;
    }

    public boolean setEndPointSearchProfile(String endPointName, SearchProfile searchProfile) {
        EndPoint endPoint = END_POINT_MAP.get(endPointName);
        if (endPoint == null) {
            return false;
        }
        endPoint.searchProfile = searchProfile;
        saveEndPointToConfig(endPoint);
        clearEndPointCache(endPointName);
        sendMessageToConsole("&a设置终点「" + endPointName + "」的寻路档位为：" + searchProfile.name());
        return true;
    }

    /**
     * 删除指定终点或终点下的节点
     */
    public boolean deleteEndPointOrNode(String endPointName, Integer nodeIndex) {
        if (nodeIndex == null) {
            // 删除整个终点
            if (!END_POINT_MAP.containsKey(endPointName)) {
                return false;
            }
            END_POINT_MAP.remove(endPointName);
            getConfig().remove(endPointName);
            saveConfig();
            clearEndPointCache(endPointName);
            sendMessageToConsole("&a删除终点：「" + endPointName + "」");
            return true;
        } else {
            // 删除终点下的指定节点
            EndPoint endPoint = END_POINT_MAP.get(endPointName);
            if (endPoint == null) {
                return false;
            }
            boolean success = endPoint.removeNode(nodeIndex);
            if (success) {
                saveEndPointToConfig(endPoint);
                clearEndPointCache(endPointName);
                sendMessageToConsole("&a删除终点「" + endPointName + "」的节点[" + nodeIndex + "]");
            }
            return success;
        }
    }

    /**
     * 保存终点配置到文件
     */
    private void saveEndPointToConfig(EndPoint endPoint) {
        Map<String, Object> endPointConfig = new HashMap<>();
        endPointConfig.put("world", endPoint.world.getFolderName());
        endPointConfig.put("searchProfile", endPoint.searchProfile.name());

        // 保存节点链
        List<Map<String, Object>> nodesConfig = new ArrayList<>();
        for (GuideLineNode node : endPoint.nodeChain) {
            Map<String, Object> nodeConfig = new HashMap<>();
            nodeConfig.put("nodeName", node.nodeName);
            nodeConfig.put("location", node.getX() + ":" + node.getY() + ":" + node.getZ());
            nodesConfig.add(nodeConfig);
        }
        endPointConfig.put("nodes", nodesConfig);

        // 写入配置并保存
        getConfig().set(endPoint.name, endPointConfig);
        saveConfig();
    }

    /**
     * 清除指定终点的路径缓存
     */
    private void clearEndPointCache(String endPointName) {
        List<String> cacheKeysToRemove = new ArrayList<>();
        for (String key : PATH_CACHE.keySet()) {
            if (key.startsWith(endPointName + "-")) {
                cacheKeysToRemove.add(key);
            }
        }
        cacheKeysToRemove.forEach(PATH_CACHE::remove);
    }

    /**
     * 核心：启动终点寻路（使用配置的节点链分段寻路）
     */
    public void startEndPointPathFinding(Player player, String endPointName) {
        EndPoint endPoint = END_POINT_MAP.get(endPointName);
        if (endPoint == null) {
            sendMessageToObject("&c目标「" + endPointName + "」不存在！", player);
            return;
        }

        // 检查世界是否一致
        if (!player.getLevel().equals(endPoint.world)) {
            sendMessageToObject("&c目标「" + endPoint.world.getFolderName() + "」不在同一张地图！", player);
            return;
        }

        // 检查节点链是否为空
        if (endPoint.isNodeChainEmpty()) {
            sendMessageToObject("&c目标「" + endPointName + "」未配置任何节点，请先添加节点！", player);
            return;
        }

        // 启动分段寻路任务（直接使用配置的节点链）
        startMultiSegmentPathTask(player, endPoint);
    }

    /**
     * 启动分段寻路任务（复用之前的分段逻辑，直接传入配置的节点链）
     */
    private void startMultiSegmentPathTask(Player player, EndPoint endPoint) {
        // 先关闭玩家当前任务
        closeByPlayer(player);

        // 转换为分段寻路需要的节点链格式（GuideLineNode → 适配任务）
        List<GuideLineNode> nodeChain = endPoint.nodeChain;
        DisplayMultiSegmentPathTask task = new DisplayMultiSegmentPathTask(
                this,
                player,
                nodeChain,
                endPoint.name,
                endPoint.searchProfile
        );
        TaskHandler taskHandler = getServer().getScheduler().scheduleRepeatingTask(this, task, 4);
        PLAYER_GUIDELINES_TASK.put(player.getName(), taskHandler);

        sendMessageToObject("&a已启动寻路：「" + endPoint.name + "」，" , player);
    }

    // 以下方法保持不变（仅适配新数据结构）
    @Override
    public void onDisable() {
        for (TaskHandler handler : PLAYER_GUIDELINES_TASK.values()) {
            getServer().getScheduler().cancelTask(handler.getTaskId());
        }
        PLAYER_GUIDELINES_TASK.clear();
        PATH_CACHE.clear();
        sendMessageToConsole("&a指引路线插件已卸载");
    }

    public void closeByPlayer(Player player) {
        if (PLAYER_GUIDELINES_TASK.containsKey(player.getName())) {
            getServer().getScheduler().cancelTask(PLAYER_GUIDELINES_TASK.get(player.getName()).getTaskId());
            PLAYER_GUIDELINES_TASK.remove(player.getName());
            sendMessageToObject("寻路指引已关闭", player);
        }
    }

    public Set<String> getEndPointNames() {
        return END_POINT_MAP.keySet();
    }

    public EndPoint getEndPoint(String endPointName) {
        return END_POINT_MAP.get(endPointName);
    }

    public static void sendMessageToObject(String msg, Object o) {
        String message = TextFormat.colorize('&', PLUGIN_NAME + " &r" + msg);
        if (o != null) {
            if (o instanceof Player) {
                if (((Player) o).isOnline()) {
                    ((Player) o).sendMessage(message);
                    return;
                }
            }
            if (o instanceof EntityHuman) {
                message = ((EntityHuman) o).getName() + "->" + message;
            }
        }
        INSTANCE.getLogger().info(message);
    }

    public static void sendMessageToConsole(String msg) {
        sendMessageToObject(msg, null);
    }
}
