package io.github.joseluisll.n8nmanager.config;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Bind-time syntax validation of the review UI configuration
 * (US-12.3/12.4): only syntax fails the boot; dangling references
 * surface at use time as named error states.
 */
class ReviewUiPropertiesTest {

    private static ReviewUiProperties props(String basePath) {
        return new ReviewUiProperties(basePath, "/tmp/store.db", "/tmp/reports",
                "*_wf04-report.md", Duration.ofMinutes(5), List.of("/tmp"));
    }

    @Test
    void validConfigurationBinds() {
        assertEquals("/review", props("/review").basePath());
    }

    @Test
    void trailingSlashBareSlashAndRelativeAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> props("/review/"),
                "a trailing slash desynchronizes mappings from normalized links");
        assertThrows(IllegalArgumentException.class, () -> props("/"),
                "a bare / escapes the namespace entirely");
        assertThrows(IllegalArgumentException.class, () -> props("review"));
        assertThrows(IllegalArgumentException.class, () -> props(null));
    }

    @Test
    void blankStoreOrReportsOrGlobOrEmptyRootsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ReviewUiProperties(
                "/review", " ", "/tmp/r", "*_wf04-report.md", Duration.ofMinutes(5), List.of("/tmp")));
        assertThrows(IllegalArgumentException.class, () -> new ReviewUiProperties(
                "/review", "/tmp/store.db", "", "*_wf04-report.md", Duration.ofMinutes(5), List.of("/tmp")));
        assertThrows(IllegalArgumentException.class, () -> new ReviewUiProperties(
                "/review", "/tmp/store.db", "/tmp/r", " ", Duration.ofMinutes(5), List.of("/tmp")));
        assertThrows(IllegalArgumentException.class, () -> new ReviewUiProperties(
                "/review", "/tmp/store.db", "/tmp/r", "*_wf04-report.md", Duration.ofMinutes(5), List.of()));
    }

    @Test
    void missingOrNonPositiveSlackFallsBackToFiveMinutes() {
        assertEquals(Duration.ofMinutes(5), new ReviewUiProperties("/review", "/tmp/s", "/tmp/r",
                "*_wf04-report.md", null, List.of("/tmp")).reportSlack());
        assertEquals(Duration.ofMinutes(5), new ReviewUiProperties("/review", "/tmp/s", "/tmp/r",
                "*_wf04-report.md", Duration.ZERO, List.of("/tmp")).reportSlack());
    }
}
