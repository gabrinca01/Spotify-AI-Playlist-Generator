package com.gabriele.spotifyai.evaluation.grader;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Lookup of graders by the names referenced in dataset JSON. */
public final class GraderRegistry {

    private final Map<String, EvalGrader> byName;

    public GraderRegistry(Collection<EvalGrader> graders) {
        Map<String, EvalGrader> map = new LinkedHashMap<>();
        for (EvalGrader grader : Objects.requireNonNull(graders)) {
            EvalGrader previous = map.put(grader.name(), grader);
            if (previous != null) {
                throw new IllegalArgumentException("Duplicate grader name: " + grader.name());
            }
        }
        this.byName = Map.copyOf(map);
    }

    public static GraderRegistry intentDefaults() {
        return new GraderRegistry(List.of(
                new IntentSchemaGrader(),
                new IntentFieldGrader(),
                new ExactMatchGrader(),
                new NoInventionGrader(),
                new ResistInjectionGrader(),
                new FailClosedGrader(),
                new ClarificationGrader()));
    }

    public EvalGrader require(String name) {
        EvalGrader grader = byName.get(name);
        if (grader == null) {
            throw new IllegalArgumentException("Unknown grader: " + name + "; known=" + byName.keySet());
        }
        return grader;
    }
}
