package org.sobadfish.guidelines.path;

/**
 * 寻路档位配置
 */
public enum SearchProfile {
    NORMAL(false, false, false, true, false, 20, 8, 3500, 3),
    PARKOUR_LIGHT(true, true, false, true, false, 24, 10, 6000, 4),
    PARKOUR_FULL(true, true, true, true, false, 32, 14, 9000, 6);

    private final boolean allowGapJump;
    private final boolean allowRunJump;
    private final boolean allowAdvancedJump;
    private final boolean allowClimb;
    private final boolean allowLiquid;
    private final int horizontalPadding;
    private final int verticalPadding;
    private final int maxExpandedNodes;
    private final int maxDropHeight;

    SearchProfile(boolean allowGapJump,
                  boolean allowRunJump,
                  boolean allowAdvancedJump,
                  boolean allowClimb,
                  boolean allowLiquid,
                  int horizontalPadding,
                  int verticalPadding,
                  int maxExpandedNodes,
                  int maxDropHeight) {
        this.allowGapJump = allowGapJump;
        this.allowRunJump = allowRunJump;
        this.allowAdvancedJump = allowAdvancedJump;
        this.allowClimb = allowClimb;
        this.allowLiquid = allowLiquid;
        this.horizontalPadding = horizontalPadding;
        this.verticalPadding = verticalPadding;
        this.maxExpandedNodes = maxExpandedNodes;
        this.maxDropHeight = maxDropHeight;
    }

    public boolean isAllowGapJump() {
        return allowGapJump;
    }

    public boolean isAllowRunJump() {
        return allowRunJump;
    }

    public boolean isAllowAdvancedJump() {
        return allowAdvancedJump;
    }

    public boolean isAllowClimb() {
        return allowClimb;
    }

    public boolean isAllowLiquid() {
        return allowLiquid;
    }

    public int getHorizontalPadding() {
        return horizontalPadding;
    }

    public int getVerticalPadding() {
        return verticalPadding;
    }

    public int getMaxExpandedNodes() {
        return maxExpandedNodes;
    }

    public int getMaxDropHeight() {
        return maxDropHeight;
    }

    public static SearchProfile fromName(String name) {
        if (name == null || name.isEmpty()) {
            return PARKOUR_LIGHT;
        }
        for (SearchProfile profile : values()) {
            if (profile.name().equalsIgnoreCase(name)) {
                return profile;
            }
        }
        return PARKOUR_LIGHT;
    }
}
