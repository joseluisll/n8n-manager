package io.github.joseluisll.n8nmanager.review.web;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser.EntryPage;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser.IndexRow;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser.IndexView;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser.RunGroup;
import io.github.joseluisll.n8nmanager.review.app.WorkflowCatalog;
import io.github.joseluisll.n8nmanager.review.app.WorkflowCatalog.Workflow;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator.ReportResolution;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator.ReportState;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentReader;
import io.github.joseluisll.n8nmanager.review.domain.ReviewEntry;
import io.github.joseluisll.n8nmanager.review.render.MarkdownRenderer;
import io.github.joseluisll.n8nmanager.review.runs.RunsBrowser;
import io.github.joseluisll.n8nmanager.review.runs.RunsBrowser.EntrySummary;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseBody;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;

import static io.github.joseluisll.n8nmanager.review.web.ReviewHtml.chip;
import static io.github.joseluisll.n8nmanager.review.web.ReviewHtml.esc;

/**
 * Review results web UI (US-12, US-12.5): read-only, loopback-served
 * pages under the operator-configured base path, with a left menu to
 * switch the browsed workflow. WF-04 is store-backed; configured
 * workflows (WF-05, WF-06) are run-directory workflows. Strictly no
 * writes. Markup is assembled here with the theme in {@link ReviewHtml}.
 */
@Controller
@ConditionalOnWebApplication
public class ReviewUiController {

    private final ReviewBrowser browser;
    private final RunsBrowser runs;
    private final WorkflowCatalog catalog;
    private final ReviewDocumentReader documents;
    private final MarkdownRenderer markdown;
    private final ReviewUiProperties props;

    public ReviewUiController(ReviewBrowser browser, RunsBrowser runs, WorkflowCatalog catalog,
            ReviewDocumentReader documents, MarkdownRenderer markdown, ReviewUiProperties props) {
        this.browser = browser;
        this.runs = runs;
        this.catalog = catalog;
        this.documents = documents;
        this.markdown = markdown;
        this.props = props;
    }

    /** Root: the default workflow (WF-04). */
    @GetMapping("${n8n.review-ui.base-path:/review}")
    @ResponseBody
    public ResponseEntity<String> indexRoot() {
        return redirect(props.basePath() + "/" + WorkflowCatalog.DEFAULT_WORKFLOW);
    }

    /** One workflow's index: run groups (WF-04) or run directories. */
    @GetMapping("${n8n.review-ui.base-path:/review}/{wf}")
    @ResponseBody
    public ResponseEntity<String> index(@PathVariable String wf) {
        Workflow workflow = workflow(wf);
        String main = workflow.storeBacked() ? storeIndexMain() : runsIndexMain(workflow);
        return html("Review results", workflow.id(), main, true);
    }

    /** One run of a workflow: store group (WF-04) or run directory view. */
    @GetMapping("${n8n.review-ui.base-path:/review}/{wf}/run/{runid}")
    @ResponseBody
    public ResponseEntity<String> run(@PathVariable String wf, @PathVariable String runid) {
        Workflow workflow = workflow(wf);
        String main = workflow.storeBacked() ? storeRunMain(runid) : runsRunMain(workflow, runid);
        return html("Run " + runid, workflow.id(), main, true);
    }

    /** The run's final report, raw (unmodified). */
    @GetMapping("${n8n.review-ui.base-path:/review}/{wf}/run/{runid}/report/raw")
    @ResponseBody
    public ResponseEntity<String> runReportRaw(@PathVariable String wf, @PathVariable String runid) {
        Workflow workflow = workflow(wf);
        ReportResolution report = workflow.storeBacked()
                ? requireStoreReport(runid)
                : runs.run(workflow, runid).report();
        if (report.state() != ReportState.FOUND) {
            throw reportError(report, runid);
        }
        return raw(documents.read(report.path()));
    }

    /** The run's records.ndjson (run-directory workflows), raw. */
    @GetMapping("${n8n.review-ui.base-path:/review}/{wf}/run/{runid}/records")
    @ResponseBody
    public ResponseEntity<String> runRecords(@PathVariable String wf, @PathVariable String runid) {
        Workflow workflow = workflow(wf);
        if (workflow.storeBacked()) {
            throw new ReviewUiException("ITEM_NOT_FOUND", 404,
                    "workflow " + wf + " has no run records");
        }
        return raw(documents.read(runs.records(workflow, runid)));
    }

    /** One PR's review page (WF-04): metadata plus its internal review document. */
    @GetMapping("${n8n.review-ui.base-path:/review}/{wf}/pr/{pr}")
    @ResponseBody
    public ResponseEntity<String> pr(@PathVariable String wf, @PathVariable String pr) {
        if (!workflow(wf).storeBacked()) {
            throw new ReviewUiException("PR_NOT_FOUND", 404,
                    "workflow " + wf + " has no PR review store");
        }
        requirePr(pr); // named 404s for unknown/invalid PRs
        return html("PR " + pr, wf, storePrMain(pr), false);
    }

    /** The PR's internal review document, raw (unmodified). */
    @GetMapping("${n8n.review-ui.base-path:/review}/{wf}/pr/{pr}/raw")
    @ResponseBody
    public ResponseEntity<String> prRaw(@PathVariable String wf, @PathVariable String pr) {
        if (!workflow(wf).storeBacked()) {
            throw new ReviewUiException("PR_NOT_FOUND", 404,
                    "workflow " + wf + " has no PR review store");
        }
        EntryPage page = requirePr(pr);
        return raw(readDraft(page));
    }

    /** One item (entry directory) of a run-directory workflow. */
    @GetMapping("${n8n.review-ui.base-path:/review}/{wf}/run/{runid}/item/{name}")
    @ResponseBody
    public ResponseEntity<String> item(@PathVariable String wf, @PathVariable String runid,
            @PathVariable String name) {
        Workflow workflow = workflow(wf);
        if (workflow.storeBacked()) {
            throw new ReviewUiException("ITEM_NOT_FOUND", 404,
                    "workflow " + wf + " has no run items");
        }
        RunsBrowser.ItemView view = runs.item(workflow, runid, name);
        StringBuilder main = new StringBuilder("<p class=\"crumbs\"><a href=\"")
                .append(esc(props.basePath())).append("/").append(esc(wf)).append("/run/")
                .append(esc(runid)).append("\">&larr; run ").append(esc(runid)).append("</a></p>")
                .append("<h1>").append(esc(name)).append("</h1>")
                .append("<table><thead><tr><th>file</th><th>size</th><th></th></tr></thead><tbody>");
        for (RunsBrowser.FileRef f : view.files()) {
            String href = props.basePath() + "/" + esc(wf) + "/run/" + esc(runid)
                    + "/item/" + esc(name) + "/file/" + f.relative();
            main.append("<tr><td class=\"mono\">").append(esc(f.relative())).append("</td>")
                    .append("<td class=\"mono\">").append(f.size() < 0 ? "?" : f.size() + " B").append("</td>")
                    .append("<td><a href=\"").append(esc(href)).append("\">raw</a></td></tr>");
        }
        main.append("</tbody></table>");
        return html(name, wf, main.toString(), false);
    }

    /** One file of an item, raw (unmodified). */
    @GetMapping("${n8n.review-ui.base-path:/review}/{wf}/run/{runid}/item/{name}/file/{*relative}")
    @ResponseBody
    public ResponseEntity<String> itemFile(@PathVariable String wf, @PathVariable String runid,
            @PathVariable String name, @PathVariable String relative) {
        return raw(runs.file(workflow(wf), runid, name, relative));
    }

    // ---- legacy (pre-US-12.5) URLs -> WF-04 ----

    @GetMapping("${n8n.review-ui.base-path:/review}/run/{runid}")
    @ResponseBody
    public ResponseEntity<String> legacyRun(@PathVariable String runid) {
        if (!ReviewIdentifiers.isValidRunid(runid)) {
            throw new ReviewUiException("INVALID_IDENTIFIER", 404, "run id rejected: " + runid);
        }
        return redirect(props.basePath() + "/" + WorkflowCatalog.DEFAULT_WORKFLOW + "/run/" + runid);
    }

    @GetMapping("${n8n.review-ui.base-path:/review}/run/{runid}/report/raw")
    @ResponseBody
    public ResponseEntity<String> legacyRunReportRaw(@PathVariable String runid) {
        if (!ReviewIdentifiers.isValidRunid(runid)) {
            throw new ReviewUiException("INVALID_IDENTIFIER", 404, "run id rejected: " + runid);
        }
        return redirect(props.basePath() + "/" + WorkflowCatalog.DEFAULT_WORKFLOW + "/run/" + runid + "/report/raw");
    }

    @GetMapping("${n8n.review-ui.base-path:/review}/pr/{pr}")
    @ResponseBody
    public ResponseEntity<String> legacyPr(@PathVariable String pr) {
        if (pr == null || !pr.matches("\\d{1,9}")) {
            throw new ReviewUiException("INVALID_IDENTIFIER", 404, "PR id rejected: " + pr);
        }
        return redirect(props.basePath() + "/" + WorkflowCatalog.DEFAULT_WORKFLOW + "/pr/" + pr);
    }

    @GetMapping("${n8n.review-ui.base-path:/review}/pr/{pr}/raw")
    @ResponseBody
    public ResponseEntity<String> legacyPrRaw(@PathVariable String pr) {
        if (pr == null || !pr.matches("\\d{1,9}")) {
            throw new ReviewUiException("INVALID_IDENTIFIER", 404, "PR id rejected: " + pr);
        }
        return redirect(props.basePath() + "/" + WorkflowCatalog.DEFAULT_WORKFLOW + "/pr/" + pr + "/raw");
    }

    // ---- WF-04 (store-backed) views ----

    private String storeIndexMain() {
        IndexView view = browser.index();
        if (view.runs().isEmpty()) {
            return "<h1>Review results</h1><p class=\"muted\">No reviews recorded yet.</p>";
        }
        StringBuilder main = new StringBuilder("<h1>Review results</h1>").append(ReviewHtml.toolbar());
        for (RunGroup run : view.runs()) {
            main.append(runSection(run));
        }
        return main.toString();
    }

    private String storeRunMain(String runid) {
        if (!ReviewIdentifiers.isValidRunid(runid)) {
            throw new ReviewUiException("INVALID_IDENTIFIER", 404, "run id rejected: " + runid);
        }
        RunGroup run = browser.run(runid);
        if (run.rows().isEmpty()) {
            throw new ReviewUiException("RUN_NOT_FOUND", 404, "no recorded review for run " + runid);
        }
        StringBuilder main = new StringBuilder("<p class=\"crumbs\"><a href=\"")
                .append(esc(props.basePath())).append("/" + WorkflowCatalog.DEFAULT_WORKFLOW + "\">&larr; WF-04 reviews</a></p>")
                .append("<h1>Run ").append(esc(runid)).append("</h1>")
                .append("<div class=\"runhead\">")
                .append(reportLine(run.report(),
                        props.basePath() + "/" + WorkflowCatalog.DEFAULT_WORKFLOW + "/run/" + runid + "#report",
                        props.basePath() + "/" + WorkflowCatalog.DEFAULT_WORKFLOW + "/run/" + runid + "/report/raw"))
                .append("</div>").append(table(run.rows()));
        if (run.report().state() == ReportState.FOUND) {
            main.append("<div class=\"report-body\"><h2 id=\"report\">Final report</h2>")
                    .append(markdown.toHtml(documents.read(run.report().path())))
                    .append("</div>");
        }
        return main.toString();
    }

    private String storePrMain(String pr) {
        EntryPage page = requirePr(pr);
        ReviewEntry e = page.entry();
        readDraft(page); // DOCUMENT_NOT_FOUND when the recorded draft is not locatable
        StringBuilder main = new StringBuilder("<p class=\"crumbs\"><a href=\"")
                .append(esc(props.basePath())).append("/" + WorkflowCatalog.DEFAULT_WORKFLOW + "\">&larr; WF-04 reviews</a></p>")
                .append("<h1>PR ").append(e.pr()).append(" &mdash; ").append(esc(e.repo())).append("</h1>");
        main.append("<table class=\"meta-table\"><tbody>")
                .append("<tr><th>verdict</th><td>").append(chip(e.verdict(), "verdict")).append("</td></tr>")
                .append("<tr><th>verification</th><td>").append(chip(e.verification(), "status")).append("</td></tr>")
                .append("<tr><th>head</th><td class=\"mono\">").append(esc(e.head())).append("</td></tr>")
                .append("<tr><th>run</th><td><a href=\"").append(esc(props.basePath())).append("/" + WorkflowCatalog.DEFAULT_WORKFLOW + "/run/")
                .append(esc(e.runid())).append("\">").append(esc(e.runid())).append("</a></td></tr>")
                .append("<tr><th>reviewed at</th><td class=\"mono\">").append(esc(String.valueOf(e.reviewedAt()))).append("</td></tr>")
                .append("</tbody></table>");
        main.append("<p>Review document: <a href=\"" + esc(props.basePath()) + "/" + WorkflowCatalog.DEFAULT_WORKFLOW + "/pr/" + e.pr()
                + "/raw\">raw</a></p>");
        main.append("<div class=\"report-body\">")
                .append(markdown.toHtml(documents.read(draftPathOrThrow(page))))
                .append("</div>");
        return main.toString();
    }

    private EntryPage requirePr(String pr) {
        if (pr == null || !pr.matches("\\d{1,9}")) {
            throw new ReviewUiException("INVALID_IDENTIFIER", 404, "PR id rejected: " + pr);
        }
        int number = Integer.parseInt(pr);
        EntryPage page = browser.pr(number);
        if (page == null) {
            throw new ReviewUiException("PR_NOT_FOUND", 404, "no recorded review for PR " + pr);
        }
        return page;
    }

    private ReportResolution requireStoreReport(String runid) {
        if (!ReviewIdentifiers.isValidRunid(runid)) {
            throw new ReviewUiException("INVALID_IDENTIFIER", 404, "run id rejected: " + runid);
        }
        RunGroup run = browser.run(runid);
        if (run.rows().isEmpty()) {
            throw new ReviewUiException("RUN_NOT_FOUND", 404, "no recorded review for run " + runid);
        }
        return run.report();
    }

    private ReviewUiException reportError(ReportResolution report, String runid) {
        return switch (report.state()) {
            case PENDING -> new ReviewUiException("DOCUMENT_PENDING", 404,
                    "the final report of run " + runid + " is not written yet");
            default -> new ReviewUiException("DOCUMENT_NOT_FOUND", 404,
                    "no final report located for run " + runid);
        };
    }

    private Path draftPathOrThrow(EntryPage page) {
        return browser.draftPathOf(page.entry())
                .orElseThrow(() -> new ReviewUiException("DOCUMENT_NOT_FOUND", 404,
                        "the review document of PR " + page.entry().pr() + " is recorded but not locatable"));
    }

    private String readDraft(EntryPage page) {
        return documents.read(draftPathOrThrow(page));
    }

    // ---- run-directory workflow views ----

    private String runsIndexMain(Workflow wf) {
        RunsBrowser.RunsIndexView view = runs.index(wf);
        if (view.runs().isEmpty()) {
            return "<h1>" + esc(wf.label()) + "</h1><p class=\"muted\">No runs recorded yet.</p>";
        }
        StringBuilder main = new StringBuilder("<h1>").append(esc(wf.label())).append("</h1>")
                .append(ReviewHtml.toolbar())
                .append("<table><thead><tr><th>run</th><th>items</th><th>final report</th></tr></thead><tbody>");
        for (RunsBrowser.RunSummary s : view.runs()) {
            main.append("<tr><td><a href=\"").append(esc(props.basePath())).append("/").append(esc(wf.id()))
                    .append("/run/").append(esc(s.runid())).append("\">").append(esc(s.runid())).append("</a></td>")
                    .append("<td>").append(s.entryCount()).append("</td>")
                    .append("<td>").append(reportChip(s.report(),
                            props.basePath() + "/" + wf.id() + "/run/" + s.runid() + "#report",
                            props.basePath() + "/" + wf.id() + "/run/" + s.runid() + "/report/raw"))
                    .append("</td></tr>");
        }
        return main.append("</tbody></table>").toString();
    }

    private String runsRunMain(Workflow wf, String runid) {
        RunsBrowser.RunView view = runs.run(wf, runid);
        StringBuilder main = new StringBuilder("<p class=\"crumbs\"><a href=\"")
                .append(esc(props.basePath())).append("/").append(esc(wf.id())).append("\">&larr; ")
                .append(esc(wf.label())).append("</a></p>")
                .append("<h1>Run ").append(esc(runid)).append("</h1>")
                .append("<div class=\"runhead\">")
                .append(reportLine(view.report(),
                        props.basePath() + "/" + wf.id() + "/run/" + runid + "#report",
                        props.basePath() + "/" + wf.id() + "/run/" + runid + "/report/raw"))
                .append("</div>");
        if (view.recordsPresent()) {
            main.append("<p>Per-item execution records: <a href=\"").append(esc(props.basePath()))
                    .append("/").append(esc(wf.id())).append("/run/").append(esc(runid))
                    .append("/records\">records.ndjson</a> (raw)</p>");
        }
        main.append("<table><thead><tr><th>item</th><th>files</th></tr></thead><tbody>");
        for (EntrySummary e : view.entries()) {
            main.append("<tr><td><a href=\"").append(esc(props.basePath())).append("/").append(esc(wf.id()))
                    .append("/run/").append(esc(runid)).append("/item/").append(esc(e.name())).append("\">")
                    .append(esc(e.name())).append("</a></td><td>").append(e.fileCount()).append("</td></tr>");
        }
        main.append("</tbody></table>");
        if (view.report().state() == ReportState.FOUND) {
            main.append("<div class=\"report-body\"><h2 id=\"report\">Final report</h2>")
                    .append(markdown.toHtml(documents.read(view.report().path())))
                    .append("</div>");
        }
        return main.toString();
    }

    // ---- shared rendering ----

    private ResponseEntity<String> html(String title, String activeWf, String mainHtml, boolean withFilter) {
        String body = ReviewHtml.frame("review results",
                catalog.all(), activeWf, props.basePath(), mainHtml)
                + (withFilter ? ReviewHtml.FILTER_SCRIPT : "");
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML)
                .body(ReviewHtml.page(title, body));
    }

    private ResponseEntity<String> raw(String content) {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(content);
    }

    private ResponseEntity<String> redirect(String location) {
        return ResponseEntity.status(302).location(URI.create(location)).build();
    }

    private Workflow workflow(String wf) {
        Workflow workflow = catalog.byId(wf);
        if (workflow == null) {
            throw new ReviewUiException("WORKFLOW_NOT_FOUND", 404, "no such workflow: " + wf);
        }
        return workflow;
    }

    private String runSection(RunGroup run) {
        int count = run.rows().size();
        return "<div class=\"run\">"
                + "<div class=\"runhead\"><h2><a href=\"" + esc(props.basePath()) + "/" + WorkflowCatalog.DEFAULT_WORKFLOW + "/run/"
                + esc(run.runid()) + "\">run " + esc(run.runid()) + "</a></h2>"
                + "<span class=\"meta\">" + count + (count == 1 ? " review" : " reviews") + "</span>"
                + reportLine(run.report(),
                        props.basePath() + "/" + WorkflowCatalog.DEFAULT_WORKFLOW + "/run/" + run.runid() + "#report",
                        props.basePath() + "/" + WorkflowCatalog.DEFAULT_WORKFLOW + "/run/" + run.runid() + "/report/raw")
                + "</div>"
                + table(run.rows())
                + "</div>";
    }

    private String reportLine(ReportResolution report, String viewHref, String rawHref) {
        return "<span class=\"meta\">Final report:</span> " + reportChip(report, viewHref, rawHref);
    }

    private String reportChip(ReportResolution report, String viewHref, String rawHref) {
        return switch (report.state()) {
            case FOUND -> chip("report ready", "status") + " <a href=\"" + esc(viewHref)
                    + "\">view</a> &middot; <a href=\"" + esc(rawHref) + "\">raw</a>";
            case PENDING -> "<span class=\"chip tone-amber\"><span class=\"dot\"></span>PENDING</span> "
                    + "<span class=\"meta\">run not assembled yet or assembler still writing</span>";
            case NOT_FOUND -> chip("NOT FOUND", "verdict");
        };
    }

    private String table(List<IndexRow> rows) {
        StringBuilder sb = new StringBuilder("<table><thead><tr><th>PR</th><th>repo</th><th>verdict</th>"
                + "<th>verification</th><th>head</th><th>reviewed at</th><th>review document</th></tr></thead><tbody>");
        for (IndexRow row : rows) {
            ReviewEntry e = row.entry();
            sb.append("<tr>")
                    .append("<td><a href=\"").append(esc(props.basePath())).append("/" + WorkflowCatalog.DEFAULT_WORKFLOW + "/pr/")
                    .append(e.pr()).append("\">").append(e.pr()).append("</a></td>")
                    .append("<td class=\"mono\">").append(esc(e.repo())).append("</td>")
                    .append("<td>").append(chip(e.verdict(), "verdict")).append("</td>")
                    .append("<td>").append(chip(e.verification(), "status")).append("</td>")
                    .append("<td class=\"mono\">").append(esc(e.head())).append("</td>")
                    .append("<td class=\"mono\">").append(esc(String.valueOf(e.reviewedAt()))).append("</td>");
            if (row.draftPresent()) {
                sb.append("<td class=\"ok\">present</td>");
            } else {
                sb.append("<td class=\"missing\">MISSING (recorded document not locatable)</td>");
            }
            sb.append("</tr>");
        }
        return sb.append("</tbody></table>").toString();
    }
}
