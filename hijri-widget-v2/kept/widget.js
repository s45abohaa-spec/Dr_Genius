// Hijri and Gregorian dates side by side (Cairo time), the next prayer with a live countdown,
// the five prayer times (Egyptian General Authority of Survey: Fajr 19.5°, Isha 17.5°, Asr Shafi'i),
// and the days left to Ramadan by Umm al-Qura (to Eid during Ramadan).
const ZONE = "Africa/Cairo", CAIRO = { lat: 30.04, lng: 31.24, city: "القاهرة" };
const FAJR = 19.5, ISHA = 17.5;
const DAY = 86400000;
const FULL = { maxWidth: "infinity", maxHeight: "infinity" };
const P = (light, dark) => ({ light, dark });
// Colors matched to the person's wallpaper: deep night navy, warm cream ink, amber glow
const GROUND = P("#262A3D", "#1D2030"), INK = P("#F5EADB", "#F5EADB"), GRAY = P("#F5EADBB8", "#F5EADBB3");
const COPPER = P("#F2A65A", "#F0A04B"), TRACK = P("#F5EADB2E", "#F5EADB2E"), LINE = P("#F5EADB3D", "#F5EADB3D");
const MONTHS = ["محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"];
const NAMES = ["الفجر", "الظهر", "العصر", "المغرب", "العشاء"];

const dayAt = (year, month, day) => Date.UTC(year, month - 1, day) / DAY;
const FORMATS = new Map(), formatOf = (locale, options) => { const key = locale + JSON.stringify(options); if (!FORMATS.has(key)) FORMATS.set(key, new Intl.DateTimeFormat(locale, options)); return FORMATS.get(key); };
const dayOf = (when, zone) => {
  const date = new Date(when), p = {};
  if (isNaN(date)) return NaN;
  for (const { type, value } of formatOf("en-US", { timeZone: zone, year: "numeric", month: "numeric", day: "numeric" }).formatToParts(date)) p[type] = +value;
  return dayAt(p.year, p.month, p.day);
};
// ms offset of Cairo from UTC at a moment, and the moment a Cairo day starts
const offsetAt = ms => { const p = {}; for (const { type, value } of formatOf("en-US", { timeZone: ZONE, hourCycle: "h23", year: "numeric", month: "numeric", day: "numeric", hour: "numeric", minute: "numeric" }).formatToParts(new Date(ms))) p[type] = +value; return Date.UTC(p.year, p.month - 1, p.day, p.hour % 24, p.minute) - Math.floor(ms / 60000) * 60000; };
const startOf = day => day * DAY - offsetAt(day * DAY - 2 * 3600000);

const AR = new Intl.NumberFormat("ar-EG", { useGrouping: false }), num = n => AR.format(n);
// Hijri (Umm al-Qura) of a calendar day
let HFMT = null;
const hfmt = () => { if (!HFMT) { HFMT = formatOf("en-u-ca-islamic-umalqura-nu-latn", { year: "numeric", month: "numeric", day: "numeric", timeZone: "UTC" }); if (HFMT.resolvedOptions().calendar !== "islamic-umalqura") HFMT = formatOf("en-u-ca-islamic-civil-nu-latn", { year: "numeric", month: "numeric", day: "numeric", timeZone: "UTC" }); } return HFMT; };
const HCACHE = new Map();
const hij = day => { if (!HCACHE.has(day)) { const p = {}; for (const { type, value } of hfmt().formatToParts(new Date(day * DAY + DAY / 2))) p[type] = parseInt(value, 10); HCACHE.set(day, { y: p.year || p.relatedYear, m: p.month, d: p.day }); } return HCACHE.get(day); };
const findFirst = (est, month) => { for (let i = 0; i <= 8; i++) for (const k of [est + i, est - i]) { const h = hij(k); if (h.m === month && h.d === 1) return k; } return est; };
const nextStart = (today, month) => { const h = hij(today); let ahead = (month - h.m + 12) % 12; if (ahead === 0 && h.d > 1) ahead = 12; return ahead === 0 ? today : findFirst(today - (h.d - 1) + Math.round(ahead * 29.53), month); };
const prevStart = (today, month) => { const h = hij(today), back = (h.m - month + 12) % 12; return findFirst(today - (h.d - 1) - Math.round(back * 29.53), month); };
const occasion = (today, month, d) => { const h = hij(today); return h.m === month && h.d <= d ? today + d - h.d : nextStart(today, month) + d - 1; };
const daysWord = n => (n === 1 ? "يوم" : n === 2 ? "يومين" : n <= 10 ? num(n) + " أيام" : num(n) + " يوم");

// Prayer times (after praytimes.org), in ms
const rad = x => x * Math.PI / 180, deg = x => x * 180 / Math.PI, fixh = h => ((h % 24) + 24) % 24;
const sun = jd => {
  const D = jd - 2451545, g = rad(357.529 + 0.98560028 * D), q = 280.459 + 0.98564736 * D, L = rad(q + 1.915 * Math.sin(g) + 0.02 * Math.sin(2 * g)), e = rad(23.439 - 0.00000036 * D);
  const ra = deg(Math.atan2(Math.cos(e) * Math.sin(L), Math.cos(L))) / 15;
  return { decl: Math.asin(Math.sin(e) * Math.sin(L)), eqt: q / 15 - fixh(ra) };
};
const prayers = (day, loc) => {
  const jd = day + 2440587.5 - loc.lng / 360, lat = rad(loc.lat);
  const noon = t => fixh(12 - sun(jd + t / 24).eqt);
  const angle = (a, t, ccw) => { const s = sun(jd + t / 24), c = (-Math.sin(rad(a)) - Math.sin(s.decl) * Math.sin(lat)) / (Math.cos(s.decl) * Math.cos(lat)); const T = deg(Math.acos(Math.max(-1, Math.min(1, c)))) / 15; return noon(t) + (ccw ? -T : T); };
  const asr = t => { const s = sun(jd + t / 24); return angle(-deg(Math.atan(1 / (1 + Math.tan(Math.abs(lat - s.decl))))), t, false); };
  let h = [angle(FAJR, 5, true), noon(12), asr(13), angle(0.833, 18, false), angle(ISHA, 18, false)];
  h = [angle(FAJR, h[0], true), noon(h[1]), asr(h[2]), angle(0.833, h[3], false), angle(ISHA, h[4], false)];
  return h.map((x, i) => ({ name: NAMES[i], at: day * DAY + Math.round((x - loc.lng / 15) * 60) * 60000 }));
};

function facts(ctx) {
  const now = ctx.now, today = dayOf(now, ZONE), loc = ctx.state.loc || CAIRO, h = hij(today), g = new Date(today * DAY);
  const list = [...prayers(today, loc), ...prayers(today + 1, loc)], ni = list.findIndex(p => p.at > now), next = list[ni];
  const shown = ni >= 5 ? list.slice(5) : list.slice(0, 5);
  const cycle = h.hour12 ?? (ctx.units?.hours === 24 ? "h23" : "h12");
  const time = ms => formatOf("ar-EG", { hour: "numeric", minute: "2-digit", hourCycle: cycle, timeZone: ZONE }).formatToParts(new Date(ms)).filter(p => p.type !== "dayPeriod").map(p => p.value).join("").trim();
  const ram = h.m === 9, target = ram ? nextStart(today, 10) : nextStart(today, 9), start = ram ? prevStart(today, 9) : prevStart(today, 10), left = target - today;
  const what = ram ? "العيد" : "رمضان", eid = h.m === 10 && h.d === 1;
  const occ = [["رمضان", 9, 1], ["عيد الفطر", 10, 1], ["وقفة عرفات", 12, 9], ["عيد الأضحى", 12, 10], ["رأس السنة الهجرية", 1, 1], ["المولد النبوي", 3, 12]]
    .map(([name, m, d]) => ({ name, day: occasion(today, m, d) })).filter(o => o.day > today).sort((a, b) => a.day - b.day);
  return {
    weekday: formatOf("ar-EG", { weekday: "long", timeZone: "UTC" }).format(g),
    gDay: num(g.getUTCDate()), gMonth: formatOf("ar-EG", { month: "long", timeZone: "UTC" }).format(g), gYear: num(g.getUTCFullYear()),
    hDay: num(h.d), hMonth: MONTHS[h.m - 1], hYear: num(h.y), next, shown, time, city: loc.city || "موقعك",
    share: Math.max(0, Math.min(1, (today - start) / Math.max(1, target - start))),
    long: eid ? "عيد فطر مبارك" : left === 1 ? "باقي يوم على " + what : left === 2 ? "باقي يومين على " + what : "باقي " + daysWord(left) + " على " + what,
    short: eid ? "عيد فطر مبارك" : what + " بعد " + daysWord(left), left,
    occ: occ.map(o => ({ ...o, date: formatOf("ar-EG", { day: "numeric", month: "long", timeZone: "UTC" }).format(new Date(o.day * DAY)), left: daysWord(o.day - today) })),
  };
}

// Drawing
const t = (s, font, weight, o = {}) => Text(String(s), { font, weight, color: INK, lineLimit: 1, ...o });
const starD = (R, r, rot = 0) => { const d = []; for (let i = 0; i < 16; i++) { const a = rot + i * Math.PI / 8, k = i % 2 ? r : R; d.push([i ? "L" : "M", 0.5 + k * Math.cos(a), 0.5 + k * Math.sin(a)]); } d.push(["Z"]); return d; };
const star = size => Path({ d: starD(0.5, 0.38, -Math.PI / 2), stroke: COPPER, lineWidth: 1.6, width: size, height: size });
const rosetteD = () => {
  const d = [["M", 0.98, 0.5], ["A", 0.5, 0.5, 0.48, 0, 360], ...starD(0.46, 0.35), ...starD(0.3, 0.23, Math.PI / 8), ["M", 0.62, 0.5], ["A", 0.5, 0.5, 0.12, 0, 360]];
  for (let i = 0; i < 8; i++) { const a = i * Math.PI / 4, b = (i + 3) * Math.PI / 4; d.push(["M", 0.5 + 0.46 * Math.cos(a), 0.5 + 0.46 * Math.sin(a)], ["L", 0.5 + 0.46 * Math.cos(b), 0.5 + 0.46 * Math.sin(b)]); }
  return d;
};
const rosette = (W, H) => { const S = Math.round(Math.min(W, H) * 0.8); return ZStack({ align: "topLeading", ...FULL, frameAlign: "topLeading" }, ZStack({ width: S, height: S, opacity: 0.09, offset: { x: -Math.round(S * 0.3), y: Math.round(H - S * 0.7) } }, Path({ d: rosetteD(), stroke: INK, lineWidth: 1, width: S, height: S }))); };
const dayLine = (f, size = 17) => HStack({ spacing: 6 }, t(f.weekday, size, "semibold"), star(size - 1));
const countdown = (f, size = 17) => HStack({ spacing: 6 }, Text({ date: f.next.at, style: "timer", fixedSize: true, font: size, weight: "semibold", color: COPPER, monospacedDigit: true }), t(f.next.name + " بعد", size, "regular", { color: GRAY }));
const dates = (f, big = 48) => HStack({ spacing: 0, maxWidth: "infinity" },
  VStack({ spacing: 4, maxWidth: "infinity" }, t(f.hDay, big, "bold", { color: COPPER, accentable: true }), t(f.hMonth + " " + f.hYear + " هـ", 15, "regular", { color: COPPER })),
  Rectangle({ fill: LINE, width: 1, height: big + 20 }),
  VStack({ spacing: 4, maxWidth: "infinity" }, t(f.gDay, big, "bold", { accentable: true }), t(f.gMonth + " " + f.gYear + " م", 15, "regular", { color: GRAY })));
const band = (f, w, label = f.long) => VStack({ align: "trailing", spacing: 6, maxWidth: "infinity" },
  ZStack({ align: "trailing", clip: "capsule", width: w, height: 8 }, Rectangle({ fill: TRACK }), Rectangle({ fill: COPPER, width: Math.max(8, Math.round(f.share * w)) })),
  t(label, 15, "regular", { color: GRAY }));
const row = (f, p, h) => { const on = p === f.next; return HStack({ spacing: 10, height: h, maxWidth: "infinity" },
  t(f.time(p.at), 15, on ? "bold" : "regular", { color: on ? COPPER : INK, monospacedDigit: true }), Spacer(),
  t(p.name, 15, on ? "bold" : "regular", { color: on ? COPPER : INK }),
  Capsule({ fill: COPPER, width: 3, height: 16, hidden: !on })); };
const cell = (f, p) => { const on = p === f.next; return VStack({ spacing: 6, maxWidth: "infinity" },
  t(p.name, 15, on ? "bold" : "regular", { color: on ? COPPER : GRAY }),
  t(f.time(p.at), 15, on ? "bold" : "regular", { color: on ? COPPER : INK, monospacedDigit: true })); };
const occRow = (o, h) => HStack({ spacing: 10, height: h, maxWidth: "infinity" }, t(o.left, 15, "semibold", { width: 90, frameAlign: "leading" }), t(o.name, 15, "semibold", { maxWidth: "infinity", frameAlign: "trailing" }));
const heading = s => t(s, 17, "semibold", { maxWidth: "infinity", frameAlign: "trailing", height: 22 });

widget = {
  layout: 2,
  initialState: { loc: null },
  refreshMinutes: 360,
  async load(ctx) {
    try {
      const p = await location.current({ maxAge: 3600, place: true });
      ctx.state.loc = { lat: Math.round(p.latitude * 100) / 100, lng: Math.round(p.longitude * 100) / 100, city: p.place?.city ?? null };
    } catch (e) { if (ctx.state.loc) ctx.state.loc = null; else throw e; }
  },
  timeline(ctx) {
    const today = dayOf(ctx.now, ZONE), loc = ctx.state.loc || CAIRO;
    const at = [...prayers(today, loc), ...prayers(today + 1, loc), ...prayers(today + 2, loc)].map(p => p.at).concat([1, 2, 3].map(i => startOf(today + i)));
    return at.filter(a => a > ctx.now).sort((a, b) => a - b).map(a => ({ at: a + 1000, state: {} }));
  },
  render(ctx) {
    const f = facts(ctx), W = ctx.width, H = ctx.height, fam = ctx.family, cw = W - 40;
    const root = { containerBackground: { linear: [GROUND, GROUND] }, tint: COPPER, color: INK, lineGap: 3, fullBleed: true, padding: 0, align: "topLeading", ...FULL };
    const page = (...kids) => ZStack(root, rosette(W, H), VStack({ spacing: 0, padding: 20, ...FULL }, kids));
    if (fam === "small") return page(VStack({ align: "trailing", spacing: 0, ...FULL },
      dayLine(f, 15),
      t(f.gDay + " " + f.gMonth, 17, "bold", { padding: { top: 6 }, minScale: 0.8, accentable: true }),
      t(f.hDay + " " + f.hMonth, 17, "bold", { color: COPPER, minScale: 0.8, padding: { top: 6 } }),
      Spacer({ minLength: 4 }),
      HStack({ spacing: 6 }, Text({ date: f.next.at, style: "timer", fixedSize: true, font: 13, color: GRAY, monospacedDigit: true }), t(f.next.name, 13, "semibold", { color: COPPER })),
      t(f.short, 13, "regular", { color: GRAY, padding: { top: 4 }, minScale: 0.85 })));
    const top = HStack({ height: 22, maxWidth: "infinity" }, countdown(f), Spacer(), dayLine(f));
    if (fam === "medium") return page(top,
      HStack({ spacing: 0, height: 32, padding: { top: 6 }, maxWidth: "infinity" },
        t(f.hDay + " " + f.hMonth + " " + f.hYear, 17, "bold", { color: COPPER, maxWidth: "infinity", minScale: 0.8, padding: { horizontal: 10 } }),
        Rectangle({ fill: LINE, width: 1, height: 22 }),
        t(f.gDay + " " + f.gMonth + " " + f.gYear, 17, "bold", { maxWidth: "infinity", minScale: 0.8, accentable: true, padding: { horizontal: 10 } })),
      HStack({ spacing: 0, padding: { top: 4 }, maxWidth: "infinity" }, [...f.shown].reverse().map(p => cell(f, p))),
      Spacer({ minLength: 0 }),
      HStack({ spacing: 10, maxWidth: "infinity" },
        ZStack({ align: "trailing", clip: "capsule", width: cw - 190, height: 6 }, Rectangle({ fill: TRACK }), Rectangle({ fill: COPPER, width: Math.max(6, Math.round(f.share * (cw - 190))) })),
        t(f.long, 13, "regular", { color: GRAY, maxWidth: "infinity", frameAlign: "trailing", minScale: 0.85 })));
    const head = VStack({ spacing: 12, maxWidth: "infinity" }, top, dates(f), band(f, cw));
    if (fam === "extraWide") {
      const half = (cw - 32) / 2;
      return page(HStack({ spacing: 32, align: "top", ...FULL },
        VStack({ spacing: 0, width: half, maxHeight: "infinity" },
          heading("مواعيد الصلاة · " + f.city),
          [...f.shown].map(p => row(f, p, (H - 40 - 22) / 5))),
        VStack({ spacing: 12, width: half, maxHeight: "infinity" },
          HStack({ height: 22, maxWidth: "infinity" }, countdown(f), Spacer(), dayLine(f)), dates(f), band(f, half),
          VStack({ spacing: 0, maxWidth: "infinity" }, f.occ.slice(0, 2).map(o => occRow(o, 32))))));
    }
    if (fam === "large") { const rh = (H - 40 - 170) / 5; return page(head, Spacer({ minLength: 12 }), VStack({ spacing: 0 }, f.shown.map(p => row(f, p, rh)))); }
    const rh = (H - 40 - 170 - 16 - 22 - 8 - 4 * 32) / 5;
    return page(head, Spacer({ minLength: 12 }), VStack({ spacing: 0 }, f.shown.map(p => row(f, p, rh))),
      Spacer({ minLength: 16 }), heading("مناسبات قادمة · " + f.city), Spacer({ minLength: 8 }),
      VStack({ spacing: 0 }, f.occ.slice(0, 4).map(o => occRow(o, 32))));
  },
  extraWide: ctx => widget.render(ctx),
  lockScreen: {
    circular: ctx => { const f = facts(ctx); return VStack({ spacing: 0 }, Text(f.next.name, { font: 13, lineLimit: 1, minScale: 0.6 }), Text(f.time(f.next.at), { font: 17, weight: "semibold", lineLimit: 1, minScale: 0.6 })); },
    rectangular: ctx => { const f = facts(ctx); return VStack({ align: "leading", spacing: 0, maxWidth: "infinity", frameAlign: "leading" },
      Text(f.weekday + " " + f.hDay + " " + f.hMonth, { font: 15, weight: "semibold", lineLimit: 1, minScale: 0.6 }),
      Text(f.next.name + " " + f.time(f.next.at), { font: 15, lineLimit: 1, minScale: 0.6 }),
      Text(f.short, { font: 15, lineLimit: 1, minScale: 0.6, color: "secondary" })); },
    inline: ctx => { const f = facts(ctx); return Text(f.hDay + " " + f.hMonth + " " + f.hYear + " هـ"); },
  },
};
