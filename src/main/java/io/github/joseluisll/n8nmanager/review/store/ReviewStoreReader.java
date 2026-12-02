package io.github.joseluisll.n8nmanager.review.store;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import io.github.joseluisll.n8nmanager.review.domain.ReviewEntry;
import org.sqlite.SQLiteConfig;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Reads the review store (SQLite). The store is written by the review
 * workflow family; this reader opens it strictly READ-ONLY on every
 * call, so a concurrent writing run never fails a page, a page never
 * observes a half-written row outside SQLite's snapshot semantics, and
 * no endpoint can mutate stored data.
 */
@Component
public class ReviewStoreReader {

    private static final String SELECT =
            "SELECT pr, repo, head, verdict, verification, runid, draft_path, reviewed_at "
                    + "FROM reviews ORDER BY reviewed_at DESC, pr DESC";

    private final ReviewUiProperties props;

    public ReviewStoreReader(ReviewUiProperties props) {
        this.props = props;
    }

    /** All rows, newest review first. Empty list when the store has no rows. */
    public List<ReviewEntry> readAll() {
        java.nio.file.Path store = java.nio.file.Path.of(props.storePath());
        if (!java.nio.file.Files.isRegularFile(store)) {
            throw new ReviewStoreException("REVIEW_STORE_NOT_FOUND",
                    "review store not found: " + store, null);
        }
        SQLiteConfig config = new SQLiteConfig();
        config.setReadOnly(true);
        config.setBusyTimeout(3_000);
        Properties connectionProps = config.toProperties();
        try (Connection con = DriverManager.getConnection("jdbc:sqlite:" + store.toAbsolutePath(), connectionProps);
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(SELECT)) {
            List<ReviewEntry> out = new ArrayList<>();
            while (rs.next()) {
                out.add(new ReviewEntry(
                        rs.getInt("pr"),
                        rs.getString("repo"),
                        rs.getString("head"),
                        rs.getString("verdict"),
                        rs.getString("verification"),
                        rs.getString("runid"),
                        rs.getString("draft_path"),
                        parseReviewedAt(rs.getString("reviewed_at"))));
            }
            return List.copyOf(out);
        } catch (SQLException e) {
            throw new ReviewStoreException("REVIEW_STORE_UNREADABLE",
                    "review store could not be read: " + store, e);
        }
    }

    private LocalDateTime parseReviewedAt(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ReviewStoreException("REVIEW_STORE_UNREADABLE",
                    "review store row without reviewed_at", null);
        }
        try {
            return LocalDateTime.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new ReviewStoreException("REVIEW_STORE_UNREADABLE",
                    "review store row with unparseable reviewed_at: " + raw, e);
        }
    }
}
