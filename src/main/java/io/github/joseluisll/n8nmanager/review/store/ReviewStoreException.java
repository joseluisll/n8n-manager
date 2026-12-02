package io.github.joseluisll.n8nmanager.review.store;

/**
 * A named failure of the review store access. The state is rendered on
 * the error page — failures are never silent and never generic.
 */
public class ReviewStoreException extends RuntimeException {

    private final String state;

    public ReviewStoreException(String state, String message, Throwable cause) {
        super(message, cause);
        this.state = state;
    }

    public String state() {
        return state;
    }
}
