package io.github.joseluisll.n8nmanager.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

/**
 * Sidebar workflows beyond WF-04 (US-12.5). WF-04 stays defined by the
 * flat {@code n8n.review-ui.*} keys (store-backed); each entry under
 * {@code n8n.review-ui.workflows.<id>} is a run-directory workflow: no
 * SQLite store, the run ids are directory names under {@code runs-dir}.
 */
@ConfigurationProperties(prefix = "n8n.review-ui")
public record ReviewWorkflowsProperties(Map<String, WorkflowDef> workflows) {

    public record WorkflowDef(String label, String runsDir, String reportsDir, String reportGlob) {
    }

    public ReviewWorkflowsProperties {
        workflows = workflows == null ? Map.of() : Map.copyOf(workflows);
    }
}
