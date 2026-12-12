#!/usr/bin/env python3
"""Build a Dr. Genius "Final Revision Notes" book.

usage: python3 books/tools/build.py books/<name>
The folder needs book.json, content.html and its images.
"""
import html, json, os, re, subprocess, sys
from pypdf import PdfReader, PdfWriter
from reportlab.pdfgen import canvas
from reportlab.lib.units import mm
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "assets")
FONT_DIR = "/usr/share/fonts/truetype/ms"
pdfmetrics.registerFont(TTFont("Verdana", os.path.join(FONT_DIR, "Verdana.TTF")))
pdfmetrics.registerFont(TTFont("Verdana-Bold", os.path.join(FONT_DIR, "Verdanab.TTF")))

NAVY, RED, GRAY = "#1f3a6e", "#b5233f", "#8a8784"
A4 = (210 * mm, 297 * mm)

ICONS = {
    "thermo": '<svg viewBox="0 0 24 24"><path d="M14 14.8V5a2 2 0 1 0-4 0v9.8a4 4 0 1 0 4 0z"/><path d="M12 9v8"/><circle cx="12" cy="17.5" r="1.3"/></svg>',
    "heart": '<svg viewBox="0 0 24 24"><path d="M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.3a4.3 4.3 0 0 1 7.5 2.5C19.5 15.4 12 20 12 20z"/><path d="M4.5 12.5h4l1.5-3 2.5 6 1.5-3h5.5"/></svg>',
    "drip": '<svg viewBox="0 0 24 24"><rect x="8" y="2.5" width="8" height="10" rx="1.5"/><path d="M8 7h8M12 12.5v3M12 15.5c0 3 2 4 4 4h3"/><path d="M12 15.5l-1.2 2a1.4 1.4 0 0 0 2.4 0z"/></svg>',
    "brain": '<svg viewBox="0 0 24 24"><path d="M9 4a3 3 0 0 0-3 3 3 3 0 0 0-2 5 3 3 0 0 0 2 5 3 3 0 0 0 6 1V5a3 3 0 0 0-3-1z"/><path d="M15 4a3 3 0 0 1 3 3 3 3 0 0 1 2 5 3 3 0 0 1-2 5 3 3 0 0 1-6 1"/></svg>',
    "steth": '<svg viewBox="0 0 24 24"><path d="M6 3v6a4 4 0 0 0 8 0V3"/><path d="M10 13v2a5 5 0 0 0 10 0v-2"/><circle cx="20" cy="11" r="2"/></svg>',
    "pill": '<svg viewBox="0 0 24 24"><rect x="3" y="8.5" width="18" height="7" rx="3.5" transform="rotate(-35 12 12)"/><path d="M9.5 8.5l5 7"/></svg>',
}


def run_render(src, out):
    subprocess.run(["node", os.path.join(HERE, "render.js"), src, out], check=True)


def page_doc(body, book_dir):
    css = os.path.relpath(os.path.join(ASSETS, "book.css"), book_dir)
    return f'<!DOCTYPE html><html><head><meta charset="utf-8"><link rel="stylesheet" href="{css}"></head><body>{body}</body></html>'


def norm(s):
    return re.sub(r"[^a-z0-9]", "", html.unescape(s).lower())


def find_pages(pdf, entries):
    """Page index of each heading, read from the PDF outline Chromium writes."""
    r = PdfReader(pdf)
    marks = []
    def walk(items):
        for it in items:
            if isinstance(it, list):
                walk(it)
            else:
                marks.append((norm(it.title), r.get_destination_page_number(it)))
    walk(r.outline)
    res, k = [], 0
    for e in entries:
        key = norm(e["text"])
        while k < len(marks) and not marks[k][0].startswith(key):
            k += 1
        if k == len(marks):
            raise SystemExit("heading not found in outline: " + e["text"])
        res.append(marks[k][1]); k += 1
    return res


def toc_html(entries, pages, offset):
    out = ['<div class="toc"><h1 class="chapter">Contents</h1>']
    for e, p in zip(entries, pages):
        cls = "ch" if e["level"] == 1 else "it"
        out.append(f'<div class="{cls}"><span class="ttl">{e["text"]}</span><span class="dots"></span><span class="pg">{p + offset}</span></div>')
    out.append("</div>")
    return "".join(out)


def decorate(n_pages, cfg, path):
    c = canvas.Canvas(path, pagesize=A4)
    for i in range(n_pages):
        c.setFillColor("#fbf7f0"); c.rect(0, 0, A4[0], A4[1], stroke=0, fill=1)
        # border
        c.setStrokeColor(RED); c.setLineWidth(2.1)
        c.rect(6.3 * mm, 6.6 * mm, 197.4 * mm, 284.1 * mm)
        # header
        y = 297 * mm - 9.8 * mm
        c.setFillColor(GRAY)
        c.setFont("Verdana-Bold", 7.2); c.drawString(16 * mm, y, cfg["subject"])
        c.setFont("Verdana", 7.2); c.drawCentredString(105 * mm, y, cfg["middle"])
        c.setFont("Verdana-Bold", 7.2); c.drawRightString(194 * mm, y, cfg["brand"])
        # page number
        c.setFillColor(RED); c.setFont("Verdana-Bold", 8.5)
        c.drawCentredString(105 * mm, 7.6 * mm, str(i + 1))
        c.showPage()
    c.save()


def main(book_dir):
    book_dir = os.path.abspath(book_dir)
    cfg = json.load(open(os.path.join(book_dir, "book.json"), encoding="utf-8"))
    build = os.path.join(book_dir, "build"); os.makedirs(build, exist_ok=True)
    parts = cfg.get("parts", ["content.html"])
    content = "\n".join(open(os.path.join(book_dir, f), encoding="utf-8").read() for f in parts)

    # 1. content pages
    src = os.path.join(book_dir, "_content.html")
    open(src, "w", encoding="utf-8").write(page_doc(content, book_dir))
    run_render(src, os.path.join(build, "content.pdf"))

    # 2. contents (TOC)
    entries = []
    for m in re.finditer(r'data-toc(-chapter)?="([^"]+)"', content):
        entries.append({"level": 1 if m.group(1) else 2, "text": m.group(2)})
    pages = find_pages(os.path.join(build, "content.pdf"), entries)
    tsrc = os.path.join(book_dir, "_toc.html")
    toc_pages = 1
    for _ in range(3):  # settle TOC length
        open(tsrc, "w", encoding="utf-8").write(page_doc(toc_html(entries, pages, toc_pages + 1), book_dir))
        run_render(tsrc, os.path.join(build, "toc.pdf"))
        n = len(PdfReader(os.path.join(build, "toc.pdf")).pages)
        if n == toc_pages:
            break
        toc_pages = n

    # 3. cover
    cv = cfg["cover"]
    tpl = open(os.path.join(ASSETS, "cover.html"), encoding="utf-8").read()
    rep = {"__TITLE_PT__": str(cv.get("title_pt", 62)), "__SUB_PT__": str(cv.get("sub_pt", 19)),
           "__TITLE__": cv["title"], "__SUBTITLE__": cv["subtitle"], "__MEDAL__": cv["medal"]}
    for k, (icon, label) in enumerate(cv["icons"], 1):
        rep[f"__ICON{k}__"] = ICONS[icon]; rep[f"__LABEL{k}__"] = label
    for k, v in rep.items():
        tpl = tpl.replace(k, v)
    csrc = os.path.join(ASSETS, "_cover.html")
    open(csrc, "w", encoding="utf-8").write(tpl)
    run_render(csrc, os.path.join(build, "cover.pdf"))

    # 4. merge + decorate
    inner = [*PdfReader(os.path.join(build, "toc.pdf")).pages, *PdfReader(os.path.join(build, "content.pdf")).pages]
    deco = os.path.join(build, "deco.pdf"); decorate(len(inner), cfg, deco)
    deco_pages = PdfReader(deco).pages
    w = PdfWriter()
    w.add_page(PdfReader(os.path.join(build, "cover.pdf")).pages[0])
    for pg, d in zip(inner, deco_pages):
        base = w.add_page(d)
        base.merge_page(pg)
    w.add_metadata({"/Title": cfg["pdf_title"], "/Author": "Dr. Genius"})
    out = os.path.join(book_dir, cfg["output"])
    with open(out, "wb") as f:
        w.write(f)
    for f in (src, tsrc, csrc):
        os.remove(f)
    print(out, len(inner) + 1, "pages")


if __name__ == "__main__":
    main(sys.argv[1])
