package org.sobadfish.guidelines.path;

public enum Direction {
    NORTH(0, -1, false),
    SOUTH(0, 1, false),
    WEST(-1, 0, false),
    EAST(1, 0, false),
    NORTH_EAST(1, -1, true),
    NORTH_WEST(-1, -1, true),
    SOUTH_EAST(1, 1, true),
    SOUTH_WEST(-1, 1, true);

    public final int dx;
    public final int dz;
    public final boolean diagonal;

    Direction(int dx, int dz, boolean diagonal) {
        this.dx = dx;
        this.dz = dz;
        this.diagonal = diagonal;
    }
}
