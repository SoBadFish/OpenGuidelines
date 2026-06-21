package org.sobadfish.guidelines.commands;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.level.Level;
import org.sobadfish.guidelines.OpenGuidelinesMainClass;
import org.sobadfish.guidelines.item.EndPoint;
import org.sobadfish.guidelines.item.GuideLineNode;
import org.sobadfish.guidelines.path.SearchProfile;


public class GuideLinesCommand extends Command {

    private final OpenGuidelinesMainClass plugin;

    public GuideLinesCommand(String name) {
        super(name, "指引寻路");
        this.plugin = OpenGuidelinesMainClass.INSTANCE;
        this.setUsage("§a用法：/gl help 查看所有指令");
    }

    @Override
    public boolean execute(CommandSender sender, String commandLabel, String[] args) {


        if (args.length == 0) {
            OpenGuidelinesMainClass.sendMessageToObject("&7/" + getName() + " &ehelp &a查看帮助", sender);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "help":
            case "?":
                sendHelpMessage(sender);
                break;
            case "start":
                handleStartGuide(sender, args); // 启动寻路（终点名称）
                break;
            case "end":
                handleEndGuide(sender); // 关闭寻路
                break;
            case "create":
                handleCreateEndPoint(sender, args); // 创建终点（OP）
                break;
            case "addnode":
                handleAddNodeToEndPoint(sender, args); // 给终点添加节点（OP）
                break;
            case "setnode":
                handleSetNode(sender, args); // 修改终点下的节点（OP）
                break;
            case "removenode":
                handleRemoveNodeOrEndPoint(sender, args); // 删除节点或终点（OP）
                break;
            case "setprofile":
                handleSetProfile(sender, args);
                break;
            case "list":
                handleListEndPoints(sender); // 查看所有终点和节点链
                break;
            default:
                OpenGuidelinesMainClass.sendMessageToObject("&c未知指令！输入 /gl help 查看帮助", sender);
                break;
        }
        return true;
    }

    /**
     * 发送帮助信息（分普通玩家和OP）
     */
    private void sendHelpMessage(CommandSender sender) {
        OpenGuidelinesMainClass.sendMessageToObject("&a===== 寻路指引命令帮助 =====", sender);
        OpenGuidelinesMainClass.sendMessageToObject("&7/" + getName() + " &estart [终点名称] &a- 开启到指定终点的寻路", sender);
        OpenGuidelinesMainClass.sendMessageToObject("&7/" + getName() + " &eend &a- 关闭当前寻路指引", sender);
        OpenGuidelinesMainClass.sendMessageToObject("&7/" + getName() + " &elist &a- 查看所有终点和节点链", sender);

        if (sender.isOp() || sender.hasPermission("guidelines.admin")) { // OP/管理员命令
            OpenGuidelinesMainClass.sendMessageToObject("&a===== 管理员命令 =====", sender);
            OpenGuidelinesMainClass.sendMessageToObject("&7/" + getName() + " &ecreate [终点名称] &a- 创建新终点（空节点链）", sender);
            OpenGuidelinesMainClass.sendMessageToObject("&7/" + getName() + " &eaddnode [终点名称] [节点名称] &a- 在终点添加节点（使用脚下位置）", sender);
            OpenGuidelinesMainClass.sendMessageToObject("&7/" + getName() + " &esetnode [终点名称] [节点索引] [新节点名称] &a- 修改终点下的节点（脚下位置）", sender);
            OpenGuidelinesMainClass.sendMessageToObject("&7/" + getName() + " &eremovenode [终点名称] [节点索引] &a- 删除终点下的指定节点", sender);
            OpenGuidelinesMainClass.sendMessageToObject("&7/" + getName() + " &eremovenode [终点名称] &a- 直接删除整个终点", sender);
            OpenGuidelinesMainClass.sendMessageToObject("&7/" + getName() + " &esetprofile [终点名称] [NORMAL|PARKOUR_LIGHT|PARKOUR_FULL] &a- 设置终点寻路档位", sender);
        }
    }

    /**
     * 启动寻路
     */
    private void handleStartGuide(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            OpenGuidelinesMainClass.sendMessageToObject("&c仅玩家可使用该命令！", sender);
            return;
        }

        if (args.length < 2) {
            OpenGuidelinesMainClass.sendMessageToObject("&c参数错误！正确用法：/gl start [终点名称]", sender);
            return;
        }

        String endPointName = args[1];
        plugin.startEndPointPathFinding(player, endPointName);
    }

    /**
     * 关闭寻路
     */
    private void handleEndGuide(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            OpenGuidelinesMainClass.sendMessageToObject("&c仅玩家可使用该命令！", sender);
            return;
        }
        plugin.closeByPlayer(player);
    }

    /**
     * 创建新终点（空节点链）
     */
    private void handleCreateEndPoint(CommandSender sender, String[] args) {
        if (!sender.isOp() && !sender.hasPermission("guidelines.admin")) {
            OpenGuidelinesMainClass.sendMessageToObject("&c你没有管理权限！", sender);
            return;
        }

        if (!(sender instanceof Player player)) {
            OpenGuidelinesMainClass.sendMessageToObject("&c仅玩家可创建终点（使用当前所在世界）！", sender);
            return;
        }

        if (args.length != 2) {
            OpenGuidelinesMainClass.sendMessageToObject("&c参数错误！正确用法：/gl create [终点名称]", sender);
            return;
        }

        String endPointName = args[1];
        Level world = player.getLevel();
        boolean success = plugin.createEndPoint(endPointName, world);
        if (success) {
            OpenGuidelinesMainClass.sendMessageToObject("&a终点「" + endPointName + "」创建成功（世界：" + world.getFolderName() + "）", sender);
        } else {
            OpenGuidelinesMainClass.sendMessageToObject("&c终点「" + endPointName + "」已存在！", sender);
        }
    }

    /**
     * 给指定终点添加节点（使用玩家脚下位置）
     */
    private void handleAddNodeToEndPoint(CommandSender sender, String[] args) {
        if (!sender.isOp() && !sender.hasPermission("guidelines.admin")) {
            OpenGuidelinesMainClass.sendMessageToObject("&c你没有管理权限！", sender);
            return;
        }

        if (!(sender instanceof Player player)) {
            OpenGuidelinesMainClass.sendMessageToObject("&c仅玩家可添加节点（使用脚下位置）！", sender);
            return;
        }

        if (args.length != 3) {
            OpenGuidelinesMainClass.sendMessageToObject("&c参数错误！正确用法：/gl addnode [终点名称] [节点名称]", sender);
            return;
        }

        String endPointName = args[1];
        String nodeName = args[2];
        // 获取玩家脚下位置
        GuideLineNode node = new GuideLineNode(
                nodeName,
                (float) player.getX(),
                (float) player.getY(),
                (float) player.getZ()
        );

        boolean success = plugin.addNodeToEndPoint(endPointName, node);
        if (success) {
            OpenGuidelinesMainClass.sendMessageToObject("&a已给终点「" + endPointName + "」添加节点「" + nodeName + "」", sender);
        } else {
            OpenGuidelinesMainClass.sendMessageToObject("&c终点「" + endPointName + "」不存在！", sender);
        }
    }

    /**
     * 修改终点下的指定节点（使用玩家脚下位置）
     */
    private void handleSetNode(CommandSender sender, String[] args) {
        if (!sender.isOp() && !sender.hasPermission("guidelines.admin")) {
            OpenGuidelinesMainClass.sendMessageToObject("&c你没有管理权限！", sender);
            return;
        }

        if (!(sender instanceof Player player)) {
            OpenGuidelinesMainClass.sendMessageToObject("&c仅玩家可修改节点（使用脚下位置）！", sender);
            return;
        }

        if (args.length != 4) {
            OpenGuidelinesMainClass.sendMessageToObject("&c参数错误！正确用法：/gl setnode [终点名称] [节点索引] [新节点名称]", sender);
            return;
        }

        String endPointName = args[1];
        int nodeIndex;
        try {
            nodeIndex = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            OpenGuidelinesMainClass.sendMessageToObject("&c节点索引必须是数字！", sender);
            return;
        }
        String newNodeName = args[3];

        // 新节点坐标（玩家脚下）
        GuideLineNode newNode = new GuideLineNode(
                newNodeName,
                (float) player.getX(),
                (float) player.getY(),
                (float) player.getZ()
        );

        boolean success = plugin.editEndPointNode(endPointName, nodeIndex, newNode);
        if (success) {
            OpenGuidelinesMainClass.sendMessageToObject("&a已修改终点「" + endPointName + "」的节点[" + nodeIndex + "]为「" + newNodeName + "」", sender);
        } else {
            OpenGuidelinesMainClass.sendMessageToObject("&c终点不存在或节点索引越界！", sender);
        }
    }

    private void handleSetProfile(CommandSender sender, String[] args) {
        if (!sender.isOp() && !sender.hasPermission("guidelines.admin")) {
            OpenGuidelinesMainClass.sendMessageToObject("&c你没有管理权限！", sender);
            return;
        }

        if (args.length != 3) {
            OpenGuidelinesMainClass.sendMessageToObject("&c参数错误！正确用法：/gl setprofile [终点名称] [NORMAL|PARKOUR_LIGHT|PARKOUR_FULL]", sender);
            return;
        }

        SearchProfile searchProfile = SearchProfile.fromName(args[2]);
        boolean success = plugin.setEndPointSearchProfile(args[1], searchProfile);
        if (success) {
            OpenGuidelinesMainClass.sendMessageToObject("&a已将终点「" + args[1] + "」的寻路档位设置为：" + searchProfile.name(), sender);
        } else {
            OpenGuidelinesMainClass.sendMessageToObject("&c终点「" + args[1] + "」不存在！", sender);
        }
    }

    /**
     * 删除节点或终点
     */
    private void handleRemoveNodeOrEndPoint(CommandSender sender, String[] args) {
        if (!sender.isOp() && !sender.hasPermission("guidelines.admin")) {
            OpenGuidelinesMainClass.sendMessageToObject("&c你没有管理权限！", sender);
            return;
        }

        if (args.length == 2) {
            // 删除整个终点
            String endPointName = args[1];
            boolean success = plugin.deleteEndPointOrNode(endPointName, null);
            if (success) {
                OpenGuidelinesMainClass.sendMessageToObject("&a已删除终点「" + endPointName + "」", sender);
            } else {
                OpenGuidelinesMainClass.sendMessageToObject("&c终点「" + endPointName + "」不存在！", sender);
            }
        } else if (args.length == 3) {
            // 删除终点下的指定节点
            String endPointName = args[1];
            int nodeIndex;
            try {
                nodeIndex = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                OpenGuidelinesMainClass.sendMessageToObject("&c节点索引必须是数字！", sender);
                return;
            }

            boolean success = plugin.deleteEndPointOrNode(endPointName, nodeIndex);
            if (success) {
                OpenGuidelinesMainClass.sendMessageToObject("&a已删除终点「" + endPointName + "」的节点[" + nodeIndex + "]", sender);
            } else {
                OpenGuidelinesMainClass.sendMessageToObject("&c终点不存在或节点索引越界！", sender);
            }
        } else {
            OpenGuidelinesMainClass.sendMessageToObject("&c参数错误！正确用法：/gl removenode [终点名称] [节点索引] 或 /gl removenode [终点名称]", sender);
        }
    }

    /**
     * 查看所有终点和节点链
     */
    private void handleListEndPoints(CommandSender sender) {
        if (plugin.END_POINT_MAP.isEmpty()) {
            OpenGuidelinesMainClass.sendMessageToObject("&a当前没有任何终点！", sender);
            return;
        }

        OpenGuidelinesMainClass.sendMessageToObject("&a===== 所有终点（共 " + plugin.END_POINT_MAP.size() + " 个）=====", sender);
        for (EndPoint endPoint : plugin.END_POINT_MAP.values()) {
            OpenGuidelinesMainClass.sendMessageToObject("&7终点名称：" + endPoint.name + " | 世界：" + endPoint.world.getFolderName() + " | 档位：" + endPoint.searchProfile.name() + " | 节点数：" + endPoint.nodeChain.size(), sender);
            // 显示节点链
            for (int i = 0; i < endPoint.nodeChain.size(); i++) {
                GuideLineNode node = endPoint.nodeChain.get(i);
                String location = String.format("%.1f:%.1f:%.1f", node.getX(), node.getY(), node.getZ());
                OpenGuidelinesMainClass.sendMessageToObject("&7  节点[" + i + "]：" + node.nodeName + " | 位置：" + location, sender);
            }
        }
    }
}
