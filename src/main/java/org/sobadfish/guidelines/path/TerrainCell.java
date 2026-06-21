package org.sobadfish.guidelines.path;

public class TerrainCell {
    public static final TerrainCell OUT_OF_BOUNDS = new TerrainCell(true, false, false, false, false, false, false, false, false, false);

    private final boolean solid;
    private final boolean passThrough;
    private final boolean liquid;
    private final boolean climbable;
    private final boolean cobweb;
    private final boolean openDoor;
    private final boolean slab;
    private final boolean stairs;
    private final boolean carpet;
    private final boolean glassPane;

    public TerrainCell(boolean solid,
                       boolean passThrough,
                       boolean liquid,
                       boolean climbable,
                       boolean cobweb,
                       boolean openDoor,
                       boolean slab,
                       boolean stairs,
                       boolean carpet,
                       boolean glassPane) {
        this.solid = solid;
        this.passThrough = passThrough;
        this.liquid = liquid;
        this.climbable = climbable;
        this.cobweb = cobweb;
        this.openDoor = openDoor;
        this.slab = slab;
        this.stairs = stairs;
        this.carpet = carpet;
        this.glassPane = glassPane;
    }

    public boolean isLiquid() {
        return liquid;
    }

    public boolean isClimbable() {
        return climbable;
    }

    public boolean isSupportiveSurface() {
        return openDoor || solid || slab || stairs || carpet;
    }

    public boolean isBodyPassable(boolean allowLiquid) {
        if (glassPane) {
            return false;
        }
        if (openDoor || climbable || cobweb) {
            return true;
        }
        if (liquid) {
            return allowLiquid;
        }
        return !solid || passThrough;
    }
}
