package org.sobadfish.guidelines.path;

import java.util.List;

public interface MovementAction {
    List<ActionResult> expand(ParkourState state, TerrainSnapshot snapshot, SearchProfile profile);
}
