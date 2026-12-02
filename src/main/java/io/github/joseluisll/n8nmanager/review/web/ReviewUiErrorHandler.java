package io.github.joseluisll.n8nmanager.review.web;

import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentException;
import io.github.joseluisll.n8nmanager.review.store.ReviewStoreException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;

import static io.github.joseluisll.n8nmanager.review.web.ReviewHtml.esc;
import static io.github.joseluisll.n8nmanager.review.web.ReviewHtml.page;
import static io.github.joseluisll.n8nmanager.review.web.ReviewHtml.topbar;

/**
 * Named error states for the review UI (US-12.4): every failure is
 * attributed and rendered — never an empty page, never a stack trace.
 */
@ControllerAdvice
@ConditionalOnWebApplication
public class ReviewUiErrorHandler {

    @ExceptionHandler(ReviewUiException.class)
    @ResponseBody
    public ResponseEntity<String> reviewUiFailure(ReviewUiException e) {
        return ResponseEntity.status(e.status())
                .body(errorPage(e.state(), e.getMessage()));
    }

    @ExceptionHandler(ReviewStoreException.class)
    @ResponseBody
    public ResponseEntity<String> storeFailure(ReviewStoreException e) {
        return ResponseEntity.status(503)
                .body(errorPage(e.state(), e.getMessage()));
    }

    @ExceptionHandler(ReviewDocumentException.class)
    @ResponseBody
    public ResponseEntity<String> documentFailure(ReviewDocumentException e) {
        return ResponseEntity.status(e.status())
                .body(errorPage(e.state(), e.getMessage()));
    }

    /** Fail-closed safety net: an unexpected failure renders, never leaks. */
    @ExceptionHandler(Exception.class)
    @ResponseBody
    public ResponseEntity<String> unexpected(Exception e) {
        return ResponseEntity.status(500)
                .body(errorPage("UNEXPECTED_ERROR",
                        "unexpected failure serving the review UI"));
    }

    static String errorPage(String state, String detail) {
        return page("Review UI error", topbar("error")
                + "<main><h1>Review UI error</h1>"
                + "<p>State: <strong>" + esc(state) + "</strong></p>"
                + "<p>" + esc(detail == null ? "" : detail) + "</p>"
                + "<p class=\"muted\">The review UI is read-only; nothing was modified.</p></main>");
    }
}
