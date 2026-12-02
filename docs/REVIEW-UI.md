# Review results web UI (US-12)

A browsable web interface for the results of the review workflow family:
the review store index (individual and batch runs), the execution-level
final report of each run and the detailed internal review document of
each PR — served by the n8n-manager daemon itself.

Status of the slices:

| Requirement | Scope | Status |
|---|---|---|
| US-12.3 | Loopback web serving (this page, serving semantics) | delivered |
| US-12.1 | Review index from the review store | delivered |
| US-12.2 | Review document rendering | delivered |
| US-12.4 | Read-only and path-safety semantics | delivered |
| US-12.5 | Workflow menu (WF-04/05/06) and run-directory browsing | delivered |

## Serving semantics (US-12.3)

- The web UI is served by the daemon's **server mode**, activated with
  the `server` profile. The profile must NOT be passed as a program
  argument: Spring Shell's non-interactive runner treats program args
  as shell commands. Activate it as a JVM system property or an
  environment variable instead:

  ```
  java -Dspring.profiles.active=server -jar target/n8n-manager-0.1.0-SNAPSHOT.jar
  # or
  SPRING_PROFILES_ACTIVE=server java -jar target/n8n-manager-0.1.0-SNAPSHOT.jar
  ```

- Without the profile nothing changes: the application keeps
  `spring.main.web-application-type: none`, no listener is created, and
  the CLI works exactly as before.
- In server mode the embedded servlet container binds the **loopback
  interface only** (`server.address: 127.0.0.1` in
  `application-server.yml`): connections arriving on any other interface
  are refused at the listener itself. Other machines browse either
  through an SSH tunnel, or through the local nginx reverse proxy
  (see `docs/install/nginx-review.conf`), which forwards the LAN vhost's
  `/review/` prefix to `127.0.0.1:8090` unchanged and answers 404 for
  every other path on that vhost. The listener itself stays loopback-only.
- The port is operator configuration with a documented default
  (`server.port`, default 8090, overridable with `--server.port=`).
- All UI routes are namespaced under the `n8n.review-ui.base-path`
  prefix (default `/review`), away from the webhook endpoints planned in
  US-04.
- The interactive shell loop is disabled in server mode
  (`spring.shell.interactive.enabled: false`): the listener is the
  foreground.

## Operator configuration (US-12.1/12.2/12.4)

All locations are configuration data (`n8n.review-ui.*` in
`application.yml`), never code:

| Property | Meaning | Default |
|---|---|---|
| `base-path` | Route prefix of the UI | `/review` |
| `store-path` | SQLite review store (review workflow family convention) | `/home/jllopez/n8n-config/wf04/reviews.db` |
| `reports-dir` | Directory holding execution-level reports | `/home/jllopez/n8n-out` |
| `report-glob` | Glob used to locate a run's final report | `*_wf04-report.md` |
| `report-slack` | Clock-skew slack for report attribution | `PT5M` |
| `document-roots` | Path-safety roots; documents outside these are never served | see `application.yml` |

## Workflow menu and run-directory workflows (US-12.5)

Every page carries a left menu listing the browsable workflows. WF-04 is
the store-backed workflow (the flat `n8n.review-ui.*` keys); each entry
under `n8n.review-ui.workflows.<id>` is a **run-directory workflow** —
a workflow with no SQLite store, whose runs are directories under
`runs-dir` (the run id is the directory name) whose final reports are
attributed with the same mtime window as above.

- Routes are workflow-scoped: `/review/<wf>`, `/review/<wf>/run/<runid>`
  (+ `/report/raw`, `/records`), `/review/<wf>/run/<runid>/item/<name>`
  (+ `/file/<path>` for the item's raw files) and `/review/<wf>/pr/<pr>`
  (WF-04 only). The bare `/review` and the legacy `/review/run/...`,
  `/review/pr/...` URLs redirect into the WF-04 namespace.
- Item pages list the files of a run's entry directory (pr-NNNN,
  jira-KEY, …); each file is served raw, confined to the item directory
  by identifier-charset validation and a resolved-path containment
  check. File serving is capped (4 MB per file, 500 files per listing).
- New named error states: `WORKFLOW_NOT_FOUND`, `ITEM_NOT_FOUND`,
  `RUNS_DIR_UNAVAILABLE`.

## Report attribution

Report files are timestamped when the assembler writes them, not by the
run id (the run id is UTC while report names use local time), so a run's
final report is located by **modification time, never by a name
template**: the newest glob match whose mtime falls in
`[last review of the run − slack, last review of the next run)`.

## Read-only and path safety (US-12.4)

- The store is opened strictly read-only (SQLite read-only connection):
  a concurrent review run writing the store never fails a page and the
  UI never mutates data.
- Document paths are resolved to their real path and must fall inside
  one of the configured `document-roots`; anything else — traversal,
  symlinks pointing outside, absolute paths from elsewhere — produces a
  named not-found error, never a file read.
- Identifiers arriving in URLs are validated before use.
- Every failure is a named error state (`REVIEW_STORE_NOT_FOUND`,
  `REVIEW_STORE_UNREADABLE`, `DOCUMENT_NOT_FOUND`, `DOCUMENT_PENDING`,
  `DOCUMENT_UNREADABLE`, `DOCUMENT_OUTSIDE_ROOTS`, `INVALID_IDENTIFIER`,
  `PR_NOT_FOUND`, `RUN_NOT_FOUND`, `WORKFLOW_NOT_FOUND`, `ITEM_NOT_FOUND`,
  `RUNS_DIR_UNAVAILABLE`, `UNEXPECTED_ERROR`) attributed to the
  requested entry — never an empty page, never a raw stack trace.
