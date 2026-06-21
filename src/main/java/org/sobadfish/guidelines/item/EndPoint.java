package org.sobadfish.guidelines.item;

import cn.nukkit.level.Level;
import org.sobadfish.guidelines.path.SearchProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * 终点类（包含一个节点链）
 * 每个终点对应多个节点，按顺序组成路径
 */
public class EndPoint {
    public String name; // 终点名称
    public Level world; // 终点所属世界（
    public List<GuideLineNode> nodeChain; // 节点链
    public SearchProfile searchProfile;

    public EndPoint(String name, Level world) {
        this.name = name;
        this.world = world;
        this.nodeChain = new ArrayList<>(); // 初始化空节点链
        this.searchProfile = SearchProfile.PARKOUR_LIGHT;
    }

    /**
     * 给终点添加节点（添加到节点链末尾）
     */
    public void addNode(GuideLineNode node) {
        this.nodeChain.add(node);
    }

    /**
     * 修改终点下指定索引的节点
     */
    public boolean editNode(int index, GuideLineNode newNode) {
        if (index < 0 || index >= nodeChain.size()) {
            return false; // 索引越界
        }
        nodeChain.set(index, newNode);
        return true;
    }

    /**
     * 删除终点下指定索引的节点
     */
    public boolean removeNode(int index) {
        if (index < 0 || index >= nodeChain.size()) {
            return false;
        }
        nodeChain.remove(index);
        return true;
    }

    /**
     * 获取节点链的起点（第一个节点）
     */
    public GuideLineNode getStartNode() {
        return nodeChain.isEmpty() ? null : nodeChain.get(0);
    }

    /**
     * 获取节点链的终点（最后一个节点）
     */
    public GuideLineNode getFinalNode() {
        return nodeChain.isEmpty() ? null : nodeChain.get(nodeChain.size() - 1);
    }

    /**
     * 节点链是否为空
     */
    public boolean isNodeChainEmpty() {
        return nodeChain.isEmpty();
    }
}
