# Vendored scripts for the developer portal

The portal `docs/dev/index.html` loads no CDN. The generator copies these files to `docs/dev/vendor/`.
Downloaded once from npm (2026-12-03); update by downloading newer builds and replacing the files.

| File | Package | Version | Source in the package | License |
|---|---|---|---|---|
| `d3.min.js` | `d3` | 7.9.2 | `dist/d3.min.js` | ISC, [LICENSE-d3.txt](LICENSE-d3.txt) |
| `markmap-view.js` | `markmap-view` | 0.18.13 | `dist/browser/index.js` | MIT, [LICENSE-markmap.txt](LICENSE-markmap.txt) |
| `mermaid.min.js` | `mermaid` | 11.17.2 | `dist/mermaid.min.js` | MIT, [LICENSE-mermaid.txt](LICENSE-mermaid.txt) |

`markmap-lib` (Markdown → tree) is deliberately not used: its browser bundle loads plugin assets from
jsDelivr/unpkg at run time. The generator builds the mind-map tree itself (`MindMap.kt`) and hands it to
`markmap-view` directly; `documentation/generated/mindmap.md` stays a regular markmap file for other viewers.
