package io.github.joseluisll.n8nmanager.review.web;

/**
 * Minimal server-side HTML rendering for the review UI — no client-side
 * framework, no template engine: pages are assembled here and every
 * dynamic value passes through {@link #esc}.
 */
public final class ReviewHtml {

    private ReviewHtml() {
    }

    public static String esc(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    public static String page(String title, String body) {
        return "<!DOCTYPE html>\n<html lang=\"en\"><head><meta charset=\"utf-8\">"
                + "<title>" + esc(title) + "</title>"
                + "<style>"
                + "body{font-family:sans-serif;margin:1.5rem;color:#222}"
                + "table{border-collapse:collapse;margin:0.5rem 0 1rem 0}"
                + "td,th{border:1px solid #bbb;padding:0.25rem 0.6rem;text-align:left;font-size:0.95rem}"
                + "h1{font-size:1.4rem}h2{font-size:1.15rem;margin-bottom:0.2rem}"
                + ".ok{color:#0a7d32}.bad{color:#b3261e;font-weight:bold}.muted{color:#777}"
                + ".report-pending{color:#8a6d00}.report-missing{color:#b3261e;font-weight:bold}"
                + "pre{background:#f6f6f6;padding:0.8rem;overflow-x:auto}"
                + "</style></head><body>" + body + "</body></html>";
    }
}
