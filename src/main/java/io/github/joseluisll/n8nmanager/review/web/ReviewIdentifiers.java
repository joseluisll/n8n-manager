package io.github.joseluisll.n8nmanager.review.web;

/**
 * Validation of identifiers arriving in URLs (US-12.4). Identifiers are
 * validated before any use — they never reach a path expression.
 */
public final class ReviewIdentifiers {

    private ReviewIdentifiers() {
    }

    /**
     * Run ids are produced by the review family (UTC timestamps like
     * {@code 20261202171132}) or by operators (smoke tests like
     * {@code smoke8952}): a restricted charset and bounded length, never
     * path syntax. Leading dots are rejected so a runid can never look
     * like a relative-path component.
     */
    public static boolean isValidRunid(String runid) {
        if (runid == null || runid.isEmpty() || runid.length() > 64 || runid.charAt(0) == '.') {
            return false;
        }
        for (int i = 0; i < runid.length(); i++) {
            char c = runid.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '_' || c == '.';
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}
