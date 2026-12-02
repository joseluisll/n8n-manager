package io.github.joseluisll.n8nmanager.review.web;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import io.github.joseluisll.n8nmanager.config.ReviewWorkflowsProperties;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser;
import io.github.joseluisll.n8nmanager.review.app.WorkflowCatalog;
import io.github.joseluisll.n8nmanager.review.docs.DocumentRoots;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentReader;
import io.github.joseluisll.n8nmanager.review.render.CommonMarkMarkdownRenderer;
import io.github.joseluisll.n8nmanager.review.runs.RunsBrowser;
import io.github.joseluisll.n8nmanager.review.store.ReviewStoreReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * US-12.1, US-12.2 and US-12.5: the index, run and document views over
 * a real store and real documents on disk; the left workflow menu with
 * the run-directory workflows (WF-05/WF-06); legacy URL redirects.
 */
class ReviewUiControllerTest {

    @TempDir
    Path root;

    private ReviewUiController controller;

    private Path store;

    private Path reports;

    private Path wf05Runs;

    @BeforeEach
    void setUp() throws Exception {
        // production shape: the reports dir lives INSIDE a document root
        reports = Files.createDirectories(root.resolve("reports"));
        wf05Runs = Files.createDirectories(root.resolve("wf05-runs"));
        store = Files.createTempFile("reviews", ".db");
        try (Connection con = DriverManager.getConnection("jdbc:sqlite:" + store);
             Statement st = con.createStatement()) {
            st.execute("""
                    CREATE TABLE reviews (
                      pr INTEGER PRIMARY KEY, repo TEXT, head TEXT, verdict TEXT,
                      verification TEXT, runid TEXT, draft_path TEXT, reviewed_at TEXT NOT NULL)""");
            // batch run r2 (two PRs) and single-PR run r1, r2 newest
            st.execute("INSERT INTO reviews VALUES (9081,'apache/hadoop','h81','changes_needed','VERIFIED','r2','"
                    + writeDraft("pr-9081") + "','2026-12-02T18:39:57')");
            st.execute("INSERT INTO reviews VALUES (9083,'apache/hadoop','h83','approve_level','SKIPPED','r2','"
                    + root.resolve("pr-9083-review-draft.md") + "','2026-12-02T18:43:08')"); // draft missing on disk
            st.execute("INSERT INTO reviews VALUES (9085,'apache/hadoop','h85','approve_level','VERIFIED','r1','/tmp/none.md','2026-12-02T10:00:00')");
        }
        // r2's final report, written (mtime) right after its last review
        Path report = Files.writeString(reports.resolve("20261202184330_wf04-report.md"),
                "# Batch report\n\nr2 finished.");
        Files.setLastModifiedTime(report, FileTime.from(
                ZonedDateTime.of(LocalDateTime.parse("2026-12-02T18:43:30"), ZoneId.systemDefault()).toInstant()));
        ReviewUiProperties props = new ReviewUiProperties("/review", store.toString(),
                reports.toString(), "*_wf04-report.md", Duration.ofMinutes(5), List.of(root.toString()));
        ReviewWorkflowsProperties workflows = new ReviewWorkflowsProperties(Map.of(
                "wf05", new ReviewWorkflowsProperties.WorkflowDef("WF-05 · Course of action",
                        wf05Runs.toString(), reports.toString(), "*_wf05-report.md"),
                "wf06", new ReviewWorkflowsProperties.WorkflowDef("WF-06 · Authoring",
                        wf05Runs.toString(), reports.toString(), "*_wf06-report.md"),
                "wf07", new ReviewWorkflowsProperties.WorkflowDef("WF-07 · Broken runs dir",
                        root.resolve("missing-runs").toString(), reports.toString(), "*_wf07-report.md")));
        WorkflowCatalog catalog = new WorkflowCatalog(props, workflows);
        ReviewBrowser browser = new ReviewBrowser(new ReviewStoreReader(props),
                new ReviewDocumentLocator(props, new DocumentRoots(props)));
        controller = new ReviewUiController(browser, new RunsBrowser(catalog, props), catalog,
                new ReviewDocumentReader(new DocumentRoots(props)),
                new CommonMarkMarkdownRenderer(), props);
    }

    private String writeDraft(String name) throws Exception {
        return Files.writeString(root.resolve(name + "-review-draft.md"),
                "# Review of " + name + "\n\nA finding.").toString();
    }

    // ---- US-12.1: index and run views ----

    @Test
    void indexGroupsByRunNewestFirstWithPresenceBadges() {
        String html = controller.index("wf04").getBody();
        assertTrue(html.contains("run r2"));
        assertTrue(html.contains("run r1"));
        assertTrue(html.indexOf("run r2") < html.indexOf("run r1"), "newest run first");
        // within a run, newest entry first
        assertTrue(html.indexOf(">9083<") < html.indexOf(">9081<"));
        // presence: located draft is 'present', the missing one is a visible error
        assertTrue(html.contains("MISSING (recorded document not locatable)"));
        assertTrue(html.contains("present"));
        // links to the workflow-scoped run and PR pages
        assertTrue(html.contains("href=\"/review/wf04/run/r2\""));
        assertTrue(html.contains("href=\"/review/wf04/pr/9081\""));
    }

    @Test
    void runViewServesBatchAndSinglePrRunsWithTheSameShape() {
        String batch = controller.run("wf04", "r2").getBody();
        assertTrue(batch.contains(">9081<"));
        assertTrue(batch.contains(">9083<"));
        String single = controller.run("wf04", "r1").getBody();
        assertTrue(single.contains(">9085<"));
        assertTrue(single.contains("Final report"));
    }

    @Test
    void invalidRunidIsANamedError() {
        ReviewUiException e = assertThrows(ReviewUiException.class,
                () -> controller.run("wf04", "../etc"));
        assertEquals("INVALID_IDENTIFIER", e.state());
        assertEquals(404, e.status());
    }

    @Test
    void unknownRunidIsANamedError() {
        ReviewUiException e = assertThrows(ReviewUiException.class,
                () -> controller.run("wf04", "noSuchRun"));
        assertEquals("RUN_NOT_FOUND", e.state());
    }

    // ---- US-12.2: document rendering ----

    @Test
    void runPageRendersItsFinalReportInline() {
        String html = controller.run("wf04", "r2").getBody();
        assertTrue(html.contains("<h2 id=\"report\">Final report</h2>"));
        assertTrue(html.contains("<h1>Batch report</h1>"), "markdown rendered to HTML");
    }

    @Test
    void rawReportIsUnmodifiedPlainText() {
        ResponseEntity<String> raw = controller.runReportRaw("wf04", "r2");
        assertEquals(org.springframework.http.MediaType.TEXT_PLAIN, raw.getHeaders().getContentType());
        assertEquals("# Batch report\n\nr2 finished.", raw.getBody());
    }

    @Test
    void runWithoutReportInClosedWindowIsNotFound() {
        // r1 has no report and is not the newest run -> its window is closed
        ReviewUiException e = assertThrows(ReviewUiException.class,
                () -> controller.runReportRaw("wf04", "r1"));
        assertEquals("DOCUMENT_NOT_FOUND", e.state());
    }

    @Test
    void prPageRendersItsReviewDocument() {
        String html = controller.pr("wf04", "9081").getBody();
        assertTrue(html.contains("<h1>PR 9081"));
        assertTrue(html.contains("<h1>Review of pr-9081</h1>"), "draft markdown rendered");
        assertTrue(html.contains("changes_needed"));
        assertTrue(html.contains("href=\"/review/wf04/pr/9081/raw\""));
    }

    @Test
    void prRawViewIsUnmodifiedPlainText() {
        ResponseEntity<String> raw = controller.prRaw("wf04", "9081");
        assertEquals(org.springframework.http.MediaType.TEXT_PLAIN, raw.getHeaders().getContentType());
        assertTrue(raw.getBody().startsWith("# Review of pr-9081"));
    }

    @Test
    void prPageWithMissingDocumentIsANamedError() {
        // 9083's recorded draft path does not exist on disk
        ReviewUiException e = assertThrows(ReviewUiException.class,
                () -> controller.pr("wf04", "9083"));
        assertEquals("DOCUMENT_NOT_FOUND", e.state());
    }

    @Test
    void unknownPrIsANamedError() {
        ReviewUiException e = assertThrows(ReviewUiException.class,
                () -> controller.pr("wf04", "424242"));
        assertEquals("PR_NOT_FOUND", e.state());
    }

    @Test
    void nonNumericPrIsANamedError() {
        ReviewUiException e = assertThrows(ReviewUiException.class,
                () -> controller.pr("wf04", "../../etc"));
        assertEquals("INVALID_IDENTIFIER", e.state());
    }

    @Test
    void signedOrDottedRunAndPrIdentifiersAreRejected() {
        assertThrows(ReviewUiException.class, () -> controller.pr("wf04", "+9081"),
                "Integer.parseInt leniency must not leak through the identifier gate");
        assertThrows(ReviewUiException.class, () -> controller.run("wf04", ".."),
                "a runid must never look like a relative-path component");
    }

    // ---- US-12.5: workflow menu, legacy redirects, run-directory views ----

    @Test
    void rootRedirectsToTheDefaultWorkflow() {
        ResponseEntity<String> r = controller.indexRoot();
        assertEquals(302, r.getStatusCode().value());
        assertEquals("/review/wf04", r.getHeaders().getLocation().toString());
    }

    @Test
    void legacyUrlsRedirectIntoTheWf04Namespace() {
        assertEquals(302, controller.legacyRun("r2").getStatusCode().value());
        assertEquals("/review/wf04/run/r2", controller.legacyRun("r2").getHeaders().getLocation().toString());
        assertEquals(302, controller.legacyPr("9081").getStatusCode().value());
        assertEquals("/review/wf04/pr/9081/raw", controller.legacyPrRaw("9081").getHeaders().getLocation().toString());
        assertEquals("INVALID_IDENTIFIER", assertThrows(ReviewUiException.class,
                () -> controller.legacyRun("../x")).state());
    }

    @Test
    void everyPageCarriesTheWorkflowSidebarWithTheActiveWorkflowMarked() {
        String html = controller.index("wf04").getBody();
        assertTrue(html.contains("class=\"side\""));
        assertTrue(html.contains("WF-04 · Deep review"));
        assertTrue(html.contains("WF-05 · Course of action"));
        assertTrue(html.contains("href=\"/review/wf05\""));
        assertTrue(html.contains("class=\"active\""), "the viewed workflow is highlighted");
        String wf05 = controller.index("wf05").getBody();
        assertTrue(wf05.contains("WF-06 · Authoring"));
    }

    @Test
    void unknownWorkflowIsANamedError() {
        ReviewUiException e = assertThrows(ReviewUiException.class, () -> controller.index("wf99"));
        assertEquals("WORKFLOW_NOT_FOUND", e.state());
    }

    @Test
    void wf05IndexListsRunDirectoriesNewestFirst() throws Exception {
        run20261201090000WithItems("20261201090000", "pr-9081", "pr-9083");
        run20261201090000WithItems("20261202090000", "pr-9087");
        String html = controller.index("wf05").getBody();
        assertTrue(html.contains("20261202090000"));
        assertTrue(html.contains("20261201090000"));
        assertTrue(html.indexOf("20261202090000") < html.indexOf("20261201090000"), "newest run first");
        assertTrue(html.contains("href=\"/review/wf05/run/20261202090000\""));
    }

    @Test
    void wf05RunPageListsItsItemsAndRecords() throws Exception {
        run20261201090000WithItems("20261202181854", "pr-9087");
        Files.writeString(wf05Runs.resolve("20261202181854/records.ndjson"), "{\"pr\": 9087}\n");
        String html = controller.run("wf05", "20261202181854").getBody();
        assertTrue(html.contains("pr-9087"));
        assertTrue(html.contains("records.ndjson"));
        assertTrue(html.contains("href=\"/review/wf05/run/20261202181854/item/pr-9087\""));
        // records are served raw, unmodified
        ResponseEntity<String> records = controller.runRecords("wf05", "20261202181854");
        assertEquals("{\"pr\": 9087}\n", records.getBody());
    }

    @Test
    void wf05ItemPageListsItsFilesAndServesThemRaw() throws Exception {
        Path item = Files.createDirectories(wf05Runs.resolve("20261202181854/pr-9087/artifacts"));
        Files.writeString(item.resolve("../ingest.json"), "{\"pr\":9087}");
        Files.writeString(item.resolve("A-01.fix-plan.md"), "# fix plan");
        String html = controller.item("wf05", "20261202181854", "pr-9087").getBody();
        assertTrue(html.contains("ingest.json"));
        assertTrue(html.contains("A-01.fix-plan.md"));
        assertTrue(html.contains("artifacts/A-01.fix-plan.md"), "nested files listed");
        ResponseEntity<String> raw = controller.itemFile("wf05", "20261202181854", "pr-9087",
                "/artifacts/A-01.fix-plan.md");
        assertEquals("# fix plan", raw.getBody());
    }

    @Test
    void wf05FileAccessIsConfinedToTheItemDirectory() throws Exception {
        run20261201090000WithItems("20261202181854", "pr-9087");
        Files.writeString(reports.resolve("secret.txt"), "outside");
        assertThrows(ReviewUiException.class,
                () -> controller.itemFile("wf05", "20261202181854", "pr-9087", "/../..%2Fsecret.txt"));
        assertThrows(ReviewUiException.class,
                () -> controller.itemFile("wf05", "20261202181854", "pr-9087", "/../../secret.txt"));
        assertThrows(ReviewUiException.class,
                () -> controller.itemFile("wf05", "20261202181854", "pr-9087", "/no-such-file.txt"));
        assertThrows(ReviewUiException.class,
                () -> controller.item("wf05", "20261202181854", "../reports"));
        assertThrows(ReviewUiException.class,
                () -> controller.item("wf05", "20261202181854", "pr-9999"));
    }

    @Test
    void wf05UnknownRunAndMissingRunsDirAreNamedErrors() {
        ReviewUiException e = assertThrows(ReviewUiException.class,
                () -> controller.run("wf05", "20991231000000"));
        assertEquals("RUN_NOT_FOUND", e.state());
        assertEquals(404, e.status());
        ReviewUiException missing = assertThrows(ReviewUiException.class,
                () -> controller.index("wf07"));
        assertEquals("RUNS_DIR_UNAVAILABLE", missing.state());
        assertEquals(503, missing.status());
    }

    @Test
    void recordsOnAStoreWorkflowIsANamedErrorNotACrash() {
        // wf04 has no runs dir: the records route must answer a named
        // 404, never a NullPointerException
        ReviewUiException e = assertThrows(ReviewUiException.class,
                () -> controller.runRecords("wf04", "r2"));
        assertEquals("ITEM_NOT_FOUND", e.state());
        assertEquals(404, e.status());
    }

    @Test
    void itemFilesOutsideTheItemDirectoryAreNeverListedNorServed() throws Exception {
        Path run = run20261201090000WithItems("20261202190000", "pr-1");
        Files.writeString(run.resolve("pr-1/inside.txt"), "inside");
        Path outside = root.resolve("outside-secret.txt");
        Files.writeString(outside, "outside secret");
        try {
            Files.createSymbolicLink(run.resolve("pr-1/escape.txt"), outside);
        } catch (UnsupportedOperationException | IOException ignored) {
            return; // filesystem without symlink support: containment is lexical there
        }
        String html = controller.item("wf05", "20261202190000", "pr-1").getBody();
        assertTrue(html.contains("inside.txt"));
        assertTrue(!html.contains("escape.txt"), "symlinks pointing outside are never listed");
        ReviewUiException e = assertThrows(ReviewUiException.class,
                () -> controller.itemFile("wf05", "20261202190000", "pr-1", "/escape.txt"));
        assertEquals("DOCUMENT_NOT_FOUND", e.state());
    }

    @Test
    void sidebarIsPresentOnRunAndItemPagesWithTheActiveWorkflow() throws Exception {
        run20261201090000WithItems("20261202181854", "pr-9087");
        String run = controller.run("wf05", "20261202181854").getBody();
        assertTrue(run.contains("class=\"side\""));
        assertTrue(run.contains("class=\"active\""), "the viewed workflow is highlighted");
        String item = controller.item("wf05", "20261202181854", "pr-9087").getBody();
        assertTrue(item.contains("class=\"side\""));
    }

    @Test
    void wf05RunReportAttributionFollowsTheMtimeWindow() throws Exception {
        // two runs; only the older one gets a report written after it and before the next run
        Path older = run20261201090000WithItems("20261201090000", "pr-9081");
        run20261201090000WithItems("20261202090000", "pr-9087");
        Path report = Files.writeString(reports.resolve("20261201091500_wf05-report.md"), "# WF-05 report");
        Files.setLastModifiedTime(report, FileTime.from(ZonedDateTime.of(
                LocalDateTime.parse("2026-12-01T09:15:00"), ZoneId.systemDefault()).toInstant()));
        Files.setLastModifiedTime(older, FileTime.from(ZonedDateTime.of(
                LocalDateTime.parse("2026-12-01T09:00:30"), ZoneId.systemDefault()).toInstant()));
        String html = controller.run("wf05", "20261201090000").getBody();
        assertTrue(html.contains("Final report"));
        assertTrue(html.contains("WF-05 report"), "report rendered inline");
        // the newest run has no report yet -> its window is open -> PENDING
        ReviewUiException e = assertThrows(ReviewUiException.class,
                () -> controller.runReportRaw("wf05", "20261202090000"));
        assertEquals("DOCUMENT_PENDING", e.state());
    }

    private Path run20261201090000WithItems(String runid, String... items) throws Exception {
        Path dir = Files.createDirectories(wf05Runs.resolve(runid));
        for (String item : items) {
            Files.createDirectories(dir.resolve(item));
        }
        return dir;
    }
}
