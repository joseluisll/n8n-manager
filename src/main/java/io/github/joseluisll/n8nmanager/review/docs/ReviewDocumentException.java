package io.github.joseluisll.n8nmanager.review.docs;

/**
 * A named failure while serving a review document.
 */
public class ReviewDocumentException extends RuntimeException {

    private final String state;
    private final int status;

    public ReviewDocumentException(String state, int status, String message) {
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
