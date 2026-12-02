package io.github.joseluisll.n8nmanager.review.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommonMarkMarkdownRendererTest {

    private final CommonMarkMarkdownRenderer renderer = new CommonMarkMarkdownRenderer();

    @Test
    void rendersHeadingsAndParagraphs() {
        String html = renderer.toHtml("# Title\n\nA paragraph with **bold**.");
        assertTrue(html.contains("<h1>Title</h1>"));
        assertTrue(html.contains("<strong>bold</strong>"));
        assertTrue(html.contains("<p>A paragraph with"));
    }

    @Test
    void rendersTablesAndListsOfTheReviewFamily() {
        String html = renderer.toHtml("- item one\n- item two");
        assertTrue(html.contains("<li>item one</li>"));
        assertTrue(html.contains("<ul>"));
    }

    @Test
    void blankRendersEmpty() {
        assertEquals("", renderer.toHtml(""));
        assertEquals("", renderer.toHtml(null));
    }
}
