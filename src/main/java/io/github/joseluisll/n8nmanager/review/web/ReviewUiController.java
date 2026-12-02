package io.github.joseluisll.n8nmanager.review.web;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser.IndexRow;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser.IndexView;
import io.github.joseluisll.n8nmanager.review.app.ReviewBrowser.RunGroup;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator.ReportResolution;
import io.github.joseluisll.n8nmanager.review.docs.ReviewDocumentLocator.ReportState;
import io.github.joseluisll.n8nmanager.review.domain.ReviewEntry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.List;

import static io.github.joseluisll.n8nmanager.review.web.ReviewHtml.esc;

/**
 * Review results web UI (US-12): read-only, loopback-served pages under
 * the operator-configured base path. Strictly no writes.
 */
@Controller
@ConditionalOnWebApplication
public class ReviewUiController {

    private final ReviewBrowser browser;
    private final ReviewUiProperties props;

    public ReviewUiController(ReviewBrowser browser, ReviewUiProperties props) {
        this.browser = browser;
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
                            "<h1>Review results</h1><p>No reviews recorded yet.</p>"));
        }
        StringBuilder body = new StringBuilder("<h1>Review results</h1>");
        for (RunGroup run : view.runs()) {
            body.append(runSection(run));
        }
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
        StringBuilder body = new StringBuilder("<p><a href=\"" + esc(props.basePath())
                + "\">&larr; all reviews</a></p><h1>Run " + esc(runid) + "</h1>");
        body.append(reportLine(run.report(), runid));
        body.append(table(run.rows()));
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML)
                .body(ReviewHtml.page("Run " + runid, body.toString()));
    }

    private String runSection(RunGroup run) {
        return "<h2><a href=\"" + esc(props.basePath()) + "/run/"
                + esc(run.runid()) + "\">run " + esc(run.runid()) + "</a></h2>"
                + reportLine(run.report(), run.runid())
                + table(run.rows());
    }

    private String reportLine(ReportResolution report, String runid) {
        return switch (report.state()) {
            case FOUND -> "<p>Final report: <a href=\"" + esc(props.basePath()) + "/run/"
                    + esc(runid) + "/report\">view</a> &middot; <a href=\"" + esc(props.basePath())
                    + "/run/" + esc(runid) + "/report/raw\">raw</a></p>";
            case PENDING -> "<p class=\"report-pending\">Final report: PENDING "
                    + "(run not assembled yet or assembler still writing)</p>";
            case NOT_FOUND -> "<p class=\"report-missing\">Final report: NOT FOUND</p>";
        };
    }

    private String table(List<IndexRow> rows) {
        StringBuilder sb = new StringBuilder("<table><tr><th>PR</th><th>repo</th><th>verdict</th>"
                + "<th>verification</th><th>head</th><th>reviewed at</th><th>review document</th></tr>");
        for (IndexRow row : rows) {
            ReviewEntry e = row.entry();
            sb.append("<tr>")
                    .append("<td><a href=\"").append(esc(props.basePath())).append("/pr/")
                    .append(e.pr()).append("\">").append(e.pr()).append("</a></td>")
                    .append("<td>").append(esc(e.repo())).append("</td>")
                    .append("<td>").append(esc(e.verdict())).append("</td>")
                    .append("<td>").append(esc(e.verification())).append("</td>")
                    .append("<td>").append(esc(e.head())).append("</td>")
                    .append("<td>").append(esc(String.valueOf(e.reviewedAt()))).append("</td>");
            if (row.draftPresent()) {
                sb.append("<td class=\"ok\">present</td>");
            } else {
                sb.append("<td class=\"bad\">MISSING (recorded document not locatable)</td>");
            }
            sb.append("</tr>");
        }
        return sb.append("</table>").toString();
    }
}
