package io.github.joseluisll.n8nmanager.review.web;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser;
import io.github.joseluisll.n8nmanager.review.docs.DocumentRoots;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator;
import io.github.joseluisll.n8nmanager.review.store.ReviewStoreReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * US-12.1: the index and run views over a real store on disk — order,
 * run grouping, presence badges and identifier validation.
 */
class ReviewUiControllerTest {

    @TempDir
    Path root;

    @TempDir
    Path reports;

    private ReviewUiController controller;

    private Path store;

    @BeforeEach
    void setUp() throws Exception {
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
        ReviewUiProperties props = new ReviewUiProperties("/review", store.toString(),
                reports.toString(), "*_wf04-report.md", Duration.ofMinutes(5), List.of(root.toString()));
        ReviewBrowser browser = new ReviewBrowser(new ReviewStoreReader(props),
                new ReviewDocumentLocator(props, new DocumentRoots(props)));
        controller = new ReviewUiController(browser, props);
    }

    private String writeDraft(String name) throws Exception {
        return Files.writeString(root.resolve(name + "-review-draft.md"), "draft").toString();
    }

    @Test
    void indexGroupsByRunNewestFirstWithPresenceBadges() {
        String html = controller.index().getBody();
        assertTrue(html.contains("run r2"));
        assertTrue(html.contains("run r1"));
        assertTrue(html.indexOf("run r2") < html.indexOf("run r1"), "newest run first");
        // within a run, newest entry first
        assertTrue(html.indexOf(">9083<") < html.indexOf(">9081<"));
        // presence: located draft is 'present', the missing one is a visible error
        assertTrue(html.contains("MISSING (recorded document not locatable)"));
        assertTrue(html.contains("present"));
        // links to the run pages and the PR pages
        assertTrue(html.contains("href=\"/review/run/r2\""));
        assertTrue(html.contains("href=\"/review/pr/9081\""));
    }

    @Test
    void runViewServesBatchAndSinglePrRunsWithTheSameShape() {
        String batch = controller.run("r2").getBody();
        assertTrue(batch.contains(">9081<"));
        assertTrue(batch.contains(">9083<"));
        String single = controller.run("r1").getBody();
        assertTrue(single.contains(">9085<"));
        assertTrue(single.contains("Final report"));
    }

    @Test
    void invalidRunidIsANamedError() {
        ReviewUiException e = assertThrows(ReviewUiException.class,
                () -> controller.run("../etc"));
        assertEquals("INVALID_IDENTIFIER", e.state());
        assertEquals(404, e.status());
    }

    @Test
    void unknownRunidIsANamedError() {
        ReviewUiException e = assertThrows(ReviewUiException.class, () -> controller.run("noSuchRun"));
        assertEquals("RUN_NOT_FOUND", e.state());
    }
}
