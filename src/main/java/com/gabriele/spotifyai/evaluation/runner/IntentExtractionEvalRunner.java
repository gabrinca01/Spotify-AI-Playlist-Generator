package com.gabriele.spotifyai.evaluation.runner;

import com.gabriele.spotifyai.evaluation.grader.EvalGrader;
import com.gabriele.spotifyai.evaluation.grader.GraderRegistry;
import com.gabriele.spotifyai.evaluation.metrics.IntentMetricsAggregator;
import com.gabriele.spotifyai.evaluation.model.CaseEvalResult;
import com.gabriele.spotifyai.evaluation.model.CaseRepetitionResult;
import com.gabriele.spotifyai.evaluation.model.EvalCase;
import com.gabriele.spotifyai.evaluation.model.EvalDataset;
import com.gabriele.spotifyai.evaluation.model.EvalRunConfig;
import com.gabriele.spotifyai.evaluation.model.EvalRunReport;
import com.gabriele.spotifyai.evaluation.model.EvalTaskType;
import com.gabriele.spotifyai.evaluation.model.GradeResult;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;
import com.gabriele.spotifyai.evaluation.subject.IntentExtractionSubject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Executes an intent-extraction dataset against a subject and aggregates grades.
 *
 * <p>Concurrency is intentionally sequential in v1 ({@code maxConcurrency} reserved for later)
 * so offline tests stay deterministic and live rate limits are easier to reason about.
 */
public final class IntentExtractionEvalRunner {

    private final IntentExtractionSubject subject;
    private final GraderRegistry graders;
    private final IntentMetricsAggregator metricsAggregator;

    public IntentExtractionEvalRunner(IntentExtractionSubject subject, GraderRegistry graders) {
        this.subject = Objects.requireNonNull(subject);
        this.graders = Objects.requireNonNull(graders);
        this.metricsAggregator = new IntentMetricsAggregator();
    }

    public EvalRunReport run(EvalDataset dataset, EvalRunConfig config) {
        if (dataset.task() != EvalTaskType.INTENT_EXTRACTION) {
            throw new IllegalArgumentException("Runner only supports INTENT_EXTRACTION");
        }
        Instant started = Instant.now();
        List<CaseEvalResult> caseResults = new ArrayList<>();
        for (EvalCase evalCase : dataset.cases()) {
            caseResults.add(runCase(evalCase, config));
        }
        Instant finished = Instant.now();
        long passed = caseResults.stream().filter(CaseEvalResult::passed).count();
        return new EvalRunReport(
                UUID.randomUUID().toString(),
                started,
                finished,
                dataset.name(),
                dataset.version(),
                dataset.task(),
                config.modelProvider(),
                config.modelId(),
                config.promptVersion(),
                config.temperature().orElse(null),
                config.live(),
                System.getenv().getOrDefault("GIT_COMMIT", "unknown"),
                System.getProperty("app.version", "0.1.0-SNAPSHOT"),
                caseResults.size(),
                (int) passed,
                caseResults.size() - (int) passed,
                caseResults.isEmpty() ? 0.0 : passed / (double) caseResults.size(),
                metricsAggregator.aggregateRequired(caseResults),
                metricsAggregator.aggregateOptional(caseResults),
                caseResults);
    }

    private CaseEvalResult runCase(EvalCase evalCase, EvalRunConfig config) {
        List<CaseRepetitionResult> repetitions = new ArrayList<>();
        for (int i = 0; i < config.repetitions(); i++) {
            IntentExtractionOutcome outcome = subject.extract(evalCase.prompt(), config);
            List<GradeResult> grades = new ArrayList<>();
            for (String graderName : evalCase.graders()) {
                EvalGrader grader = graders.require(graderName);
                grades.add(grader.grade(evalCase, outcome));
            }
            boolean passed = grades.stream().allMatch(GradeResult::passed);
            repetitions.add(new CaseRepetitionResult(i, outcome, grades, passed));
        }
        long passedReps = repetitions.stream().filter(CaseRepetitionResult::passed).count();
        double passRate = repetitions.isEmpty() ? 0.0 : passedReps / (double) repetitions.size();
        // Case passes if majority of repetitions pass (ties fail). For repetitions=1 this is exact.
        boolean casePassed = passRate > 0.5;
        return new CaseEvalResult(
                evalCase.id(),
                evalCase.prompt(),
                evalCase.expectedBehavior(),
                repetitions,
                casePassed,
                passRate);
    }
}
