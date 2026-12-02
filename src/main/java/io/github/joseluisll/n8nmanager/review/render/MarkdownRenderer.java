package io.github.joseluisll.n8nmanager.review.render;

/**
 * Renders a markdown document to HTML, server-side (US-12.2).
 */
public interface MarkdownRenderer {

    String toHtml(String markdown);
}
