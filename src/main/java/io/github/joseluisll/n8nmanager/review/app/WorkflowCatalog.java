package io.github.joseluisll.n8nmanager.review.app;

import io.github.joseluisll.n8nmanager.config.ReviewUiProperties;
import io.github.joseluisll.n8nmanager.config.ReviewWorkflowsProperties;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The workflows browsable from the review UI's left menu (US-12.5).
 * WF-04 is the store-backed workflow defined by the flat review-ui
 * keys; the configured map adds run-directory workflows (WF-05, WF-06).
 * The catalog is immutable and validated at boot: ids must be URL-safe,
 * run-directory workflows need a runs dir plus report location.
 */
@Service
public class WorkflowCatalog {

    /** The store-backed default workflow every URL without a wf id maps to. */
    public static final String DEFAULT_WORKFLOW = "wf04";

    public record Workflow(String id, String label, Path runsDir, Path reportsDir, String reportGlob) {

        /** True when the workflow has a SQLite store (WF-04 shape). */
        public boolean storeBacked() {
            return runsDir == null;
        }
    }

    private final List<Workflow> workflows;

    public WorkflowCatalog(ReviewUiProperties base, ReviewWorkflowsProperties extra) {
        List<Workflow> list = new ArrayList<>();
        list.add(new Workflow(DEFAULT_WORKFLOW, "WF-04 · Deep review",
                null, Path.of(base.reportsDir()), base.reportGlob()));
        for (Map.Entry<String, ReviewWorkflowsProperties.WorkflowDef> e
                : extra.workflows().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .toList()) {
            String id = e.getKey();
            if (!id.matches("[a-z0-9]{2,10}")) {
                throw new IllegalArgumentException(
                        "n8n.review-ui.workflows id must be 2-10 lowercase alphanumeric chars: " + id);
            }
            ReviewWorkflowsProperties.WorkflowDef def = e.getValue();
            if (id.equals(DEFAULT_WORKFLOW)) {
                throw new IllegalArgumentException(
                        "n8n.review-ui.workflows id " + id + " collides with the default store-backed workflow");
            }
            if (def == null || def.runsDir() == null || def.runsDir().isBlank()) {
                throw new IllegalArgumentException(
                        "n8n.review-ui.workflows." + id + ".runs-dir must not be blank");
            }
            if (def.reportsDir() == null || def.reportsDir().isBlank()
                    || def.reportGlob() == null || def.reportGlob().isBlank()) {
                throw new IllegalArgumentException(
                        "n8n.review-ui.workflows." + id + " needs reports-dir and report-glob");
            }
            String label = def.label() == null || def.label().isBlank() ? id : def.label();
            list.add(new Workflow(id, label, Path.of(def.runsDir()),
                    Path.of(def.reportsDir()), def.reportGlob()));
        }
        this.workflows = List.copyOf(list);
    }

    /** Every workflow in sidebar order: WF-04 first, then configured ids sorted. */
    public List<Workflow> all() {
        return workflows;
    }

    /** The workflow with the given id, or null. */
    public Workflow byId(String id) {
        return workflows.stream().filter(w -> w.id().equals(id)).findFirst().orElse(null);
    }
}
