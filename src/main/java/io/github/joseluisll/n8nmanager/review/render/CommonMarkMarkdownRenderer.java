package io.github.joseluisll.n8nmanager.review.render;

import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.springframework.stereotype.Component;

/**
 * CommonMark-based renderer: markdown documents of the review family
 * (reports, per-PR review documents) render to HTML on the server.
 */
@Component
public class CommonMarkMarkdownRenderer implements MarkdownRenderer {

    private final Parser parser = Parser.builder().build();
    // escapeHtml + sanitizeUrls: review documents quote PR titles, diff
    // content and JIRA text — untrusted-influence content must never pass
    // raw HTML or javascript: URLs into an otherwise fully-escaped page.
    private final HtmlRenderer renderer = HtmlRenderer.builder()
            .escapeHtml(true)
            .sanitizeUrls(true)
            .build();

    @Override
    public String toHtml(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return "";
        }
        Node document = parser.parse(markdown);
        return renderer.render(document);
    }
}
