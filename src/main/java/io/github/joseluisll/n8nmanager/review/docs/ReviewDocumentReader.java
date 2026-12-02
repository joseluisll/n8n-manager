package io.github.joseluisll.n8nmanager.review.docs;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Reads a resolved review document. Defense in depth (US-12.4): the
 * path is re-validated against the configured roots immediately before
 * the read, even though resolution already validated it.
 */
@Component
public class ReviewDocumentReader {

    private final DocumentRoots roots;

    public ReviewDocumentReader(DocumentRoots roots) {
        this.roots = roots;
    }

    public String read(Path candidate) {
        if (candidate == null) {
            throw new ReviewDocumentException("DOCUMENT_NOT_FOUND", 404, "no document resolved for this entry");
        }
        if (!roots.contains(candidate)) {
            throw new ReviewDocumentException("DOCUMENT_OUTSIDE_ROOTS", 404,
                    "document resolves outside the configured roots: " + candidate);
        }
        if (!Files.isRegularFile(candidate)) {
            throw new ReviewDocumentException("DOCUMENT_NOT_FOUND", 404,
                    "document not found: " + candidate);
        }
        try {
            return Files.readString(candidate);
        } catch (IOException e) {
            throw new ReviewDocumentException("DOCUMENT_UNREADABLE", 503,
                    "document could not be read: " + candidate);
        }
    }
}
