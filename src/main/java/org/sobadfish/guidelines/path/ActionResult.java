package org.sobadfish.guidelines.path;

public class ActionResult {
    private final ParkourState nextState;
    private final ActionType actionType;
    private final float moveCost;

    public ActionResult(ParkourState nextState, ActionType actionType, float moveCost) {
        this.nextState = nextState;
        this.actionType = actionType;
        this.moveCost = moveCost;
    }

    public ParkourState getNextState() {
        return nextState;
    }

    public ActionType getActionType() {
        return actionType;
    }

    public float getMoveCost() {
        return moveCost;
    }
}
