package io.github.joseluisll.n8nmanager.review.runs;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import io.github.joseluisll.n8nmanager.review.app.WorkflowCatalog;
import io.github.joseluisll.n8nmanager.review.app.WorkflowCatalog.Workflow;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator.ReportResolution;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator.ReportState;
import io.github.joseluisll.n8nmanager.review.web.ReviewIdentifiers;
import io.github.joseluisll.n8nmanager.review.web.ReviewUiException;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Browsing over run-directory workflows (US-12.5): workflows that do
 * not write a SQLite store — WF-05, WF-06. A run is a directory under
 * the workflow's runs dir (its name is the run id, e.g. a UTC
 * timestamp); its entries are the per-item subdirectories (pr-NNNN,
 * jira-KEY, …). The run's final report is attributed by modification
 * time, same semantics as the store-backed locator: the NEWEST glob
 * match in {@code [run end − slack, next run's end)}. Read-only: the
 * browser never writes, and file reads stay inside the workflow's
 * runs directory by REAL-path containment — symlinks pointing outside
 * are rejected before any read — with every NIO failure mapped to a
 * named error or an empty view, never an unchecked escape.
 */
@Service
public class RunsBrowser {

    /** One entry (item directory) of a run. */
    public record EntrySummary(String name, int fileCount) {
    }

    /** One servable file of an item, relative to the item directory. */
    public record FileRef(String relative, long size) {
    }

    /** One row of the runs index. */
    public record RunSummary(String runid, int entryCount, ReportResolution report) {
    }

    public record RunsIndexView(String workflowId, List<RunSummary> runs) {
    }

    public record RunView(String workflowId, String runid, List<EntrySummary> entries,
            boolean recordsPresent, ReportResolution report) {
    }

    public record ItemView(String workflowId, String runid, String name, List<FileRef> files) {
    }

    private static final long MAX_FILE_BYTES = 4L * 1024 * 1024;
    private static final int MAX_FILES = 500;

    private final WorkflowCatalog catalog;
    private final ReviewUiProperties base;

    public RunsBrowser(WorkflowCatalog catalog, ReviewUiProperties base) {
        this.catalog = catalog;
        this.base = base;
    }

    /** All runs of a run-directory workflow, newest directory first. */
    public RunsIndexView index(Workflow wf) {
        List<Path> dirs = runDirsAscending(wf);
        List<RunSummary> runs = new ArrayList<>();
        for (int i = dirs.size() - 1; i >= 0; i--) {
            String runid = dirs.get(i).getFileName().toString();
            runs.add(new RunSummary(runid, countEntries(dirs.get(i)), reportInWindow(wf, dirs, i)));
        }
        return new RunsIndexView(wf.id(), List.copyOf(runs));
    }

    /** One run: its item directories, its records file, its final report. */
    public RunView run(Workflow wf, String runid) {
        Path dir = runDir(wf, runid);
        List<Path> dirs = runDirsAscending(wf);
        int idx = dirs.indexOf(dir);
        List<EntrySummary> entries = new ArrayList<>();
        for (Path entry : subdirectories(dir)) {
            entries.add(new EntrySummary(entry.getFileName().toString(), countFiles(entry)));
        }
        return new RunView(wf.id(), runid, List.copyOf(entries),
                Files.isRegularFile(dir.resolve("records.ndjson")),
                idx < 0 ? ReportResolution.notFound() : reportInWindow(wf, dirs, idx));
    }

    /** One item directory of a run: its readable files. */
    public ItemView item(Workflow wf, String runid, String name) {
        Path dir = itemDir(wf, runid, name);
        List<FileRef> files = new ArrayList<>();
        try (var walk = Files.walk(dir)) {
            walk.filter(Files::isRegularFile)
                    .limit(MAX_FILES + 1L)
                    .forEach(p -> {
                        if (files.size() >= MAX_FILES) {
                            return;
                        }
                        // real-path containment: a symlink pointing outside
                        // the item directory is never listed
                        if (!realPathContains(dir, p)) {
                            return;
                        }
                        files.add(new FileRef(dir.relativize(p).toString().replace('\\', '/'),
                                sizeOf(p)));
                    });
        } catch (IOException | UncheckedIOException | DirectoryIteratorException e) {
            throw new ReviewUiException("DOCUMENT_UNREADABLE", 503,
                    "item directory could not be read");
        }
        files.sort(Comparator.comparing(FileRef::relative));
        return new ItemView(wf.id(), runid, name, List.copyOf(files));
    }

    /** The run's records.ndjson, raw (unmodified). */
    public Path records(Workflow wf, String runid) {
        Path dir = runDir(wf, runid);
        Path records = dir.resolve("records.ndjson");
        if (!Files.isRegularFile(records)) {
            throw new ReviewUiException("DOCUMENT_NOT_FOUND", 404,
                    "run " + runid + " has no records.ndjson");
        }
        return records;
    }

    /**
     * One file of an item, raw. Defense in depth: the identifier
     * charset keeps path syntax out of the segments, and the REAL path
     * of the candidate is re-checked to stay inside the item directory
     * immediately before the read — a symlink pointing outside is a
     * named not-found, never a read.
     */
    public String file(Workflow wf, String runid, String name, String relative) {
        Path dir = itemDir(wf, runid, name);
        // the {*relative} capture arrives with its leading slash
        relative = relative.startsWith("/") ? relative.substring(1) : relative;
        if (relative.isBlank()) {
            throw new ReviewUiException("INVALID_IDENTIFIER", 404, "file path rejected: " + relative);
        }
        for (String segment : relative.split("/")) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")
                    || !segment.matches("[A-Za-z0-9 ._\\-]+")) {
                throw new ReviewUiException("INVALID_IDENTIFIER", 404,
                        "file path rejected: " + relative);
            }
        }
        Path candidate = dir.resolve(relative).normalize();
        if (!candidate.startsWith(dir) || !Files.isRegularFile(candidate)) {
            throw new ReviewUiException("DOCUMENT_NOT_FOUND", 404,
                    "file not found: " + relative);
        }
        Path real;
        try {
            real = candidate.toRealPath();
        } catch (IOException e) {
            throw new ReviewUiException("DOCUMENT_NOT_FOUND", 404, "file not found: " + relative);
        }
        if (!real.startsWith(dir)) {
            throw new ReviewUiException("DOCUMENT_NOT_FOUND", 404,
                    "file resolves outside the item directory: " + relative);
        }
        String content;
        try {
            content = Files.readString(real);
        } catch (IOException e) {
            throw new ReviewUiException("DOCUMENT_UNREADABLE", 503, "file could not be read");
        }
        if (content.getBytes(StandardCharsets.UTF_8).length > MAX_FILE_BYTES) {
            // re-checked after the read: a file grown between the two
            // instants is never served beyond the cap
            throw new ReviewUiException("DOCUMENT_UNREADABLE", 503,
                    "file exceeds the " + MAX_FILE_BYTES / (1024 * 1024) + " MB serving cap: " + relative);
        }
        return content;
    }

    // ---- internals ----

    /**
     * The workflow's runs dir resolved to its real path: every
     * containment comparison below happens against REAL paths, so
     * redundant configured elements or symlinked parents cannot make a
     * listed run unopenable (or the reverse).
     */
    private Path realRunsDir(Workflow wf) {
        if (wf == null || wf.storeBacked()) {
            throw new ReviewUiException("WORKFLOW_NOT_FOUND", 404, "no such workflow view");
        }
        if (!Files.isDirectory(wf.runsDir())) {
            throw new ReviewUiException("RUNS_DIR_UNAVAILABLE", 503,
                    "runs directory is not available: " + wf.runsDir());
        }
        try {
            return wf.runsDir().toRealPath();
        } catch (IOException e) {
            throw new ReviewUiException("RUNS_DIR_UNAVAILABLE", 503,
                    "runs directory is not available: " + wf.runsDir());
        }
    }

    private Path runDir(Workflow wf, String runid) {
        if (!ReviewIdentifiers.isValidRunid(runid)) {
            throw new ReviewUiException("INVALID_IDENTIFIER", 404, "run id rejected: " + runid);
        }
        Path real = realRunsDir(wf);
        Path dir = real.resolve(runid).normalize();
        if (!dir.startsWith(real) || !Files.isDirectory(dir)) {
            throw new ReviewUiException("RUN_NOT_FOUND", 404, "no recorded run " + runid);
        }
        return dir;
    }

    private Path itemDir(Workflow wf, String runid, String name) {
        Path dir = runDir(wf, runid);
        if (name == null || !name.matches("[A-Za-z0-9][A-Za-z0-9._\\-]*")) {
            throw new ReviewUiException("INVALID_IDENTIFIER", 404, "item name rejected: " + name);
        }
        Path item = dir.resolve(name).normalize();
        if (!item.startsWith(dir) || !Files.isDirectory(item)) {
            throw new ReviewUiException("ITEM_NOT_FOUND", 404,
                    "no item " + name + " in run " + runid);
        }
        return item;
    }

    /** True when the file's REAL path stays inside {@code realDir}. */
    private boolean realPathContains(Path realDir, Path p) {
        try {
            return p.toRealPath().startsWith(realDir);
        } catch (IOException e) {
            return false; // vanished or unreadable mid-scan: never listed
        }
    }

    /** Run directories of the workflow, oldest name first (real paths). */
    private List<Path> runDirsAscending(Workflow wf) {
        List<Path> dirs = subdirectories(realRunsDir(wf));
        dirs.sort(Comparator.comparing(p -> p.getFileName().toString()));
        return dirs;
    }

    /**
     * Subdirectories of a directory, hidden ones skipped. Every failure
     * — direct or the unchecked ones NIO throws on mid-iteration
     * mutation — maps to an empty view, never an unchecked escape.
     */
    private List<Path> subdirectories(Path parent) {
        List<Path> out = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(parent)) {
            for (Path p : stream) {
                String name = p.getFileName().toString();
                if (Files.isDirectory(p) && !name.startsWith(".")) {
                    out.add(p);
                }
            }
        } catch (IOException | UncheckedIOException | DirectoryIteratorException e) {
            return List.of(); // vanished mid-scan: empty view, never a half read
        }
        return out;
    }

    private int countEntries(Path runDir) {
        return subdirectories(runDir).size();
    }

    private int countFiles(Path dir) {
        try (var walk = Files.walk(dir)) {
            return (int) walk.filter(Files::isRegularFile).limit(MAX_FILES + 1L).count();
        } catch (IOException | UncheckedIOException | DirectoryIteratorException e) {
            return 0;
        }
    }

    private long sizeOf(Path p) {
        try {
            return Files.size(p);
        } catch (IOException | UncheckedIOException e) {
            return -1;
        }
    }

    /**
     * The run's final report: NEWEST glob match with mtime in
     * {@code [this run's end − slack, next run's end)}. No report while
     * the window is still open is PENDING (newest run); no report in a
     * closed window is NOT_FOUND.
     */
    private ReportResolution reportInWindow(Workflow wf, List<Path> dirsAsc, int idx) {
        LocalDateTime end = mtime(dirsAsc.get(idx));
        if (end == null) {
            return ReportResolution.notFound();
        }
        LocalDateTime lower = end.minus(base.reportSlack());
        LocalDateTime upper = idx + 1 < dirsAsc.size() ? mtime(dirsAsc.get(idx + 1)) : null;

        Path best = null;
        LocalDateTime bestTime = null;
        for (Path p : reportCandidates(wf)) {
            LocalDateTime mtime = mtime(p);
            if (mtime == null) {
                continue;
            }
            boolean afterLower = mtime.isAfter(lower) || mtime.isEqual(lower);
            boolean beforeUpper = upper == null || mtime.isBefore(upper);
            if (afterLower && beforeUpper && (bestTime == null || mtime.isAfter(bestTime))) {
                best = p;
                bestTime = mtime;
            }
        }
        if (best != null) {
            return ReportResolution.found(best);
        }
        return upper == null ? ReportResolution.pending() : ReportResolution.notFound();
    }

    private LocalDateTime mtime(Path p) {
        try {
            return LocalDateTime.ofInstant(Files.getLastModifiedTime(p).toInstant(), ZoneId.systemDefault());
        } catch (IOException | UncheckedIOException e) {
            return null;
        }
    }

    private List<Path> reportCandidates(Workflow wf) {
        List<Path> out = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(wf.reportsDir(), wf.reportGlob())) {
            for (Path p : stream) {
                if (Files.isRegularFile(p)) {
                    out.add(p);
                }
            }
        } catch (IOException | UncheckedIOException | DirectoryIteratorException e) {
            return List.of();
        }
        return out;
    }
}
