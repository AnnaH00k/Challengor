// Feed post helpers (load at the end of <body>):
// - [data-zoom="src,x,y,w,h,scale"]: shows a cut-out of a real screenshot (pixels of the 1080x2160 file).
// - [data-box="x,y,w,h"] inside a .phone: places a ring on a real element (screenshot pixels).
// - [data-to="id"] on a callout or note: draws a wire from it to the element with that id.
(function () {
  const NS = "http://www.w3.org/2000/svg";
  function zooms() {
    document.querySelectorAll("[data-zoom]").forEach((el) => {
      const [src, x, y, w, h, k] = el.dataset.zoom.split(",").map((v, i) => (i ? Number(v) : v));
      Object.assign(el.style, {
        backgroundImage: `url("${src}")`, backgroundSize: `${1080 * k}px auto`,
        backgroundPosition: `${-x * k}px ${-y * k}px`, width: `${w * k}px`, height: `${h * k}px`,
      });
    });
  }
  function rings() {
    document.querySelectorAll(".phone").forEach((ph) => {
      const pw = ph.offsetWidth, pad = pw * 0.028, s = (pw - 2 * pad) / 1080;
      ph.querySelectorAll("[data-box]").forEach((el) => {
        const [x, y, w, h] = el.dataset.box.split(",").map(Number);
        Object.assign(el.style, { left: `${pad + x * s}px`, top: `${pad + y * s}px`, width: `${w * s}px`, height: `${h * s}px` });
      });
    });
  }
  function wires() {
    document.querySelectorAll("section.slide").forEach((slide) => {
      const items = slide.querySelectorAll("[data-to]");
      if (!items.length) return;
      const sr = slide.getBoundingClientRect();
      const svg = document.createElementNS(NS, "svg");
      svg.setAttribute("class", "wires");
      svg.setAttribute("width", sr.width);
      svg.setAttribute("height", sr.height);
      const r = (el) => { const b = el.getBoundingClientRect(); return { l: b.left - sr.left, t: b.top - sr.top, r: b.right - sr.left, b: b.bottom - sr.top }; };
      const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
      items.forEach((c) => {
        const target = slide.querySelector("#" + c.dataset.to);
        if (!target) return;
        const a = r(c), b = r(target);
        const acx = (a.l + a.r) / 2, acy = (a.t + a.b) / 2, bcx = (b.l + b.r) / 2, bcy = (b.t + b.b) / 2;
        let x1, y1, x2, y2;
        const gapX = Math.max(b.l - a.r, a.l - b.r), gapY = Math.max(b.t - a.b, a.t - b.b);
        if (gapX >= gapY) {
          x1 = bcx > acx ? a.r : a.l; y1 = clamp(bcy, a.t + 20, a.b - 20);
          x2 = bcx > acx ? b.l - 10 : b.r + 10; y2 = clamp(y1, b.t + 6, b.b - 6);
        } else {
          y1 = bcy > acy ? a.b : a.t; x1 = clamp(bcx, a.l + 20, a.r - 20);
          y2 = bcy > acy ? b.t - 10 : b.b + 10; x2 = clamp(x1, b.l + 6, b.r - 6);
        }
        const line = document.createElementNS(NS, "line");
        Object.entries({ x1, y1, x2, y2, stroke: "#F0B66B", "stroke-width": 5, "stroke-linecap": "round" }).forEach(([k, v]) => line.setAttribute(k, v));
        const dot = document.createElementNS(NS, "circle");
        Object.entries({ cx: x2, cy: y2, r: 10, fill: "#F0B66B" }).forEach(([k, v]) => dot.setAttribute(k, v));
        svg.append(line, dot);
      });
      slide.appendChild(svg);
    });
  }
  zooms(); rings(); wires();
})();
