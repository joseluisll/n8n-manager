package io.github.joseluisll.n8nmanager.review.docs;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Path-safety guard (US-12.4): a document is servable ONLY when its
 * RESOLVED REAL PATH (symlinks and .. eliminated by toRealPath) falls
 * inside one of the operator-configured document roots. Everything
 * else — traversal, symlinks pointing outside, files from elsewhere —
 * is rejected before any read.
 */
@Component
public class DocumentRoots {

    private final ReviewUiProperties props;

    public DocumentRoots(ReviewUiProperties props) {
        this.props = props;
    }

    /** True when the real path of {@code candidate} is inside a root. */
    public boolean contains(Path candidate) {
        if (candidate == null) {
            return false;
        }
        try {
            Path real = candidate.toRealPath();
            for (String root : props.documentRoots()) {
                Path rootReal = Path.of(root).toRealPath();
                if (real.startsWith(rootReal)) {
                    return true;
                }
            }
            return false;
        } catch (IOException e) {
            // Unresolvable path (missing, looped, unreadable): never servable.
            return false;
        }
    }
}
