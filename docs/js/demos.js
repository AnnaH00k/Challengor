// "Try it" phones: small DOM versions of Challengor screens, filled with the demo user Mia's data.
const $ = (id) => document.getElementById(id);
const esc = (s) => String(s).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);

const COLORS = { reading: "#A94802", writing: "#C9A227", spanish: "#4F7CAC", stretch: "#8E6BB0", outdoors: "#5E8C3A", tracking: "#6b7a5a" };
const TICK = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12l5 5 9-10"/></svg>';
const today = new Date();
const dayName = today.toLocaleDateString("en-GB", { weekday: "long", day: "numeric", month: "long" });

function fmtMin(min) {
    const h = Math.floor(min / 60), m = Math.round(min % 60);
    return h ? `${h} h ${String(m).padStart(2, "0")} min` : `${m} min`;
}
const clock = (d) => d.toTimeString().slice(0, 5);
const chip = (name, color) => `<span class="c"><i style="background:${color}"></i>${esc(name)}</span>`;

/* ---------- Today ---------- */
const TODAY_TASKS = [
    { t: "Read your book", c: "365 days of reading", k: "reading", target: 10, done: true },
    { t: "I went outside", c: "Outdoorsy", k: "outdoors", done: true },
    { t: "Stretch for 10 minutes", c: "Morning stretch", k: "stretch" },
    { t: "Write", c: "100 days of writing", k: "writing", target: 20 },
    { t: "Language app lesson", c: "Spanish in 30 days", k: "spanish", target: 15 },
    { t: "Learn: ordering food", c: "Spanish in 30 days", k: "spanish" },
];
const STREAK = 41;

function initToday(reduced) {
    const list = $("today-tasks"), screen = $("today-screen");
    let tasks;
    const sub = screen.querySelector(".vsub");
    sub.textContent = `${dayName} · 2 freezes left`;

    function render() {
        list.innerHTML = tasks.map((x, i) => `<li><button class="vtask" type="button" data-i="${i}" aria-pressed="${x.done}">
            <span class="box">${TICK}</span>
            <span><span class="t">${esc(x.t)}</span>${chip(x.c, COLORS[x.k])}</span>
            ${x.target ? `<span class="amt">${x.done ? x.target : 0} / ${x.target} min</span>` : ""}
        </button></li>`).join("");
        update(false);
    }
    function update(celebrate) {
        const done = tasks.filter((x) => x.done).length, all = done === tasks.length;
        $("today-ring").style.strokeDashoffset = String(113.1 * (1 - done / tasks.length));
        $("today-count").textContent = `${done} of ${tasks.length} done`;
        const streak = $("today-streak");
        const before = streak.textContent;
        streak.textContent = String(all ? STREAK + 1 : STREAK);
        if (before !== streak.textContent && !reduced) {
            streak.parentElement.classList.remove("bump");
            void streak.parentElement.offsetWidth;
            streak.parentElement.classList.add("bump");
        }
        $("today-msg").textContent = all ? `Day complete! Your streak is now ${STREAK + 1} days.` : "";
        if (all && celebrate && !reduced) confetti(screen);
    }
    list.addEventListener("click", (e) => {
        const b = e.target.closest(".vtask");
        if (!b) return;
        const x = tasks[+b.dataset.i];
        x.done = !x.done;
        b.setAttribute("aria-pressed", String(x.done));
        const amt = b.querySelector(".amt");
        if (amt) amt.textContent = `${x.done ? x.target : 0} / ${x.target} min`;
        update(true);
    });
    const reset = () => { tasks = TODAY_TASKS.map((x) => ({ ...x, done: !!x.done })); render(); };
    document.querySelector('[data-reset="today"]').addEventListener("click", reset);
    reset();
}

function confetti(host) {
    const box = document.createElement("div");
    box.className = "confetti";
    const colors = ["#C5CDB6", "#A94802", "#e8ecdf", "#C9A227", "#5E8C3A"];
    for (let i = 0; i < 46; i++) {
        const p = document.createElement("i");
        p.style.left = `${Math.random() * 100}%`;
        p.style.background = colors[i % colors.length];
        p.style.setProperty("--dx", `${(Math.random() - 0.5) * 120}px`);
        p.style.setProperty("--r", `${Math.random() * 720 - 360}deg`);
        p.style.animationDelay = `${Math.random() * 0.4}s`;
        box.appendChild(p);
    }
    host.appendChild(box);
    setTimeout(() => box.remove(), 2400);
}

/* ---------- Tracker ---------- */
const TRACK_OPTIONS = [
    { t: "Write", c: "100 days of writing", k: "writing" },
    { t: "Language app lesson", c: "Spanish in 30 days", k: "spanish" },
    { t: "Tax return", c: "Tracking only", k: "tracking" },
    { t: "Budget planning", c: "Tracking only", k: "tracking" },
    { t: "Guitar practice", c: "Tracking only", k: "tracking" },
];

function initTracker() {
    const sel = $("trk-task"), btn = $("trk-btn"), time = $("trk-time"), entries = $("trk-entries");
    sel.innerHTML = TRACK_OPTIONS.map((o, i) => `<option value="${i}">${esc(o.t)} · ${esc(o.c)}</option>`).join("");
    let week = 128, todayMin = 12, started = 0, timer = 0;
    const first = new Date(today); first.setHours(7, 10, 0, 0);
    const last = new Date(first.getTime() + 12 * 60000);
    entries.innerHTML = `<li><strong>Read your book</strong>${chip("365 days of reading", COLORS.reading)}<br><small>${clock(first)} – ${clock(last)} · 12 min</small></li>`;

    // Demo clock: 60x real time.
    const demoMinutes = () => ((Date.now() - started) / 1000);
    function tick() {
        const s = Math.floor(demoMinutes() * 60);
        time.textContent = [s / 3600, (s / 60) % 60, s % 60].map((v) => String(Math.floor(v)).padStart(2, "0")).join(":");
    }
    btn.addEventListener("click", () => {
        if (!started) {
            started = Date.now();
            btn.textContent = "Stop";
            btn.setAttribute("aria-label", "Stop the timer");
            sel.disabled = true;
            tick();
            timer = setInterval(tick, 200);
            return;
        }
        clearInterval(timer);
        const min = Math.max(1, Math.round(demoMinutes()));
        const o = TRACK_OPTIONS[+sel.value];
        const start = new Date(), end = new Date(start.getTime() + min * 60000);
        const bill = $("trk-bill").checked ? '<span class="bill">Billable</span>' : "";
        entries.insertAdjacentHTML("afterbegin",
            `<li class="new"><strong>${esc(o.t)}${bill}</strong>${chip(o.c, COLORS[o.k])}<br><small>${clock(start)} – ${clock(end)} · ${fmtMin(min)}</small></li>`);
        week += min; todayMin += min;
        $("trk-week").textContent = fmtMin(week);
        $("trk-total").textContent = `Total ${fmtMin(todayMin)}`;
        started = 0;
        time.textContent = "00:00:00";
        btn.textContent = "Start";
        btn.removeAttribute("aria-label");
        sel.disabled = false;
    });
}

/* ---------- Create ---------- */
function initCreate() {
    const title = $("cr-title"), preview = $("cr-preview");
    const state = { type: "plan", timing: "relative" };
    const month = today.toLocaleDateString("en-GB", { month: "long" });
    const lastDay = new Date(today.getFullYear(), today.getMonth() + 1, 0).getDate();
    const TYPES = { daily: "Daily repeat", plan: "Day plan", track: "Time tracking only" };
    const TIMING = {
        relative: "30 days, starts when you join",
        fixed: `1 – ${lastDay} ${month}`,
        ongoing: "Ongoing, no end date",
    };
    const TASKS = {
        daily: ["Language app lesson · 15 min, every day", "Review flashcards · Mon, Wed, Fri"],
        plan: ["Day 1 · Learn: greetings", "Day 2 · Learn: numbers", "Day 3 · Learn: ordering food", "Day 7 · Review the week, out loud"],
        track: ["No checklist, just start the timer", "Optional: billable, with an hourly rate"],
    };
    function render() {
        preview.innerHTML = `<h4></h4><p class="meta">${TYPES[state.type]} · ${TIMING[state.timing]}</p>
            <ul>${TASKS[state.type].map((t) => `<li>${esc(t)}</li>`).join("")}</ul>`;
        preview.querySelector("h4").textContent = title.value.trim() || "Untitled challenge";
    }
    for (const key of ["type", "timing"]) {
        const group = $(`cr-${key}`);
        group.addEventListener("click", (e) => {
            const b = e.target.closest("button");
            if (!b) return;
            state[key] = b.dataset.v;
            group.querySelectorAll("button").forEach((x) => x.setAttribute("aria-pressed", String(x === b)));
            render();
        });
    }
    title.addEventListener("input", render);
    render();
}

/* ---------- Clockify import ---------- */
const CSV = `Project,Description,Billable,Start Date,Duration (h)
Client website,Landing page,Yes,03/11/2026,3.50
Client website,Fix contact form,Yes,04/11/2026,2.25
Tax return,Collect receipts,No,05/11/2026,1.50
Client website,Review call,Yes,06/11/2026,1.00
Guitar practice,Scales,No,07/11/2026,0.75
Tax return,Fill in forms,No,10/11/2026,2.00
Budget planning,December budget,No,12/11/2026,0.50
Guitar practice,New song,No,14/11/2026,1.25`;

function initImport() {
    const btn = $("imp-btn"), out = $("imp-out");
    $("imp-csv").textContent = CSV;
    btn.addEventListener("click", () => {
        const [head, ...rows] = CSV.trim().split("\n").map((l) => l.split(","));
        const col = (name) => head.indexOf(name);
        const projects = new Map();
        for (const r of rows) {
            const p = projects.get(r[col("Project")]) || { hours: 0, entries: 0, billable: false };
            p.hours += parseFloat(r[col("Duration (h)")]);
            p.entries += 1;
            p.billable ||= r[col("Billable")] === "Yes";
            projects.set(r[col("Project")], p);
        }
        let total = 0, i = 0;
        out.innerHTML = [...projects].map(([name, p]) => {
            total += p.hours;
            return `<li style="animation-delay:${i++ * 160}ms"><span class="kind">Tracking-only challenge</span>
                <span class="hrs">${fmtMin(p.hours * 60)}</span><strong>${esc(name)}${p.billable ? '<span class="bill">Billable</span>' : ""}</strong>
                <small>${p.entries} entries</small></li>`;
        }).join("") + `<li class="summary" style="animation-delay:${i * 160}ms">${projects.size} challenges · ${rows.length} entries · ${fmtMin(total * 60)} imported</li>`;
        btn.disabled = true;
        btn.textContent = "Imported";
    });
    document.querySelector('[data-reset="import"]').addEventListener("click", () => {
        out.innerHTML = "";
        btn.disabled = false;
        btn.textContent = "Import sample CSV";
    });
}

/* ---------- Share card ---------- */
function initShare() {
    const card = $("share-card");
    const state = { fmt: "story", what: "journey" };
    const day = 34;
    function render() {
        card.className = `vshare ${state.fmt}`;
        const head = `<div class="brand-row"><img src="img/logo.png" alt="" width="22" height="22">Challengor</div>`;
        if (state.what === "day") {
            card.innerHTML = `${head}<div><span>Day ${day} of 100 · ${esc(dayName)}</span><div class="big">24 min</div><h4>100 days of writing</h4></div>
                <div class="stats"><span><b>Write</b>done</span><span><b>${STREAK}</b>day streak</span></div>`;
        } else {
            const dots = Array.from({ length: 100 }, (_, i) => `<i class="${i < day && i % 11 !== 5 ? "on" : ""}"></i>`).join("");
            card.innerHTML = `${head}<div><span>Mia's journey</span><div class="big">${day} days</div><h4>100 days of writing</h4></div>
                <div class="dots" aria-hidden="true">${dots}</div>
                <div class="stats"><span><b>11 h 40 min</b>written</span><span><b>12</b>day streak</span></div>`;
        }
        card.setAttribute("aria-label", `${state.fmt === "story" ? "Story" : "Square"} card of the ${state.what}`);
    }
    card.parentElement.parentElement.querySelectorAll(".vtoggle").forEach((group) => {
        group.addEventListener("click", (e) => {
            const b = e.target.closest("button");
            if (!b) return;
            const key = b.dataset.fmt ? "fmt" : "what";
            state[key] = b.dataset[key];
            group.querySelectorAll("button").forEach((x) => x.setAttribute("aria-pressed", String(x === b)));
            render();
        });
    });
    render();
}

export function initDemos({ reducedMotion }) {
    initToday(reducedMotion);
    initTracker();
    initCreate();
    initImport();
    initShare();
}
