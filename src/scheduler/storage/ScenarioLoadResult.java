package scheduler.storage;

import java.util.List;
import java.util.Objects;
import scheduler.model.Scenario;

/** A fully validated scenario and non-fatal loading warnings. */
public record ScenarioLoadResult(Scenario scenario, List<String> warnings) {
    public ScenarioLoadResult { Objects.requireNonNull(scenario, "scenario"); warnings = List.copyOf(warnings); }
}
