package io.github.joseluisll.n8nmanager.review.store;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import io.github.joseluisll.n8nmanager.review.domain.ReviewEntry;
import org.junit.jupiter.api.Test;
import org.sqlite.SQLiteConfig;

import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReviewStoreReaderTest {

    private static final String SCHEMA = """
            CREATE TABLE reviews (
              pr INTEGER PRIMARY KEY,
              repo TEXT NOT NULL DEFAULT 'apache/hadoop',
              head TEXT NOT NULL,
              verdict TEXT,
              verification TEXT,
              runid TEXT,
              draft_path TEXT,
              reviewed_at TEXT NOT NULL
            )""";

    private static ReviewUiProperties props(String store) {
        return new ReviewUiProperties("/review", store, "/tmp/reports-does-not-matter",
                "*_wf04-report.md", Duration.ofMinutes(5), List.of("/tmp"));
    }

    private static String tempStore() throws Exception {
        java.nio.file.Path db = Files.createTempFile("reviews", ".db");
        try (Connection con = DriverManager.getConnection("jdbc:sqlite:" + db);
             Statement st = con.createStatement()) {
            st.execute(SCHEMA);
            // inserted deliberately out of order to pin the ORDER BY
            st.execute("INSERT INTO reviews VALUES (9084,'apache/hadoop','df63da1e730f','changes_needed','VERIFIED','r2','/tmp/d84.md','2026-12-02T18:39:57')");
            st.execute("INSERT INTO reviews VALUES (9083,'apache/hadoop','ce825b8acd3d','changes_needed','VERIFIED','r2','/tmp/d83.md','2026-12-02T18:28:16')");
            st.execute("INSERT INTO reviews VALUES (9085,'apache/hadoop','8f233c240a97','approve_level','SKIPPED','r1','/tmp/d85.md','2026-12-02T18:43:08')");
        }
        return db.toString();
    }

    @Test
    void readsAllRowsNewestFirst() throws Exception {
        List<ReviewEntry> rows = new ReviewStoreReader(props(tempStore())).readAll();
        assertEquals(3, rows.size());
        assertEquals(9085, rows.getFirst().pr());
        assertEquals(LocalDateTime.parse("2026-12-02T18:43:08"), rows.getFirst().reviewedAt());
        assertEquals(9084, rows.get(1).pr());
        assertEquals(9083, rows.get(2).pr());
        assertEquals("changes_needed", rows.get(1).verdict());
    }

    @Test
    void readOnlyConnectionRejectsWrites() throws Exception {
        // the exact configuration the reader uses must refuse writes
        SQLiteConfig config = new SQLiteConfig();
        config.setReadOnly(true);
        config.setBusyTimeout(3_000);
        String store = tempStore();
        try (Connection con = DriverManager.getConnection("jdbc:sqlite:" + store, config.toProperties());
             Statement st = con.createStatement()) {
            assertTrue(con.isReadOnly());
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO reviews VALUES (1,'apache/hadoop','x','v','V','r','/tmp/x','2026-01-01T00:00:00')"),
                    "a read-only store connection must never accept a write");
        }
    }

    @Test
    void readerToleratesAConcurrentWritingRun() throws Exception {
        String store = tempStore();
        try (Connection writer = DriverManager.getConnection("jdbc:sqlite:" + store)) {
            writer.setAutoCommit(false);
            try (Statement w = writer.createStatement()) {
                w.execute("INSERT INTO reviews VALUES (9999,'apache/hadoop','aaaa','approve_level','VERIFIED','r9','/tmp/d9.md','2026-12-02T20:00:00')");
            }
            // writer transaction still open (uncommitted): a page read must not fail
            List<ReviewEntry> rows = new ReviewStoreReader(props(store)).readAll();
            assertEquals(3, rows.size(), "uncommitted writes are invisible; the page still renders");
        }
    }

    @Test
    void readerLeavesTheStoreFileUnmodified() throws Exception {
        String store = tempStore();
        byte[] before = Files.readAllBytes(java.nio.file.Path.of(store));
        new ReviewStoreReader(props(store)).readAll();
        byte[] after = Files.readAllBytes(java.nio.file.Path.of(store));
        assertTrue(java.util.Arrays.equals(before, after),
                "a page read must not modify the store file");
    }

    @Test
    void missingStoreIsANamedState() {
        ReviewStoreException e = assertThrows(ReviewStoreException.class,
                () -> new ReviewStoreReader(props("/nonexistent/reviews.db")).readAll());
        assertEquals("REVIEW_STORE_NOT_FOUND", e.state());
    }
}
