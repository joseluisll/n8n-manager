package io.github.joseluisll.n8nmanager.review.web;

/**
 * Server-side HTML rendering for the review UI — no client-side
 * framework, no template engine: pages are assembled here, every
 * dynamic value passes through {@link #esc}, and the theme is a single
 * inline stylesheet plus a few lines of vanilla JS (live filter box).
 */
public final class ReviewHtml {

    private ReviewHtml() {
    }

    public static String esc(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /** Colored status pill; palette keyed on the value's content. */
    public static String chip(String raw, String palette) {
        String v = raw == null ? "" : raw.trim().toLowerCase();
        String tone;
        if (palette.equals("verdict")) {
            if (v.contains("approve")) {
                tone = "tone-green";
            } else if (v.contains("changes") || v.contains("reject") || v.contains("fail")) {
                tone = "tone-red";
            } else if (v.contains("block")) {
                tone = "tone-slate";
            } else {
                tone = "tone-blue";
            }
        } else if (v.contains("verif") && v.contains("verified")) {
            tone = "tone-green";
        } else if (v.contains("skip") || v.contains("pending")) {
            tone = "tone-amber";
        } else {
            tone = "tone-slate";
        }
        return "<span class=\"chip " + tone + "\">" + esc(raw == null || raw.isBlank() ? "—" : raw) + "</span>";
    }

    public static String page(String title, String body) {
        return "<!DOCTYPE html>\n<html lang=\"en\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
                + "<title>" + esc(title) + "</title>"
                + "<style>" + THEME + "</style></head><body>" + body + "</body></html>";
    }

    /** Top navigation bar shared by every page. */
    public static String topbar(String subtitle) {
        return "<header class=\"topbar\"><div class=\"brand\">"
                + "<span class=\"logo\">&#9679;</span>"
                + "<a class=\"home\" href=\"/review\">Review Console</a>"
                + "<span class=\"sub\">" + esc(subtitle) + "</span></div></header>";
    }

    /** The left workflow menu (US-12.5); one entry per browsable workflow. */
    public static String sidebar(java.util.List<io.github.joseluisll.n8nmanager.review.app.WorkflowCatalog.Workflow> workflows,
            String activeId, String basePath) {
        StringBuilder sb = new StringBuilder("<nav class=\"side\"><div class=\"title\">Workflows</div>");
        for (var wf : workflows) {
            String href = basePath + "/" + esc(wf.id());
            String cls = wf.id().equals(activeId) ? " class=\"active\"" : "";
            String kind = wf.storeBacked() ? "store" : "runs";
            sb.append("<a href=\"").append(href).append("\"").append(cls).append(">")
                    .append(esc(wf.label()))
                    .append("<span class=\"kind\">").append(kind).append("</span></a>");
        }
        return sb.append("</nav>").toString();
    }

    /** Standard page frame: topbar, left menu, main content. */
    public static String frame(String subtitle,
            java.util.List<io.github.joseluisll.n8nmanager.review.app.WorkflowCatalog.Workflow> workflows,
            String activeId, String basePath, String mainHtml) {
        return topbar(subtitle)
                + "<div class=\"layout\">"
                + sidebar(workflows, activeId, basePath)
                + "<main>" + mainHtml + "</main>"
                + "</div>";
    }

    /** Live filter box: vanilla JS, filters table rows as you type. */
    public static String toolbar() {
        return "<div class=\"toolbar\">"
                + "<input id=\"filter\" type=\"search\" placeholder=\"filter by PR, verdict, run&hellip;\" autocomplete=\"off\">"
                + "<span id=\"count\" class=\"count\"></span></div>";
    }

    public static final String FILTER_SCRIPT = "<script>"
            + "var f=document.getElementById('filter');"
            + "if(f){var rows=document.querySelectorAll('tbody tr');"
            + "var count=document.getElementById('count');"
            + "function upd(){var q=f.value.toLowerCase(),n=0;"
            + "rows.forEach(function(r){var hit=r.textContent.toLowerCase().indexOf(q)>=0;"
            + "r.style.display=hit?'':'none';if(hit)n++;});"
            + "if(count)count.textContent=n+' / '+rows.length+' reviews';}"
            + "f.addEventListener('input',upd);upd();}"
            + "</script>";

    private static final String THEME = """
            :root{--bg:#0b1220;--card:#121b30;--card2:#0f1729;--line:#22304f;--text:#e6ecf8;
            --muted:#8fa1bf;--accent:#6366f1;--accent2:#a855f7;--green:#34d399;--red:#fb7185;
            --amber:#fbbf24;--blue:#60a5fa;--slate:#94a3b8}
            *{box-sizing:border-box}
            body{margin:0;background:radial-gradient(1200px 500px at 80% -10%,#1e1b4b 0%,var(--bg) 55%);
            color:var(--text);font-family:system-ui,-apple-system,'Segoe UI',Roboto,sans-serif;min-height:100vh}
            a{color:var(--blue);text-decoration:none}
            a:hover{text-decoration:underline}
            .topbar{position:sticky;top:0;z-index:5;background:linear-gradient(100deg,#4338ca,#7c3aed 55%,#c026d3);
            padding:.8rem 1.4rem;box-shadow:0 4px 18px rgba(99,102,241,.35)}
            .brand{display:flex;align-items:center;gap:.6rem;font-weight:700;font-size:1.05rem}
            .brand .logo{color:#fde047;text-shadow:0 0 12px #fde047}
            .brand .home{color:#fff}
            .brand .sub{color:#e0d7ff;font-weight:400;font-size:.85rem;margin-left:.4rem}
            main{max-width:1000px;margin:0;padding:1.4rem 1.6rem;flex:1;min-width:0}
            .layout{display:flex;align-items:stretch}
            .side{width:230px;flex-shrink:0;padding:1.1rem .7rem;border-right:1px solid var(--line);
            background:rgba(13,21,38,.6)}
            .side .title{color:var(--muted);text-transform:uppercase;font-size:.68rem;letter-spacing:.1em;
            margin:0 .7rem .6rem}
            .side a{display:block;padding:.5rem .7rem;border-radius:8px;color:var(--muted);font-size:.92rem;
            margin-bottom:.25rem;border-left:3px solid transparent;transition:background .12s,color .12s}
            .side a:hover{background:#16203a;color:#fff;text-decoration:none}
            .side a.active{background:linear-gradient(90deg,rgba(99,102,241,.28),rgba(168,85,247,.08));
            color:#fff;border-left-color:var(--accent2)}
            .side .kind{display:block;font-size:.68rem;color:var(--muted);margin-top:.1rem}
            h1{font-size:1.5rem;margin:.2rem 0 1rem;background:linear-gradient(90deg,#a5b4fc,#f0abfc);
            -webkit-background-clip:text;background-clip:text;color:transparent}
            h2{font-size:1.05rem;margin:0;color:#c7d2fe}
            .toolbar{display:flex;gap:.8rem;align-items:center;margin:0 0 1.1rem}
            #filter{flex:1;max-width:420px;background:var(--card2);border:1px solid var(--line);color:var(--text);
            border-radius:10px;padding:.55rem .9rem;font-size:.92rem;outline:none;transition:border-color .15s,box-shadow .15s}
            #filter:focus{border-color:var(--accent);box-shadow:0 0 0 3px rgba(99,102,241,.25)}
            .count{color:var(--muted);font-size:.85rem}
            .run{background:var(--card);border:1px solid var(--line);border-left:4px solid var(--accent);
            border-radius:14px;padding:1rem 1.2rem;margin:0 0 1.2rem;transition:transform .12s,border-color .12s,box-shadow .12s}
            .run:hover{transform:translateY(-2px);border-left-color:var(--accent2);box-shadow:0 8px 24px rgba(0,0,0,.45)}
            .runhead{display:flex;align-items:center;gap:.8rem;flex-wrap:wrap;margin:0 0 .6rem}
            .runid{font-family:ui-monospace,Menlo,monospace;font-size:1rem;color:#c4b5fd}
            .meta{color:var(--muted);font-size:.82rem}
            table{width:100%;border-collapse:collapse;font-size:.92rem}
            th{text-align:left;color:var(--muted);text-transform:uppercase;font-size:.7rem;letter-spacing:.08em;
            padding:.45rem .6rem;border-bottom:1px solid var(--line)}
            td{padding:.55rem .6rem;border-bottom:1px solid rgba(34,48,79,.6)}
            tbody tr{transition:background .1s}
            tbody tr:hover{background:#182233}
            .mono{font-family:ui-monospace,Menlo,monospace;font-size:.85rem;color:#93c5fd}
            .chip{display:inline-block;padding:.14rem .66rem;border-radius:999px;font-size:.76rem;font-weight:600;
            border:1px solid transparent;white-space:nowrap}
            .tone-green{background:rgba(52,211,153,.12);color:var(--green);border-color:rgba(52,211,153,.35)}
            .tone-red{background:rgba(251,113,133,.12);color:var(--red);border-color:rgba(251,113,133,.35)}
            .tone-amber{background:rgba(251,191,36,.12);color:var(--amber);border-color:rgba(251,191,36,.35)}
            .tone-blue{background:rgba(96,165,250,.12);color:var(--blue);border-color:rgba(96,165,250,.35)}
            .tone-slate{background:rgba(148,163,184,.12);color:var(--slate);border-color:rgba(148,163,184,.35)}
            .dot{display:inline-block;width:.5rem;height:.5rem;border-radius:50%;background:var(--amber);
            margin-right:.4rem;animation:pulse 1.4s ease-in-out infinite}
            @keyframes pulse{0%,100%{opacity:.25}50%{opacity:1}}
            .missing{color:var(--red);font-weight:600}
            .ok{color:var(--green)}
            .report-body{background:var(--card2);border:1px solid var(--line);border-radius:12px;padding:1rem 1.3rem;margin-top:.6rem}
            .report-body h1{font-size:1.25rem;color:#e0e7ff;-webkit-background-clip:initial;background-clip:initial}
            .report-body h2,.report-body h3{color:#c7d2fe}
            .report-body a{color:var(--blue)}
            .report-body code{background:#1c2740;border-radius:4px;padding:.1rem .35rem;font-size:.85em}
            .report-body pre{background:#0d1526;border:1px solid var(--line);border-radius:8px;padding:.8rem;overflow-x:auto}
            .report-body table{font-size:.85rem}
            .crumbs{margin:0 0 1rem;color:var(--muted);font-size:.88rem}
            .muted{color:var(--muted)}
            """;
}
