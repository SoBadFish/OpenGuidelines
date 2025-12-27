package org.sobadfish.guidelines.item;

import cn.nukkit.math.Vector3;

/**
 * 节点链中的单个节点
 */
public class GuideLineNode {
    public String nodeName; // 节点名称（如“节点1”“中途点A”）
    public NodePoint position; // 节点坐标

    public GuideLineNode(String nodeName, float x, float y, float z) {
        this.nodeName = nodeName;
        this.position = new NodePoint(x, y, z);
    }

    public Vector3 asVector3() {
        return position.asPoint();
    }

    public float getX() {
        return position.x;
    }

    public float getY() {
        return position.y;
    }

    public float getZ() {
        return position.z;
    }
}