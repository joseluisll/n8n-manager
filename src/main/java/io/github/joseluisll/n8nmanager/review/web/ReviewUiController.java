package io.github.joseluisll.n8nmanager.review.web;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser.EntryPage;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser.IndexRow;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser.IndexView;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser.RunGroup;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator.ReportResolution;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator.ReportState;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentReader;
import io.github.joseluisll.n8nmanager.review.domain.ReviewEntry;
import io.github.joseluisll.n8nmanager.review.render.MarkdownRenderer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseBody;

import java.nio.file.Path;
import java.util.List;

import static io.github.joseluisll.n8nmanager.review.web.ReviewHtml.chip;
import static io.github.joseluisll.n8nmanager.review.web.ReviewHtml.esc;

/**
 * Review results web UI (US-12): read-only, loopback-served pages under
 * the operator-configured base path. Strictly no writes. Markup is
 * assembled here with the shared theme in {@link ReviewHtml}.
 */
@Controller
@ConditionalOnWebApplication
public class ReviewUiController {

    private final ReviewBrowser browser;
    private final ReviewDocumentReader documents;
    private final MarkdownRenderer markdown;
    private final ReviewUiProperties props;

    public ReviewUiController(ReviewBrowser browser, ReviewDocumentReader documents,
            MarkdownRenderer markdown, ReviewUiProperties props) {
        this.browser = browser;
        this.documents = documents;
        this.markdown = markdown;
        this.props = props;
    }

    /** Index: every store row, newest first, grouped by run. */
    @GetMapping("${n8n.review-ui.base-path:/review}")
    @ResponseBody
    public ResponseEntity<String> index() {
        IndexView view = browser.index();
        if (view.runs().isEmpty()) {
            return ResponseEntity.ok().contentType(MediaType.TEXT_HTML)
                    .body(ReviewHtml.page("Review results",
                            ReviewHtml.topbar("review results")
                                    + "<main><h1>Review results</h1>"
                                    + "<p class=\"muted\">No reviews recorded yet.</p></main>"));
        }
        StringBuilder body = new StringBuilder(ReviewHtml.topbar("review results"))
                .append("<main><h1>Review results</h1>")
                .append(ReviewHtml.toolbar());
        for (RunGroup run : view.runs()) {
            body.append(runSection(run));
        }
        body.append("</main>").append(ReviewHtml.FILTER_SCRIPT);
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML)
                .body(ReviewHtml.page("Review results", body.toString()));
    }

    /** One run: batch and single-PR runs share the same view. */
    @GetMapping("${n8n.review-ui.base-path:/review}/run/{runid}")
    @ResponseBody
    public ResponseEntity<String> run(@PathVariable String runid) {
        if (!ReviewIdentifiers.isValidRunid(runid)) {
            throw new ReviewUiException("INVALID_IDENTIFIER", 404,
                    "run id rejected: " + runid);
        }
        RunGroup run = browser.run(runid);
        if (run.rows().isEmpty()) {
            throw new ReviewUiException("RUN_NOT_FOUND", 404,
                    "no recorded review for run " + runid);
        }
        StringBuilder body = new StringBuilder(ReviewHtml.topbar("run " + runid))
                .append("<main><p class=\"crumbs\"><a href=\"").append(esc(props.basePath()))
                .append("\">&larr; all reviews</a></p><h1>Run ").append(esc(runid)).append("</h1>");
        body.append("<div class=\"runhead\">").append(reportLine(run.report(), runid, "#report"))
                .append("</div>");
        body.append(table(run.rows()));
        if (run.report().state() == ReportState.FOUND) {
            body.append("<div class=\"report-body\"><h2 id=\"report\">Final report</h2>")
                    .append(markdown.toHtml(documents.read(run.report().path())))
                    .append("</div>");
        }
        body.append("</main>").append(ReviewHtml.FILTER_SCRIPT);
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML)
                .body(ReviewHtml.page("Run " + runid, body.toString()));
    }

    /** The run's final report, raw (unmodified). */
    @GetMapping("${n8n.review-ui.base-path:/review}/run/{runid}/report/raw")
    @ResponseBody
    public ResponseEntity<String> runReportRaw(@PathVariable String runid) {
        ReportResolution report = requireReport(runid);
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN)
                .body(documents.read(report.path()));
    }

    /** One PR's review page: metadata plus its internal review document. */
    @GetMapping("${n8n.review-ui.base-path:/review}/pr/{pr}")
    @ResponseBody
    public ResponseEntity<String> pr(@PathVariable String pr) {
        EntryPage page = requirePr(pr);
        ReviewEntry e = page.entry();
        Path draft = browser.draftPathOf(e)
                .orElseThrow(() -> new ReviewUiException("DOCUMENT_NOT_FOUND", 404,
                        "the review document of PR " + pr + " is recorded but not locatable"));
        StringBuilder body = new StringBuilder(ReviewHtml.topbar("PR " + e.pr()))
                .append("<main><p class=\"crumbs\"><a href=\"").append(esc(props.basePath()))
                .append("\">&larr; all reviews</a></p><h1>PR ").append(e.pr())
                .append(" &mdash; ").append(esc(e.repo())).append("</h1>");
        body.append("<table class=\"meta-table\"><tbody>")
                .append("<tr><th>verdict</th><td>").append(chip(e.verdict(), "verdict")).append("</td></tr>")
                .append("<tr><th>verification</th><td>").append(chip(e.verification(), "status")).append("</td></tr>")
                .append("<tr><th>head</th><td class=\"mono\">").append(esc(e.head())).append("</td></tr>")
                .append("<tr><th>run</th><td><a href=\"").append(esc(props.basePath())).append("/run/")
                .append(esc(e.runid())).append("\">").append(esc(e.runid())).append("</a></td></tr>")
                .append("<tr><th>reviewed at</th><td class=\"mono\">").append(esc(String.valueOf(e.reviewedAt()))).append("</td></tr>")
                .append("</tbody></table>");
        body.append("<p>Review document: <a href=\"" + esc(props.basePath()) + "/pr/" + e.pr()
                + "/raw\">raw</a></p>");
        body.append("<div class=\"report-body\">")
                .append(markdown.toHtml(documents.read(draft)))
                .append("</div>");
        body.append("</main>");
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML)
                .body(ReviewHtml.page("PR " + e.pr(), body.toString()));
    }

    /** The PR's internal review document, raw (unmodified). */
    @GetMapping("${n8n.review-ui.base-path:/review}/pr/{pr}/raw")
    @ResponseBody
    public ResponseEntity<String> prRaw(@PathVariable String pr) {
        EntryPage page = requirePr(pr);
        Path draft = browser.draftPathOf(page.entry())
                .orElseThrow(() -> new ReviewUiException("DOCUMENT_NOT_FOUND", 404,
                        "the review document of PR " + pr + " is recorded but not locatable"));
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN)
                .body(documents.read(draft));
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

    private ReportResolution requireReport(String runid) {
        if (!ReviewIdentifiers.isValidRunid(runid)) {
            throw new ReviewUiException("INVALID_IDENTIFIER", 404, "run id rejected: " + runid);
        }
        RunGroup run = browser.run(runid);
        if (run.rows().isEmpty()) {
            throw new ReviewUiException("RUN_NOT_FOUND", 404, "no recorded review for run " + runid);
        }
        ReportResolution report = run.report();
        return switch (report.state()) {
            case FOUND -> report;
            case PENDING -> throw new ReviewUiException("DOCUMENT_PENDING", 404,
                    "the final report of run " + runid + " is not written yet");
            case NOT_FOUND -> throw new ReviewUiException("DOCUMENT_NOT_FOUND", 404,
                    "no final report located for run " + runid);
        };
    }

    private String runSection(RunGroup run) {
        int count = run.rows().size();
        return "<div class=\"run\">"
                + "<div class=\"runhead\"><h2><a href=\"" + esc(props.basePath()) + "/run/"
                + esc(run.runid()) + "\">run " + esc(run.runid()) + "</a></h2>"
                + "<span class=\"meta\">" + count + (count == 1 ? " review" : " reviews") + "</span>"
                + reportLine(run.report(), run.runid(),
                        props.basePath() + "/run/" + run.runid() + "#report")
                + "</div>"
                + table(run.rows())
                + "</div>";
    }

    private String reportLine(ReportResolution report, String runid, String viewHref) {
        return "<span class=\"meta\">Final report:</span> " + switch (report.state()) {
            case FOUND -> chip("report ready", "status") + " <a href=\"" + esc(viewHref)
                    + "\">view</a> &middot; <a href=\"" + esc(props.basePath()) + "/run/"
                    + esc(runid) + "/report/raw\">raw</a>";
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
                    .append("<td><a href=\"").append(esc(props.basePath())).append("/pr/")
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
