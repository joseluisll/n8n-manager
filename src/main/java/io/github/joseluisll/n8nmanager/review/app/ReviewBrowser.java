package io.github.joseluisll.n8nmanager.review.app;

import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator.ReportResolution;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator.ReportState;
import io.github.joseluisll.n8nmanager.review.domain.ReviewEntry;
import io.github.joseluisll.n8nmanager.review.store.ReviewStoreReader;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Browsing use cases over the review store (US-12.1). Runs derived
 * from the store group batch executions and individual runs in the
 * same view: a single-PR run is just a run with one entry.
 *
 * <p>Every view is computed from ONE read of the store: the index
 * never re-queries per run group, and the run/entry pages read the
 * store once per request.
 */
@Service
public class ReviewBrowser {

    /** One row of an index/run view: the entry plus its document presence. */
    public record IndexRow(ReviewEntry entry, boolean draftPresent) {
    }

    /** One run group: the rows plus the run's attributed final report. */
    public record RunGroup(String runid, List<IndexRow> rows, ReportResolution report) {
    }

    /** The index view: run groups, newest run first, newest entry first. */
    public record IndexView(List<RunGroup> runs) {
    }

    public record EntryPage(ReviewEntry entry, ReportResolution report, boolean draftPresent) {
    }

    private final ReviewStoreReader store;
    private final ReviewDocumentLocator locator;

    public ReviewBrowser(ReviewStoreReader store, ReviewDocumentLocator locator) {
        this.store = store;
        this.locator = locator;
    }

    /**
     * All reviews, newest first, grouped by run — groups keep the
     * newest-first order of their most recent entry. One store read.
     */
    public IndexView index() {
        List<ReviewEntry> entries = store.readAll();
        Map<String, List<ReviewEntry>> byRun = new LinkedHashMap<>();
        entries.forEach(e -> byRun.computeIfAbsent(e.runid(), r -> new ArrayList<>()).add(e));
        List<RunGroup> runs = byRun.entrySet().stream()
                .sorted(Comparator.comparing(
                        (Map.Entry<String, List<ReviewEntry>> en) -> en.getValue().getFirst().reviewedAt(),
                        Comparator.reverseOrder()))
                .map(en -> new RunGroup(en.getKey(), rowsWithPresence(en.getValue()),
                        locator.report(en.getKey(), entries)))
                .toList();
        return new IndexView(runs);
    }

    /** One run's reviews (batch or single-PR alike) plus its final report. */
    public RunGroup run(String runid) {
        List<ReviewEntry> all = store.readAll();
        List<ReviewEntry> entries = all.stream()
                .filter(e -> runid.equals(e.runid()))
                .sorted(Comparator.comparing(ReviewEntry::reviewedAt).reversed())
                .toList();
        return new RunGroup(runid, rowsWithPresence(entries), locator.report(runid, all));
    }

    /** One PR's review plus its documents' presence. */
    public EntryPage pr(int pr) {
        List<ReviewEntry> all = store.readAll();
        ReviewEntry entry = all.stream()
                .filter(e -> e.pr() == pr)
                .findFirst()
                .orElse(null);
        if (entry == null) {
            return null;
        }
        ReportResolution report = entry.runid() == null
                ? ReportResolution.notFound()
                : locator.report(entry.runid(), all);
        return new EntryPage(entry, report, locator.draft(entry).isPresent());
    }

    /** The PR's internal review document path, when present inside the roots. */
    public Optional<Path> draftPathOf(ReviewEntry entry) {
        return locator.draft(entry);
    }

    /** The run's final report path, when attributed and present. */
    public Optional<Path> reportPathOf(ReportResolution report) {
        return report.state() == ReportState.FOUND
                ? Optional.ofNullable(report.path())
                : Optional.empty();
    }

    private List<IndexRow> rowsWithPresence(List<ReviewEntry> entries) {
        List<IndexRow> rows = new ArrayList<>();
        for (ReviewEntry e : entries) {
            rows.add(new IndexRow(e, locator.draft(e).isPresent()));
        }
        return List.copyOf(rows);
    }
}
