package org.sobadfish.guidelines.path;

import java.util.ArrayList;
import java.util.List;

public final class MovementActions {
    private MovementActions() {
    }

    public static List<MovementAction> create(SearchProfile profile) {
        List<MovementAction> actions = new ArrayList<>();
        actions.add(new WalkAction(false));
        actions.add(new WalkAction(true));
        actions.add(new StepUpAction());
        actions.add(new DropAction());
        if (profile.isAllowClimb()) {
            actions.add(new ClimbAction(1, ActionType.CLIMB_UP, 1.8f));
            actions.add(new ClimbAction(-1, ActionType.CLIMB_DOWN, 1.6f));
        }
        if (profile.isAllowGapJump()) {
            actions.add(new GapJumpAction(2, ActionType.JUMP_GAP_1, 2.8f, 0.9));
        }
        if (profile.isAllowRunJump()) {
            actions.add(new GapJumpAction(3, ActionType.RUN_JUMP_GAP_2, 4.2f, 1.2));
        }
        return actions;
    }

    private abstract static class DirectedAction implements MovementAction {
        protected List<ActionResult> expandByDirections(ParkourState state,
                                                        TerrainSnapshot snapshot,
                                                        SearchProfile profile,
                                                        boolean allowDiagonal) {
            List<ActionResult> results = new ArrayList<>();
            for (Direction direction : Direction.values()) {
                if (!allowDiagonal && direction.diagonal) {
                    continue;
                }
                ActionResult result = tryApply(state, direction, snapshot, profile);
                if (result != null) {
                    results.add(result);
                }
            }
            return results;
        }

        protected abstract ActionResult tryApply(ParkourState state,
                                                 Direction direction,
                                                 TerrainSnapshot snapshot,
                                                 SearchProfile profile);
    }

    private static class WalkAction extends DirectedAction {
        private final boolean diagonal;

        private WalkAction(boolean diagonal) {
            this.diagonal = diagonal;
        }

        @Override
        public List<ActionResult> expand(ParkourState state, TerrainSnapshot snapshot, SearchProfile profile) {
            return expandByDirections(state, snapshot, profile, diagonal);
        }

        @Override
        protected ActionResult tryApply(ParkourState state, Direction direction, TerrainSnapshot snapshot, SearchProfile profile) {
            if (direction.diagonal != diagonal) {
                return null;
            }

            int nextX = state.x + direction.dx;
            int nextZ = state.z + direction.dz;
            int nextY = state.y;
            if (!snapshot.canStandAt(nextX, nextY, nextZ, profile)) {
                return null;
            }
            if (!snapshot.canMoveDiagonal(state.x, state.y, state.z, direction, profile)) {
                return null;
            }

            float cost = diagonal ? 1.4f : 1.0f;
            return new ActionResult(
                    new ParkourState(nextX, nextY, nextZ, snapshot.resolveMode(nextX, nextY, nextZ, profile)),
                    diagonal ? ActionType.DIAGONAL_WALK : ActionType.WALK,
                    cost
            );
        }
    }

    private static class StepUpAction extends DirectedAction {
        @Override
        public List<ActionResult> expand(ParkourState state, TerrainSnapshot snapshot, SearchProfile profile) {
            return expandByDirections(state, snapshot, profile, false);
        }

        @Override
        protected ActionResult tryApply(ParkourState state, Direction direction, TerrainSnapshot snapshot, SearchProfile profile) {
            int nextX = state.x + direction.dx;
            int nextZ = state.z + direction.dz;
            int nextY = state.y + 1;
            if (!snapshot.canStandAt(nextX, nextY, nextZ, profile)) {
                return null;
            }
            if (!snapshot.isTrajectoryClear(state.x, state.y, state.z, nextX, nextY, nextZ, 0.15, profile)) {
                return null;
            }
            return new ActionResult(
                    new ParkourState(nextX, nextY, nextZ, snapshot.resolveMode(nextX, nextY, nextZ, profile)),
                    ActionType.STEP_UP,
                    1.6f
            );
        }
    }

    private static class DropAction extends DirectedAction {
        @Override
        public List<ActionResult> expand(ParkourState state, TerrainSnapshot snapshot, SearchProfile profile) {
            return expandByDirections(state, snapshot, profile, true);
        }

        @Override
        protected ActionResult tryApply(ParkourState state, Direction direction, TerrainSnapshot snapshot, SearchProfile profile) {
            int nextX = state.x + direction.dx;
            int nextZ = state.z + direction.dz;
            if (direction.diagonal && !snapshot.canMoveDiagonal(state.x, state.y, state.z, direction, profile)) {
                return null;
            }

            for (int drop = 1; drop <= profile.getMaxDropHeight(); drop++) {
                int nextY = state.y - drop;
                if (!snapshot.canStandAt(nextX, nextY, nextZ, profile)) {
                    continue;
                }
                if (!snapshot.isTrajectoryClear(state.x, state.y, state.z, nextX, nextY, nextZ, 0.0, profile)) {
                    continue;
                }
                float baseCost = direction.diagonal ? 1.7f : 1.5f;
                return new ActionResult(
                        new ParkourState(nextX, nextY, nextZ, snapshot.resolveMode(nextX, nextY, nextZ, profile)),
                        ActionType.DROP,
                        baseCost + drop * 0.25f
                );
            }
            return null;
        }
    }

    private static class ClimbAction implements MovementAction {
        private final int dy;
        private final ActionType type;
        private final float cost;

        private ClimbAction(int dy, ActionType type, float cost) {
            this.dy = dy;
            this.type = type;
            this.cost = cost;
        }

        @Override
        public List<ActionResult> expand(ParkourState state, TerrainSnapshot snapshot, SearchProfile profile) {
            List<ActionResult> results = new ArrayList<>();
            if (!snapshot.canClimbAt(state.x, state.y, state.z, profile)) {
                return results;
            }

            int nextY = state.y + dy;
            if (snapshot.canClimbAt(state.x, nextY, state.z, profile) || snapshot.canStandAt(state.x, nextY, state.z, profile)) {
                results.add(new ActionResult(
                        new ParkourState(state.x, nextY, state.z, snapshot.resolveMode(state.x, nextY, state.z, profile)),
                        type,
                        cost
                ));
            }
            return results;
        }
    }

    private static class GapJumpAction extends DirectedAction {
        private final int landingDistance;
        private final ActionType actionType;
        private final float cost;
        private final double arcHeight;

        private GapJumpAction(int landingDistance, ActionType actionType, float cost, double arcHeight) {
            this.landingDistance = landingDistance;
            this.actionType = actionType;
            this.cost = cost;
            this.arcHeight = arcHeight;
        }

        @Override
        public List<ActionResult> expand(ParkourState state, TerrainSnapshot snapshot, SearchProfile profile) {
            return expandByDirections(state, snapshot, profile, false);
        }

        @Override
        protected ActionResult tryApply(ParkourState state, Direction direction, TerrainSnapshot snapshot, SearchProfile profile) {
            if (direction.diagonal) {
                return null;
            }

            if (landingDistance >= 3 && !snapshot.canStandAt(state.x - direction.dx, state.y, state.z - direction.dz, profile)) {
                return null;
            }

            int landingX = state.x + direction.dx * landingDistance;
            int landingZ = state.z + direction.dz * landingDistance;
            int[] candidateYs = {state.y, state.y - 1};

            for (int landingY : candidateYs) {
                if (!snapshot.canStandAt(landingX, landingY, landingZ, profile)) {
                    continue;
                }
                if (!hasGapBetween(state, direction, snapshot, profile)) {
                    continue;
                }
                if (!snapshot.isTrajectoryClear(state.x, state.y, state.z, landingX, landingY, landingZ, arcHeight, profile)) {
                    continue;
                }
                return new ActionResult(
                        new ParkourState(landingX, landingY, landingZ, snapshot.resolveMode(landingX, landingY, landingZ, profile)),
                        actionType,
                        cost + Math.max(0, state.y - landingY) * 0.2f
                );
            }
            return null;
        }

        private boolean hasGapBetween(ParkourState state, Direction direction, TerrainSnapshot snapshot, SearchProfile profile) {
            for (int step = 1; step < landingDistance; step++) {
                int gapX = state.x + direction.dx * step;
                int gapZ = state.z + direction.dz * step;
                if (!snapshot.canOccupy(gapX, state.y, gapZ, profile)) {
                    return false;
                }
                if (snapshot.canStandAt(gapX, state.y, gapZ, profile)) {
                    return false;
                }
            }
            return true;
        }
    }
}
