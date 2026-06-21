package org.sobadfish.guidelines.path;

public class ParkourState {
    public final int x;
    public final int y;
    public final int z;
    public final MoveMode mode;

    public ParkourState parent;
    public ActionType parentAction;
    public float g = Float.MAX_VALUE;
    public float h;
    public float f = Float.MAX_VALUE;

    public ParkourState(int x, int y, int z, MoveMode mode) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.mode = mode;
    }

    public long key() {
        long packedX = (((long) x) & 0x1FFFFFL) << 43;
        long packedY = (((long) y) & 0x3FFFFL) << 25;
        long packedZ = (((long) z) & 0x1FFFFFL) << 4;
        return packedX | packedY | packedZ | mode.ordinal();
    }
}
