package org.sobadfish.guidelines.path;

import org.sobadfish.guidelines.item.NodePoint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SearchPath {
    private final List<NodePoint> points;
    private final List<ActionType> pointActions;

    public SearchPath(List<NodePoint> points, List<ActionType> pointActions) {
        this.points = Collections.unmodifiableList(new ArrayList<>(points));
        this.pointActions = Collections.unmodifiableList(new ArrayList<>(pointActions));
    }

    public List<NodePoint> getPoints() {
        return points;
    }

    public List<ActionType> getPointActions() {
        return pointActions;
    }

    public boolean isEmpty() {
        return points.isEmpty();
    }
}
