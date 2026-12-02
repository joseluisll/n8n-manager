package io.github.joseluisll.n8nmanager.review.docs;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import io.github.joseluisll.n8nmanager.review.domain.ReviewEntry;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Locates the documents of a review: the per-PR internal review
 * document (path recorded in the store row) and the execution-level
 * final report of a run.
 *
 * <p>Report attribution: report files are timestamped when the
 * assembler writes them, not by the run id (run ids are UTC while
 * report file names use local time), so a run's report is the NEWEST
 * glob match whose modification time falls in the window
 * {@code [last review of the run − slack, last review of the next
 * run)}. A run whose window is still open but has no report yet is
 * PENDING, not missing.
 */
@Component
public class ReviewDocumentLocator {

    public enum ReportState { FOUND, PENDING, NOT_FOUND }

    public record ReportResolution(ReportState state, Path path) {

        public static ReportResolution found(Path p) { return new ReportResolution(ReportState.FOUND, p); }

        public static ReportResolution pending() { return new ReportResolution(ReportState.PENDING, null); }

        public static ReportResolution notFound() { return new ReportResolution(ReportState.NOT_FOUND, null); }
    }

    private final ReviewUiProperties props;
    private final DocumentRoots roots;

    public ReviewDocumentLocator(ReviewUiProperties props, DocumentRoots roots) {
        this.props = props;
        this.roots = roots;
    }

    /**
     * The PR's internal review document: the path recorded in the store
     * row, servable only when it exists inside the configured roots.
     */
    public Optional<Path> draft(ReviewEntry entry) {
        if (entry.draftPath() == null || entry.draftPath().isBlank()) {
            return Optional.empty();
        }
        Path candidate = Path.of(entry.draftPath());
        if (!roots.contains(candidate) || !Files.isRegularFile(candidate)) {
            return Optional.empty();
        }
        return Optional.of(candidate);
    }

    /**
     * The run's final report for the given run id, attributed by
     * modification time across ALL store rows (the run windows).
     */
    public ReportResolution report(String runid, List<ReviewEntry> allEntries) {
        Map<String, LocalDateTime> lastReviewByRun = lastReviewByRun(allEntries);
        LocalDateTime last = lastReviewByRun.get(runid);
        if (last == null) {
            return ReportResolution.notFound();
        }
        LocalDateTime upper = lastReviewByRun.values().stream()
                .filter(t -> t.isAfter(last))
                .min(Comparator.naturalOrder())
                .orElse(null);
        LocalDateTime lower = last.minus(props.reportSlack());

        List<Path> candidates = reportCandidates();
        Path best = null;
        LocalDateTime bestTime = null;
        for (Path p : candidates) {
            LocalDateTime mtime;
            try {
                FileTime ft = Files.getLastModifiedTime(p);
                mtime = LocalDateTime.ofInstant(ft.toInstant(), java.time.ZoneId.systemDefault());
            } catch (IOException e) {
                continue; // vanished mid-scan: skip, never serve a half-read
            }
            boolean afterLower = mtime.isAfter(lower) || mtime.isEqual(lower);
            boolean beforeUpper = upper == null || mtime.isBefore(upper);
            if (afterLower && beforeUpper && (bestTime == null || mtime.isAfter(bestTime))) {
                best = p;
                bestTime = mtime;
            }
        }
        if (best != null) {
            return ReportResolution.found(best);
        }
        // No report in the window: pending while the window is still open
        // (assembler not finished yet), missing once a later run closed it.
        return upper == null ? ReportResolution.pending() : ReportResolution.notFound();
    }

    private Map<String, LocalDateTime> lastReviewByRun(List<ReviewEntry> entries) {
        Map<String, LocalDateTime> out = new TreeMap<>();
        for (ReviewEntry e : entries) {
            if (e.runid() == null || e.reviewedAt() == null) {
                continue;
            }
            out.merge(e.runid(), e.reviewedAt(), (a, b) -> a.isAfter(b) ? a : b);
        }
        return out;
    }

    private List<Path> reportCandidates() {
        Path dir = Path.of(props.reportsDir());
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, props.reportGlob())) {
            for (Path p : stream) {
                if (Files.isRegularFile(p)) {
                    out.add(p);
                }
            }
        } catch (IOException e) {
            return List.of(); // unreadable directory: no candidates, named error upstream
        }
        return out;
    }
}
