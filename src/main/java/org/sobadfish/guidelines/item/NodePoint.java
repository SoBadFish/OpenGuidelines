package org.sobadfish.guidelines.item;

import cn.nukkit.math.Vector3;

import java.util.Objects;

public class NodePoint {
    public float x;
    public float y;
    public float z;

    public NodePoint parent;
    public float g;
    public float h;
    public float f;
    public boolean isClosed;
    public boolean isOpen;

    public NodePoint(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.g = Float.MAX_VALUE;
        this.h = 0;
        this.f = Float.MAX_VALUE;
        this.parent = null;
        this.isClosed = false;
        this.isOpen = false;
    }

    public float getX() { return x; }
    public float getY() { return y; }
    public float getZ() { return z; }
    public Vector3 asPoint() { return new Vector3(x, y, z); }

    // 曼哈顿距离（用于基础判断）
    public float distance(NodePoint other) {
        return Math.abs(x - other.x) + Math.abs(y - other.y) + Math.abs(z - other.z);
    }

    // 欧几里得距离（精准计算直线距离，优先使用）
    public float distanceEuclidean(NodePoint other) {
        float dx = x - other.x;
        float dy = y - other.y;
        float dz = z - other.z;
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        NodePoint nodePoint = (NodePoint) o;
        return Math.round(nodePoint.x) == Math.round(x) &&
                Math.round(nodePoint.y) == Math.round(y) &&
                Math.round(nodePoint.z) == Math.round(z);
    }

    @Override
    public int hashCode() {
        return Objects.hash(Math.round(x), Math.round(y), Math.round(z));
    }

    // 新增：方便调试的toString方法
    @Override
    public String toString() {
        return String.format("NodePoint[%.1f,%.1f,%.1f]", x, y, z);
    }
}