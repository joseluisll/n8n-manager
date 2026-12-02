package io.github.joseluisll.n8nmanager.review.web;

/**
 * A named failure of a review UI request. Rendered as an attributed
 * error page — never an empty page, never a raw stack trace.
 */
public class ReviewUiException extends RuntimeException {

    private final String state;
    private final int status;

    public ReviewUiException(String state, int status, String message) {
        super(message);
        this.state = state;
        this.status = status;
    }

    public String state() {
        return state;
    }

    public int status() {
        return status;
    }
}
