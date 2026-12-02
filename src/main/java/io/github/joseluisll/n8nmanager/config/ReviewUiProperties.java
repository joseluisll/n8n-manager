package io.github.joseluisll.n8nmanager.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * Operator configuration for the review results web UI (US-12).
 *
 * <p>Every location is configuration data, never code: the store, the
 * reports directory and the path-safety roots are all operator settings.
 * Syntax is validated at bind time; a dangling reference (a configured
 * path that does not exist) is reported at use time as a named error
 * state, never at boot.
 */
@ConfigurationProperties(prefix = "n8n.review-ui")
public record ReviewUiProperties(
        String basePath,
        String storePath,
        String reportsDir,
        String reportGlob,
        Duration reportSlack,
        List<String> documentRoots) {

    public ReviewUiProperties {
        if (basePath == null || basePath.isBlank() || !basePath.startsWith("/")
                || basePath.equals("/") || basePath.endsWith("/")) {
            // syntax-only validation: a trailing slash or bare "/" would
            // desynchronize the mapping placeholders from the normalized
            // links (or escape the namespace entirely) — fail the boot.
            throw new IllegalArgumentException(
                    "n8n.review-ui.base-path must be an absolute path prefix without a trailing slash");
        }
        if (storePath == null || storePath.isBlank()) {
            throw new IllegalArgumentException("n8n.review-ui.store-path must not be blank");
        }
        if (reportsDir == null || reportsDir.isBlank()) {
            throw new IllegalArgumentException("n8n.review-ui.reports-dir must not be blank");
        }
        if (reportGlob == null || reportGlob.isBlank()) {
            throw new IllegalArgumentException("n8n.review-ui.report-glob must not be blank");
        }
        if (reportSlack == null || reportSlack.isNegative() || reportSlack.isZero()) {
            reportSlack = Duration.ofMinutes(5);
        }
        if (documentRoots == null || documentRoots.isEmpty()) {
            throw new IllegalArgumentException("n8n.review-ui.document-roots must not be empty");
        }
        documentRoots = List.copyOf(documentRoots);
    }
}
