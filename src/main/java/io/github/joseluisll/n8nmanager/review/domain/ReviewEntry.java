package io.github.joseluisll.n8nmanager.review.domain;

import java.time.LocalDateTime;

/**
 * One row of the review store: a performed review of one PR by the
 * review workflow family. The store keeps one row per PR (the latest
 * review wins), so the run id on a row is the run that last reviewed
 * that PR.
 */
public record ReviewEntry(
        int pr,
        String repo,
        String head,
        String verdict,
        String verification,
        String runid,
        String draftPath,
        LocalDateTime reviewedAt) {
}
