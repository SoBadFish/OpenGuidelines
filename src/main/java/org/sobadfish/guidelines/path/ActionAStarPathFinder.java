package org.sobadfish.guidelines.path;

import org.sobadfish.guidelines.item.NodePoint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

public class ActionAStarPathFinder {
    private final TerrainSnapshot snapshot;
    private final SearchProfile profile;
    private final NodePoint requestedStart;
    private final NodePoint requestedEnd;

    public ActionAStarPathFinder(TerrainSnapshot snapshot, NodePoint requestedStart, NodePoint requestedEnd, SearchProfile profile) {
        this.snapshot = snapshot;
        this.requestedStart = requestedStart;
        this.requestedEnd = requestedEnd;
        this.profile = profile;
    }

    public SearchPath findPath() {
        NodePoint resolvedStart = snapshot.resolveNearestNavigable(requestedStart, profile, 1);
        NodePoint resolvedEnd = snapshot.resolveNearestNavigable(requestedEnd, profile, 2);
        if (resolvedStart == null || resolvedEnd == null) {
            return null;
        }

        ParkourState startState = new ParkourState(Math.round(resolvedStart.x), Math.round(resolvedStart.y), Math.round(resolvedStart.z),
                snapshot.resolveMode(Math.round(resolvedStart.x), Math.round(resolvedStart.y), Math.round(resolvedStart.z), profile));
        ParkourState goalState = new ParkourState(Math.round(resolvedEnd.x), Math.round(resolvedEnd.y), Math.round(resolvedEnd.z),
                snapshot.resolveMode(Math.round(resolvedEnd.x), Math.round(resolvedEnd.y), Math.round(resolvedEnd.z), profile));

        PriorityQueue<ParkourState> open = new PriorityQueue<>(Comparator.comparingDouble(state -> state.f));
        Map<Long, Float> bestG = new HashMap<>();
        List<MovementAction> actions = MovementActions.create(profile);

        startState.g = 0;
        startState.h = heuristic(startState, goalState);
        startState.f = startState.h;
        open.add(startState);
        bestG.put(startState.key(), 0f);

        int expanded = 0;
        while (!open.isEmpty() && expanded < profile.getMaxExpandedNodes()) {
            ParkourState current = open.poll();
            Float currentBest = bestG.get(current.key());
            if (currentBest == null || current.g > currentBest + 0.0001f) {
                continue;
            }
            if (isGoal(current, goalState)) {
                return reconstructPath(current);
            }

            expanded++;
            for (MovementAction action : actions) {
                for (ActionResult result : action.expand(current, snapshot, profile)) {
                    ParkourState nextState = result.getNextState();
                    long key = nextState.key();
                    float tentativeG = current.g + result.getMoveCost();
                    if (tentativeG >= bestG.getOrDefault(key, Float.MAX_VALUE)) {
                        continue;
                    }

                    nextState.parent = current;
                    nextState.parentAction = result.getActionType();
                    nextState.g = tentativeG;
                    nextState.h = heuristic(nextState, goalState);
                    nextState.f = nextState.g + nextState.h;
                    bestG.put(key, tentativeG);
                    open.add(nextState);
                }
            }
        }
        return null;
    }

    private boolean isGoal(ParkourState current, ParkourState goal) {
        return current.x == goal.x && current.y == goal.y && current.z == goal.z;
    }

    private float heuristic(ParkourState current, ParkourState goal) {
        float dx = current.x - goal.x;
        float dy = current.y - goal.y;
        float dz = current.z - goal.z;
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private SearchPath reconstructPath(ParkourState endState) {
        List<ParkourState> states = new ArrayList<>();
        ParkourState current = endState;
        while (current != null) {
            states.add(current);
            current = current.parent;
        }
        Collections.reverse(states);

        List<NodePoint> points = new ArrayList<>();
        List<ActionType> pointActions = new ArrayList<>();
        for (int i = 0; i < states.size(); i++) {
            ParkourState state = states.get(i);
            if (i > 0) {
                appendInterpolatedPoints(points, pointActions, states.get(i - 1), state);
            }
            points.add(new NodePoint(state.x, state.y, state.z));
            pointActions.add(resolveActionType(state.parentAction));
        }
        return new SearchPath(points, pointActions);
    }

    private void appendInterpolatedPoints(List<NodePoint> points,
                                          List<ActionType> pointActions,
                                          ParkourState previous,
                                          ParkourState current) {
        int maxStep = Math.max(Math.max(Math.abs(current.x - previous.x), Math.abs(current.y - previous.y)), Math.abs(current.z - previous.z));
        for (int step = 1; step < maxStep; step++) {
            float ratio = step / (float) maxStep;
            float x = previous.x + (current.x - previous.x) * ratio;
            float y = previous.y + (current.y - previous.y) * ratio;
            float z = previous.z + (current.z - previous.z) * ratio;
            points.add(new NodePoint(x, y, z));
            pointActions.add(resolveActionType(current.parentAction));
        }
    }

    private ActionType resolveActionType(ActionType actionType) {
        return actionType == null ? ActionType.WALK : actionType;
    }
}
