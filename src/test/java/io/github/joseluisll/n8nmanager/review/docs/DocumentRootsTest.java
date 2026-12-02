package io.github.joseluisll.n8nmanager.review.docs;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import io.github.joseluisll.n8nmanager.review.domain.ReviewEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * US-12.4: the path guard rejects everything that resolves outside the
 * configured roots — traversal, symlinks pointing outside, unresolvable
 * paths — before any read can happen.
 */
class DocumentRootsTest {

    @TempDir
    Path root;

    private DocumentRoots guard() {
        ReviewUiProperties props = new ReviewUiProperties("/review", "/tmp/store.db", "/tmp/reports",
                "*_wf04-report.md", Duration.ofMinutes(5), List.of(root.toString()));
        return new DocumentRoots(props);
    }

    @Test
    void fileInsideRootIsAccepted() throws Exception {
        Path inside = Files.writeString(root.resolve("draft.md"), "x");
        assertTrue(guard().contains(inside));
    }

    @Test
    void traversalPathIsRejected() {
        // resolves outside the root: root/../something
        Path escape = root.resolve("..").resolve("outside.md");
        assertFalse(guard().contains(escape));
    }

    @Test
    void symlinkPointingOutsideIsRejected() throws Exception {
        Path outside = Files.createTempFile("outside-root", ".md");
        Path link = root.resolve("innocent-name.md");
        Files.createSymbolicLink(link, outside);
        assertFalse(guard().contains(link),
                "a symlink whose target leaves the roots must never be servable");
    }

    @Test
    void unresolvablePathIsRejected() {
        assertFalse(guard().contains(root.resolve("does/not/exist.md")));
        assertFalse(guard().contains(null));
    }

    @Test
    void locatorRefusesADraftPathThatEscapesViaSymlink() throws Exception {
        Path outside = Files.createTempFile("outside-root", ".md");
        Path link = root.resolve("pr-9081-review-draft.md");
        Files.createSymbolicLink(link, outside);
        ReviewUiProperties props = new ReviewUiProperties("/review", "/tmp/store.db", "/tmp/reports",
                "*_wf04-report.md", Duration.ofMinutes(5), List.of(root.toString()));
        ReviewDocumentLocator locator = new ReviewDocumentLocator(props, new DocumentRoots(props));
        ReviewEntry entry = new ReviewEntry(9081, "apache/hadoop", "h", "approve_level", "VERIFIED",
                "r1", link.toString(), LocalDateTime.parse("2026-12-01T10:00:00"));
        assertFalse(locator.draft(entry).isPresent(),
                "the recorded draft path must not resolve when it escapes the roots");
    }
}
