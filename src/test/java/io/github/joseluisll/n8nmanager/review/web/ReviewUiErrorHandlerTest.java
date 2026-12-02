package io.github.joseluisll.n8nmanager.review.web;

import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentException;
import io.github.joseluisll.n8nmanager.review.store.ReviewStoreException;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * US-12.4: every failure renders as a named, attributed error page —
 * never an empty page, never a stack trace.
 */
class ReviewUiErrorHandlerTest {

    private final ReviewUiErrorHandler handler = new ReviewUiErrorHandler();

    @Test
    void storeFailureRendersNamedStateWithServiceUnavailable() {
        ResponseEntity<String> r = handler.storeFailure(
                new ReviewStoreException("REVIEW_STORE_UNREADABLE", "locked", null));
        assertEquals(503, r.getStatusCode().value());
        assertTrue(r.getBody().contains("REVIEW_STORE_UNREADABLE"));
        assertTrue(r.getBody().contains("read-only"), "the page states nothing was modified");
    }

    @Test
    void documentFailureRendersNamedStateWithItsStatus() {
        ResponseEntity<String> r = handler.documentFailure(
                new ReviewDocumentException("DOCUMENT_PENDING", 404, "not written yet"));
        assertEquals(404, r.getStatusCode().value());
        assertTrue(r.getBody().contains("DOCUMENT_PENDING"));
        assertTrue(r.getBody().contains("not written yet"));
    }

    @Test
    void uiFailureRendersNamedStateWithItsStatus() {
        ResponseEntity<String> r = handler.reviewUiFailure(
                new ReviewUiException("INVALID_IDENTIFIER", 404, "run id rejected: ../etc"));
        assertEquals(404, r.getStatusCode().value());
        assertTrue(r.getBody().contains("INVALID_IDENTIFIER"));
    }

    @Test
    void unexpectedFailureRendersGenericStateWithoutTheException() {
        ResponseEntity<String> r = handler.unexpected(new IllegalStateException("secret internals"));
        assertEquals(500, r.getStatusCode().value());
        assertTrue(r.getBody().contains("UNEXPECTED_ERROR"));
        assertTrue(!r.getBody().contains("secret internals"),
                "an unexpected failure must not leak exception details");
    }
}
