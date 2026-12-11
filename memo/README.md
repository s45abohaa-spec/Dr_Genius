# Dr. Genius – Lecture-to-PDF memos

Tools: WeasyPrint, qpdf, PyMuPDF, python-pptx, poppler-utils, Noto fonts.

```
pip install weasyprint pymupdf python-pptx
apt-get install qpdf poppler-utils fonts-noto-core
python3 build.py --title "Title" [--subtitle "..."] --out out.pdf ch1.html [ch2.html ...]
```

Chapter files are HTML fragments starting with one `<h1>`. Building blocks:
`<h2>` (orange) / `<h2 class="green">` / `<h2 class="purple">`,
`<div class="box explain|key|note">` (add `long` to allow breaks between paragraphs),
`<span class="lead">` / `<span class="k">` for orange bold terms,
`<div class="mcq"><p class="q">…</p><ol><li>…</li></ol></div>`,
`<figure class="slide"><img src="…"></figure>`. See `example/`.
