// Public-facing homepage + Open Graph share cards (phrase 51 items 4 & 5).
//
// These are HTTP `onRequest` handlers (not auth'd callables) so social
// crawlers (WhatsApp, Facebook, Telegram, Twitter), search engines and
// anonymous visitors can read them. All Firestore reads go through the
// admin SDK, which bypasses the security rules — so we never loosen the
// rules for public Firestore reads.
//
// Two responsibilities, both on the same Cloud Function `homepage`:
//
//   1. Public Homepage + Search System
//      GET /?q=banking       -> SSR marketing homepage with a promo-banner
//                               carousel + searchable batch/test catalogue.
//      GET /home.json        -> same content as JSON (for a lightweight
//                               SPA/static client if one is later added).
//
//   2. Open Graph Share Preview Cards
//      GET /s/batch/{batchId}   -> rich share card for a batch
//      GET /s/test/{testId}     -> rich share card for a test
//      These return server-rendered HTML whose <meta property="og:*"> +
//      twitter tags make WhatsApp / FB / Telegram show a preview when the
//      link is shared. The same page works in a normal browser as a small
//      "view on web / open in app" landing.
//
// The function is host-agnostic: it builds absolute canonical/og:image URLs
// from the incoming request's Host header, so it works both at the default
// Cloud Functions URL and behind a Firebase Hosting rewrite on a custom
// domain (recommended — see firebase.json hosting.rewrites).

const { db } = require("../bootstrap");

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------

function esc(value) {
    return String(value == null ? "" : value)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
}

/** Absolute base URL (scheme + host) for the incoming request. */
function origin(req) {
    const proto = req.get("x-forwarded-proto") || req.protocol || "https";
    const host = req.get("x-forwarded-host") || req.get("host") || "quizx.studypur.com";
    return `${proto}://${host}`;
}

/** Only banners the owner marked active AND whose schedule covers now. */
async function getLiveBanners(limit) {
    const snap = await db
        .collection("homepage_banners")
        .where("isActive", "==", true)
        .orderBy("sortOrder", "asc")
        .limit(limit || 20)
        .get();
    const now = Date.now();
    const rows = [];
    snap.forEach((doc) => {
        const b = doc.data() || {};
        const starts = b.startsAt || 0;
        const ends = b.endsAt || 0;
        if ((starts === 0 || starts <= now) && (ends === 0 || ends >= now)) {
            rows.push(b);
        }
    });
    return rows;
}

async function getFeaturedBatches(limit) {
    const snap = await db
        .collection("batches")
        .orderBy("purchaseCount", "desc")
        .limit(limit || 6)
        .get();
    const rows = [];
    snap.forEach((d) => rows.push({ id: d.id, ...d.data() }));
    return rows;
}

async function getPopularTests(limit) {
    const snap = await db
        .collection("tests")
        .orderBy("attemptCount", "desc")
        .limit(limit || 6)
        .get();
    const rows = [];
    snap.forEach((d) => rows.push({ id: d.id, ...d.data() }));
    return rows;
}

/**
 * Case-insensitive prefix search over the lower-cased catalogue fields the
 * creator tool already stores on every doc (title_lowercase,
 * examName_lowercase, state_lowercase). Firestore range prefix match, so no
 * Algolia/Typesense infra needed for a modest catalogue.
 */
async function searchCatalog(q, limit) {
    const term = String(q || "").trim().toLowerCase();
    if (!term) return { batches: [], tests: [] };

    const result = { batches: [], tests: [] };
    const cap = limit || 20;

    // Title matches take priority; exam matches fill the rest.
    const batchSnap = await db
        .collection("batches")
        .where("title_lowercase", ">=", term)
        .where("title_lowercase", "<=", term + "\uf8ff")
        .limit(cap)
        .get();
    batchSnap.forEach((d) => result.batches.push({ id: d.id, ...d.data() }));

    const testSnap = await db
        .collection("tests")
        .where("title_lowercase", ">=", term)
        .where("title_lowercase", "<=", term + "\uf8ff")
        .limit(cap)
        .get();
    testSnap.forEach((d) => result.tests.push({ id: d.id, ...d.data() }));

    // If title matches are thin, also surface exam-name hits (deduped).
    if (result.batches.length < cap) {
        const byExam = await db
            .collection("batches")
            .where("examName_lowercase", ">=", term)
            .where("examName_lowercase", "<=", term + "\uf8ff")
            .limit(cap - result.batches.length)
            .get();
        const seen = new Set(result.batches.map((b) => b.id));
        byExam.forEach((d) => {
            if (!seen.has(d.id)) {
                seen.add(d.id);
                result.batches.push({ id: d.id, ...d.data() });
            }
        });
    }
    return result;
}

function priceLabel(batch) {
    const p = batch && batch.price;
    return typeof p === "number" ? `₹${p}` : (batch && batch.discountedPrice != null ? `₹${batch.discountedPrice}` : "");
}

// ---------------------------------------------------------------------------
// HTML
// ---------------------------------------------------------------------------

const PAGE_CSS = `
:root{color-scheme:light}
*{box-sizing:border-box}
body{margin:0;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,Helvetica,Arial,sans-serif;color:#1a1a2e;background:#f6f7fb}
a{text-decoration:none;color:inherit}
.wrap{max-width:1100px;margin:0 auto;padding:0 16px}
header.top{background:linear-gradient(90deg,#6a1fb5,#9d2fc0);color:#fff;padding:14px 0}
.top .bar{display:flex;align-items:center;justify-content:space-between;gap:16px}
.brand{font-weight:800;font-size:22px;letter-spacing:.3px}
form.search{display:flex;gap:8px;flex:1;max-width:560px}
form.search input{flex:1;border:none;border-radius:999px;padding:11px 18px;font-size:15px}
form.search button{border:none;border-radius:999px;padding:11px 22px;background:#ffc400;color:#1a1a2e;font-weight:700;cursor:pointer}
.hero{background:linear-gradient(120deg,#6a1fb5,#9d2fc0);color:#fff;text-align:center;padding:40px 16px 60px}
.hero h1{margin:0 0 8px;font-size:30px}
.hero p{margin:0 auto 18px;max-width:640px;opacity:.92}
.slider{position:relative;height:190px;overflow:hidden;border-radius:16px;box-shadow:0 10px 30px rgba(0,0,0,.15)}
.slider .slide{position:absolute;inset:0;opacity:0;transition:opacity .6s;background-position:center;background-size:cover}
.slider .slide.active{opacity:1}
.slider .slide .cap{position:absolute;left:0;right:0;bottom:0;padding:26px 18px 14px;background:linear-gradient(transparent,rgba(0,0,0,.72));color:#fff}
.section{margin:26px 0}
h2.sec{font-size:20px;margin:0 0 14px}
.cards{display:grid;grid-template-columns:repeat(auto-fill,minmax(250px,1fr));gap:14px}
.card{background:#fff;border-radius:14px;overflow:hidden;box-shadow:0 2px 8px rgba(0,0,0,.06)}
.card img{width:100%;height:130px;object-fit:cover;background:#eee}
.card .ph{width:100%;height:130px;background:linear-gradient(120deg,#c9b3e8,#e6d7f6)}
.card .bd{padding:12px 14px}
.card .tt{font-weight:700;margin-bottom:4px;line-height:1.25}
.card .ex{color:#6b7280;font-size:13px;margin-bottom:6px}
.card .pr{color:#9d2fc0;font-weight:800}
.meta{color:#6b7280;font-size:13px;margin-top:4px}
.empty{padding:26px;background:#fff;border-radius:12px;color:#6b7280;text-align:center}
footer{background:#1a1a2e;color:#c9c9d6;padding:26px 0;margin-top:40px;font-size:14px}
.fresh{color:#fff;font-size:12px;margin:6px 0 0}
`;

function shell({ title, description, imageUrl, canonicalUrl, ogType, bodyHtml, origin }) {
    const desc = esc(description || "QuizX — India's mock-test & exam prep platform.");
    const ogTitle = esc(title || "QuizX");
    const ogUrl = esc(canonicalUrl || origin);
    const ogTypeMeta = ogType || "website";
    // Only emit og:image when we actually have one — a 404 image reference
    // is worse than none for crawlers.
    const imgMeta = imageUrl
        ? `<meta property="og:image" content="${esc(imageUrl)}">
<meta name="twitter:card" content="summary_large_image">
<meta name="twitter:image" content="${esc(imageUrl)}">`
        : `<meta name="twitter:card" content="summary">`;
    return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${ogTitle}</title>
<meta name="description" content="${desc}">
<meta property="og:type" content="${ogTypeMeta}">
<meta property="og:title" content="${ogTitle}">
<meta property="og:description" content="${desc}">
${imgMeta}
<meta property="og:url" content="${ogUrl}">
<meta property="og:site_name" content="QuizX">
<meta name="twitter:title" content="${ogTitle}">
<meta name="twitter:description" content="${desc}">
<link rel="canonical" href="${ogUrl}">
<style>${PAGE_CSS}</style>
</head>
<body>${bodyHtml}</body>
</html>`;
}

function headerHtml(activeQuery, baseOrigin) {
    const q = activeQuery ? esc(activeQuery) : "";
    const brandLink = `${baseOrigin}/`;
    return `
<header class="top">
  <div class="wrap bar">
    <a class="brand" href="${brandLink}">QuizX</a>
    <form class="search" action="${baseOrigin}/" method="get">
      <input name="q" placeholder="Search exams, tests, batches…" value="${q}" autocomplete="off">
      <button type="submit">Search</button>
    </form>
  </div>
</header>`;
}

function sliderHtml(banners, baseOrigin) {
    if (!banners || banners.length === 0) return "";
    const slides = banners
        .map((b, i) => {
            const title = esc(b.title || "");
            const sub = esc(b.subtitle || "");
            const cap = title || sub
                ? `<div class="cap"><h3>${title}</h3>${sub ? `<p>${sub}</p>` : ""}</div>`
                : "";
            const href = bannerHref(b, baseOrigin);
            return `<a class="slide${i === 0 ? " active" : ""}" href="${href}" style="background-image:url('${esc(b.imageUrl)}')">${cap}</a>`;
        })
        .join("");
    return `
<div class="slider">${slides}</div>
<script>
(function(){
  var s=document.querySelectorAll('.slider .slide');
  if(s.length<2)return;
  var i=0;
  setInterval(function(){
    s[i].classList.remove('active');
    i=(i+1)%s.length;
    s[i].classList.add('active');
  },3500);
})();
</script>`;
}

function bannerHref(b, baseOrigin) {
    switch (b.linkType) {
        case "BATCH":
            return `${baseOrigin}/s/batch/${encodeURIComponent(b.linkValue || "")}`;
        case "TEST":
            return `${baseOrigin}/s/test/${encodeURIComponent(b.linkValue || "")}`;
        case "URL":
            return b.linkValue || baseOrigin;
        default:
            return `${baseOrigin}/?q=${encodeURIComponent(b.title || "")}`;
    }
}

function cardImage(url, alt) {
    if (url) return `<img loading="lazy" src="${esc(url)}" alt="${esc(alt)}">`;
    return `<div class="ph"></div>`;
}

function resourceCards(batches, tests) {
    const parts = [];
    const batchCards = (batches || [])
        .map(
            (b) => `
  <a class="card" href="${esc(`/s/batch/${encodeURIComponent(b.id)}`)}">
    ${cardImage(b.thumbnailUrl, b.title || b.id)}
    <div class="bd">
      <div class="tt">${esc(b.title || b.id)}</div>
      <div class="ex">${esc(b.examName || "Exam prep")}</div>
      <div class="pr">${esc(priceLabel(b))}</div>
    </div>
  </a>`
        )
        .join("");
    const testCards = (tests || [])
        .map(
            (t) => `
  <a class="card" href="${esc(`/s/test/${encodeURIComponent(t.id)}`)}">
    ${cardImage("", t.title || t.id)}
    <div class="bd">
      <div class="tt">${esc(t.title || t.id)}</div>
      <div class="ex">${esc(t.examName || "Mock test")}</div>
      <div class="meta">${esc(t.totalQuestions || 0)} questions · ${esc(t.duration || 0)} min</div>
    </div>
  </a>`
        )
        .join("");
    if (batchCards) {
        parts.push(`<h2 class="sec">Batches</h2><div class="cards">${batchCards}</div>`);
    }
    if (testCards) {
        parts.push(`<h2 class="sec">Tests</h2><div class="cards">${testCards}</div>`);
    }
    return parts.join("");
}

function emptyHtml() {
    return `<div class="empty">No results found. Try a different search term.</div>`;
}

function shareCardBody(resource, type, baseOrigin, backHref) {
    const thumb = resource.thumbnailUrl || "";
    const title = resource.title || (type === "batch" ? "Quiz Batch" : "Mock Test");
    const desc = resource.description || "Learn on QuizX.";
    return `
<div class="wrap" style="max-width:640px;margin:40px auto">
  ${thumb ? `<img src="${esc(thumb)}" alt="" style="width:100%;border-radius:16px;height:260px;object-fit:cover">` : ""}
  <h1 style="margin:20px 0 6px;font-size:26px">${esc(title)}</h1>
  <p style="color:#6b7280;line-height:1.5">${esc(desc)}</p>
  ${type === "batch" ? `<p style="font-size:20px;font-weight:800;color:#9d2fc0">${esc(priceLabel(resource))}</p>` : ""}
  ${type === "test" ? `<p class="meta">${esc(resource.totalQuestions || 0)} questions · ${esc(resource.duration || 0)} min</p>` : ""}
  <p style="margin-top:22px"><a href="${esc(backHref)}" style="display:inline-block;background:#9d2fc0;color:#fff;padding:12px 22px;border-radius:999px;font-weight:700">Back to QuizX home</a></p>
  <p style="color:#9ca3af;font-size:13px">Open the QuizX app for the full experience.</p>
</div>`;
}

// ---------------------------------------------------------------------------
// Request routing
// ---------------------------------------------------------------------------

async function homepage(req, res) {
    const base = origin(req);
    let pathname = "/";
    try {
        const u = new URL(req.url || "/", base);
        pathname = u.pathname;
        const params = u.searchParams;
        const q = params.get("q") || "";
        const isJson = params.get("format") === "json";

        const share = pathname.match(/^\/s\/(batch|test)\/([^/]+)\/?$/);
        if (share) {
            const type = share[1];
            const id = decodeURIComponent(share[2]);
            return await renderShareCard(req, res, base, type, id, isJson);
        }

        const banners = await getLiveBanners(12);
        let batches = [];
        let tests = [];
        if (q.trim()) {
            const found = await searchCatalog(q, 20);
            batches = found.batches;
            tests = found.tests;
        } else {
            batches = await getFeaturedBatches(6);
            tests = await getPopularTests(6);
        }

        if (isJson) {
            res.set("Cache-Control", "public, max-age=300");
            res.status(200).json({ banners, batches, tests, query: q });
            return;
        }

        const secTitle = q.trim()
            ? `Results for “${esc(q)}”`
            : "Trending batches & tests";
        const cards = resourceCards(batches, tests);
        const body = `
${headerHtml(q, base)}
<main>
  <div class="hero"><div class="wrap">
    <h1>Prepare smarter for your next exam</h1>
    <p>Mock tests, video lessons and live quizzes for SSC, Banking, Railway, UPSC and more.</p>
  </div></div>
  <div class="wrap">
    <div class="section">${sliderHtml(banners, base)}</div>
    <div class="section"><h2 class="sec">${secTitle}</h2>${cards || emptyHtml()}</div>
  </div>
</main>
<footer><div class="wrap">© ${new Date().getFullYear()} QuizX · ${esc(base)}</div></footer>`;

        res.set("Cache-Control", "public, max-age=120");
        res.status(200).send(
            shell({
                title: q ? `Search: ${q} | QuizX` : "QuizX — Exam Prep",
                description: q
                    ? `Results for ${q} on QuizX.`
                    : "Mock tests, video lessons and live quizzes for SSC, Banking, Railway, UPSC and more.",
                imageUrl: banners[0] ? banners[0].imageUrl : "",
                canonicalUrl: `${base}/`,
                bodyHtml: body,
                origin: base
            })
        );
    } catch (err) {
        // Never leak stack traces / internals to public callers.
        res.set("Cache-Control", "no-store");
        res.status(500).send(
            shell({
                title: "Something went wrong | QuizX",
                bodyHtml: `<div class="wrap" style="margin:60px auto;text-align:center"><h1>We hit a snag</h1><p>Please try again shortly.</p><p><a href="${esc(base)}/">Back to home</a></p></div>`,
                canonicalUrl: base,
                origin: base
            })
        );
    }
}

async function renderShareCard(req, res, base, type, id, isJson) {
    let doc = null;
    if (type === "batch") {
        const snap = await db.collection("batches").doc(id).get();
        if (snap.exists) doc = { ...snap.data(), id: snap.id };
    } else {
        const snap = await db.collection("tests").doc(id).get();
        if (snap.exists) doc = { ...snap.data(), id: snap.id };
    }

    if (!doc) {
        res.status(404).send(
            shell({
                title: "Not found | QuizX",
                description: "This link is no longer available.",
                canonicalUrl: base,
                bodyHtml: `<div class="wrap" style="margin:60px auto;text-align:center"><h1>Link not found</h1><p>This item may have been removed.</p><p><a href="${esc(base)}/">Back to home</a></p></div>`,
                origin: base
            })
        );
        return;
    }

    const canonical = `${base}/s/${type}/${encodeURIComponent(id)}`;
    const image = doc.thumbnailUrl || "";
    const title = doc.title || (type === "batch" ? "Quiz Batch" : "Mock Test");
    const description =
        doc.description ||
        (type === "batch" ? "Enroll and start practising on QuizX." : "Attempt this mock test on QuizX.");

    if (isJson) {
        res.status(200).json({ type, id, resource: doc, canonical, image });
        return;
    }

    const backHref = `${base}/`;
    const body = `${headerHtml("", base)}<main>${shareCardBody(doc, type, base, backHref)}</main>`;
    res.set("Cache-Control", "public, max-age=300");
    res.status(200).send(
        shell({
            title,
            description,
            imageUrl: image,
            canonicalUrl: canonical,
            ogType: type === "batch" ? "product" : "article",
            bodyHtml: body,
            origin: base
        })
    );
}

module.exports = { homepage };
