package io.github.joseluisll.n8nmanager.review.docs;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator.ReportResolution;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator.ReportState;
import io.github.joseluisll.n8nmanager.review.domain.ReviewEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReviewDocumentLocatorTest {

    @TempDir
    Path root;

    @TempDir
    Path reports;

    private static final String GLOB = "*_wf04-report.md";

    private ReviewUiProperties props() {
        return new ReviewUiProperties("/review", "/tmp/store.db", reports.toString(),
                GLOB, Duration.ofMinutes(5), List.of(root.toString()));
    }

    private ReviewDocumentLocator locator() {
        return new ReviewDocumentLocator(props(), new DocumentRoots(props()));
    }

    private static ReviewEntry entry(int pr, String runid, String time, String draftPath) {
        return new ReviewEntry(pr, "apache/hadoop", "head" + pr, "approve_level", "VERIFIED",
                runid, draftPath, LocalDateTime.parse(time));
    }

    private Path report(String name, String localTime) throws Exception {
        Path p = Files.writeString(reports.resolve(name), "report");
        // exact wall-clock mtime: interpret the requested local time in the system zone
        java.time.ZonedDateTime zdt = LocalDateTime.parse(localTime).atZone(java.time.ZoneId.systemDefault());
        Files.setLastModifiedTime(p, java.nio.file.attribute.FileTime.from(zdt.toInstant()));
        return p;
    }

    private Path draft(String name) throws Exception {
        return Files.writeString(root.resolve(name), "draft");
    }

    @Test
    void reportAttributedToItsRunByModificationTime() throws Exception {
        report("20261201103030_wf04-report.md", "2026-12-01T10:30:30"); // run A
        report("20261201120030_wf04-report.md", "2026-12-01T12:00:30"); // run B
        List<ReviewEntry> entries = List.of(
                entry(9081, "runA", "2026-12-01T10:00:00", null),
                entry(9082, "runA", "2026-12-01T10:30:00", null),
                entry(9083, "runB", "2026-12-01T12:00:00", null));
        ReportResolution a = locator().report("runA", entries);
        assertEquals(ReportState.FOUND, a.state());
        assertTrue(a.path().getFileName().toString().startsWith("20261201103030"));
        ReportResolution b = locator().report("runB", entries);
        assertEquals(ReportState.FOUND, b.state());
        assertTrue(b.path().getFileName().toString().startsWith("20261201120030"));
    }

    @Test
    void runWithoutReportYetIsPendingWhenWindowStillOpen() throws Exception {
        report("20261201103030_wf04-report.md", "2026-12-01T10:30:30");
        List<ReviewEntry> entries = List.of(
                entry(9081, "runA", "2026-12-01T10:00:00", null),
                entry(9082, "runLatest", "2026-12-01T12:00:00", null));
        assertEquals(ReportState.FOUND, locator().report("runA", entries).state());
        // latest run, no report after its last review, nothing closes its window
        assertEquals(ReportState.PENDING, locator().report("runLatest", entries).state());
    }

    @Test
    void unknownRunAndClosedWindowAreNotFound() throws Exception {
        report("20261201103030_wf04-report.md", "2026-12-01T10:30:30");
        List<ReviewEntry> entries = List.of(
                entry(9081, "runA", "2026-12-01T10:00:00", null),
                entry(9083, "runB", "2026-12-01T12:00:00", null),
                entry(9084, "runC", "2026-12-01T15:00:00", null));
        assertEquals(ReportState.NOT_FOUND, locator().report("noSuchRun", entries).state());
        // runB's window was closed by runC's later review and holds no report
        assertEquals(ReportState.NOT_FOUND, locator().report("runB", entries).state());
    }

    @Test
    void draftResolvesOnlyInsideRootsAndOnlyWhenPresent() throws Exception {
        Path inside = draft("pr-9081-review-draft.md");
        Path outside = Files.createTempFile("outside", ".md");
        assertTrue(locator().draft(entry(9081, "r", "2026-12-01T10:00:00", inside.toString())).isPresent());
        assertFalse(locator().draft(entry(9082, "r", "2026-12-01T10:00:00", outside.toString())).isPresent(),
                "a document outside the roots is never resolved");
        assertFalse(locator().draft(entry(9083, "r", "2026-12-01T10:00:00", "/etc/passwd")).isPresent());
        assertFalse(locator().draft(entry(9084, "r", "2026-12-01T10:00:00", null)).isPresent());
    }
}
