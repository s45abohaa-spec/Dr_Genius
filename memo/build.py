#!/usr/bin/env python3
"""Dr. Genius memo builder.

usage: build.py --title "Title" [--subtitle "..."] --out out.pdf chapter1.html [chapter2.html ...]

Each chapter file is an HTML fragment that starts with one <h1>.
More than one chapter -> a table of contents is added after the cover.
Paths inside fragments (images) are resolved relative to the fragment's folder.
"""
import argparse, html, os, re, subprocess, sys, tempfile
from weasyprint import HTML

HERE = os.path.dirname(os.path.abspath(__file__))
TPL = os.path.join(HERE, "template")


def add_ids(frag, n, heads):
    k = 0
    def rep(m):
        nonlocal k
        tag, attrs, text = m.group(1), m.group(2), m.group(3)
        k += 1
        hid = f"c{n}-{k}"
        heads.append((tag, hid, re.sub(r"<[^>]+>", "", text).strip()))
        return f'<{tag}{attrs} id="{hid}">{text}</{tag}>'
    return re.sub(r"<(h1|h2)([^>]*)>(.*?)</\1>", rep, frag, flags=re.S)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--title", required=True)
    ap.add_argument("--subtitle", default="")
    ap.add_argument("--out", required=True)
    ap.add_argument("chapters", nargs="+")
    a = ap.parse_args()

    heads, bodies = [], []
    for i, path in enumerate(a.chapters, 1):
        frag = open(path, encoding="utf-8").read()
        base = os.path.dirname(os.path.abspath(path))
        # absolutise relative src
        frag = re.sub(r'src="(?!/|https?:|data:)([^"]+)"',
                      lambda m: f'src="file://{os.path.join(base, m.group(1))}"', frag)
        bodies.append(add_ids(frag, i, heads))

    body = "\n".join(bodies)
    sub = f'<div class="sub">{html.escape(a.subtitle)}</div>' if a.subtitle else ""
    css = f'<link rel="stylesheet" href="file://{TPL}/style.css">'
    head = f'<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><title>{html.escape(a.title)}</title>{css}</head><body>'

    # 1) body rendered alone -> page numbers start at 1
    def mark_first(m):
        attrs = m.group(1)
        if 'class="' in attrs:
            return "<h1" + attrs.replace('class="', 'class="first ', 1) + ">"
        return f'<h1 class="first"{attrs}>'
    body = re.sub(r"<h1([^>]*)>", mark_first, body, count=1)
    body_doc = HTML(string=head + body + "</body></html>", base_url=TPL + "/").render()
    anchor_page = {}
    for pno, page in enumerate(body_doc.pages, 1):
        for aid in page.anchors:
            anchor_page.setdefault(aid, pno)

    # 2) front matter: cover (+ TOC when several chapters)
    toc = ""
    if len(a.chapters) > 1:
        items = "".join(
            f'<li class="{"l1" if t == "h1" else "l2"}"><span>{html.escape(x)}</span><b class="pg">{anchor_page.get(h, "")}</b></li>'
            for t, h, x in heads if t == "h1")
        toc = f'<section class="toc"><h1 class="first">Contents</h1><ol>{items}</ol></section>'
    front = f"""{head}<section class="cover">
  <div class="brand">Dr. Genius – Dr. Sherif M. Khaled</div>
  <div class="tag">Medical Explanation Notes</div>
  <div class="card"><div class="title">{html.escape(a.title)}</div>{sub}</div>
</section>{toc}</body></html>"""
    front_doc = HTML(string=front, base_url=TPL + "/").render()

    with tempfile.TemporaryDirectory() as td:
        f1, f2, raw = (os.path.join(td, n) for n in ("front.pdf", "body.pdf", "raw.pdf"))
        front_doc.write_pdf(f1)
        body_doc.write_pdf(f2)
        subprocess.run(["qpdf", "--empty", "--pages", f1, f2, "--", raw], check=True)
        subprocess.run(["qpdf", "--compress-streams=y", "--object-streams=generate",
                        "--recompress-flate", "--compression-level=9", raw, a.out], check=True)
    n = subprocess.run(["qpdf", "--show-npages", a.out], capture_output=True, text=True).stdout.strip()
    print(f"{a.out}: {n} pages")


if __name__ == "__main__":
    sys.exit(main())
