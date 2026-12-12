// Public-facing homepage, catalogue search, and Open Graph share cards.
//
// All catalogue reads go through the Admin SDK from this server-side HTTP
// handler. The Firestore rules stay private; public visitors and social
// crawlers never read Firestore directly.

const { published } = require("../discovery_policy");

const DEFAULT_ORIGIN = "https://quizx.studypur.com";
const FALLBACK_SHARE_IMAGE = "/quizx-share-card.png";
const MAX_SEARCH_LENGTH = 100;
const MAX_BANNER_FETCH = 100;

function esc(value) {
    return String(value == null ? "" : value)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/\"/g, "&quot;")
        .replace(/'/g, "&#39;");
}

function header(req, name) {
    if (req && typeof req.get === "function") return req.get(name) || "";
    const headers = (req && req.headers) || {};
    return headers[name.toLowerCase()] || headers[name] || "";
}

function firstHeaderValue(value) {
    return String(value || "").split(",", 1)[0].trim();
}

/**
 * Resolve a canonical origin without copying untrusted text into HTML. A
 * configured origin is useful when a Hosting alias is canonical; otherwise
 * Firebase Hosting's forwarded host is used so preview/custom domains work.
 */
function originFor(req) {
    const configured = process.env.QUIZX_PUBLIC_ORIGIN || process.env.PUBLIC_SITE_URL;
    if (configured) {
        const normalized = normalizeOrigin(configured);
        if (normalized) return normalized;
    }

    const proto = firstHeaderValue(header(req, "x-forwarded-proto") || req.protocol).toLowerCase();
    const scheme = proto === "http" ? "http" : "https";
    const host = firstHeaderValue(header(req, "x-forwarded-host") || header(req, "host"));
    if (!host || /[\s\\/?#@<>\"']/.test(host)) return DEFAULT_ORIGIN;
    const candidate = normalizeOrigin(`${scheme}://${host}`);
    return candidate && isTrustedRequestOrigin(candidate) ? candidate : DEFAULT_ORIGIN;
}

function isTrustedRequestOrigin(value) {
    const hostname = new URL(value).hostname.toLowerCase();
    if (["quizx.studypur.com", "localhost", "127.0.0.1", "[::1]", "::1"].includes(hostname)) {
        return true;
    }
    const projectId = process.env.GCLOUD_PROJECT || process.env.GCP_PROJECT || "";
    if (!projectId) return false;
    return hostname === `${projectId}.web.app` ||
        (hostname.startsWith(`${projectId}--`) && hostname.endsWith(".web.app")) ||
        hostname === `${projectId}.firebaseapp.com` ||
        hostname.endsWith(`-${projectId}.cloudfunctions.net`);
}

function normalizeOrigin(value) {
    try {
        const parsed = new URL(String(value));
        if (
            !["http:", "https:"].includes(parsed.protocol) ||
            parsed.username || parsed.password ||
            (parsed.pathname !== "/" && parsed.pathname !== "") ||
            parsed.search || parsed.hash
        ) return null;
        return `${parsed.protocol}//${parsed.host}`;
    } catch (_) {
        return null;
    }
}

/** Return an absolute HTTPS URL, or null for unsafe / malformed values. */
function safeHttpsUrl(value) {
    if (typeof value !== "string" || !value.trim()) return null;
    try {
        const parsed = new URL(value.trim());
        if (parsed.protocol !== "https:" || !parsed.hostname || parsed.username || parsed.password) return null;
        return parsed.href;
    } catch (_) {
        return null;
    }
}

function text(value, maxLength = 500) {
    return typeof value === "string" ? value.trim().slice(0, maxLength) : "";
}

function finiteNumber(value, fallback = 0) {
    const number = typeof value === "number" ? value : Number(value);
    return Number.isFinite(number) ? number : fallback;
}

function nonNegativeInt(value) {
    return Math.max(0, Math.floor(finiteNumber(value, 0)));
}

function timestampMillis(value) {
    if (value && typeof value.toMillis === "function") return value.toMillis();
    return finiteNumber(value, 0);
}

/** Whitelist the fields that the public site is allowed to expose. */
function publicResource(type, id, data) {
    const row = data || {};
    const resource = {
        id: String(id || ""),
        title: text(row.title, 200) || (type === "batch" ? "Quiz Batch" : "Mock Test"),
        description: text(row.description, 1200),
        examName: text(row.examName, 160),
        state: text(row.state, 100),
        thumbnailUrl: safeHttpsUrl(row.thumbnailUrl) || "",
        isPaid: row.isPaid === true,
        price: Math.max(0, finiteNumber(row.price, 0)),
        discountedPrice: Math.max(0, finiteNumber(row.discountedPrice, 0))
    };
    if (type === "test") {
        resource.totalQuestions = nonNegativeInt(row.totalQuestions);
        resource.duration = nonNegativeInt(row.duration);
    }
    return resource;
}

async function getLiveBanners(db, limit) {
    const desiredCount = Math.max(1, Math.min(100, nonNegativeInt(limit) || 12));
    const snap = await db.collection("homepage_banners")
        .where("isActive", "==", true)
        .orderBy("sortOrder", "asc")
        // Schedule windows are evaluated in memory. Read beyond the display
        // limit so a few future/expired banners at the top don't hide later
        // banners that are live now.
        .limit(MAX_BANNER_FETCH)
        .get();

    const now = Date.now();
    const rows = [];
    snap.forEach((doc) => {
        const data = doc.data() || {};
        const startsAt = timestampMillis(data.startsAt);
        const endsAt = timestampMillis(data.endsAt);
        const imageUrl = safeHttpsUrl(data.imageUrl);
        if (
            data.isActive === true && imageUrl &&
            (!startsAt || startsAt <= now) &&
            (!endsAt || endsAt >= now)
        ) {
            rows.push({
                bannerId: String(data.bannerId || doc.id),
                title: text(data.title, 120),
                subtitle: text(data.subtitle, 240),
                imageUrl,
                linkType: text(data.linkType, 16).toUpperCase(),
                linkValue: text(data.linkValue, 2048),
                sortOrder: finiteNumber(data.sortOrder, 0),
                createdAt: timestampMillis(data.createdAt)
            });
        }
    });
    return rows
        .sort((a, b) => a.sortOrder - b.sortOrder || a.createdAt - b.createdAt || a.bannerId.localeCompare(b.bannerId))
        .slice(0, desiredCount)
        .map(({ createdAt, ...banner }) => banner);
}

function documents(snap) {
    const rows = [];
    snap.forEach((doc) => rows.push({ id: doc.id, data: doc.data() || {} }));
    return rows;
}

async function getFeaturedBatches(db, limit) {
    const snap = await db.collection("batches")
        .orderBy("purchaseCount", "desc")
        .limit(limit || 6)
        .get();
    return documents(snap).filter(({ data }) => published(data)).map(({ id, data }) => publicResource("batch", id, data));
}

// The current model has no confirmed standalone/batch-only discriminator.
// Do not publish test metadata on the public homepage until that is resolved.
async function getPopularTests() { return []; }

async function prefixMatches(db, collection, field, term, limit) {
    const snap = await db.collection(collection)
        .where(field, ">=", term)
        .where(field, "<=", `${term}\uf8ff`)
        .limit(limit)
        .get();
    return documents(snap);
}

async function searchCollection(db, collection, type, term, limit) {
    const byTitle = await prefixMatches(db, collection, "title_lowercase", term, limit);
    const rows = byTitle.slice(0, limit);
    if (rows.length < limit) {
        const byExam = await prefixMatches(db, collection, "examName_lowercase", term, limit);
        const seen = new Set(rows.map((row) => row.id));
        for (const row of byExam) {
            if (!seen.has(row.id)) {
                seen.add(row.id);
                rows.push(row);
                if (rows.length >= limit) break;
            }
        }
    }
    return rows.filter(({ data }) => published(data)).map(({ id, data }) => publicResource(type, id, data));
}

/** Case-insensitive prefix search across title and exam name for both types. */
async function searchCatalog(db, query, limit) {
    const term = String(query || "").trim().toLowerCase().slice(0, MAX_SEARCH_LENGTH);
    if (!term) return { batches: [], tests: [] };
    const cap = Math.max(1, Math.min(50, nonNegativeInt(limit) || 20));
    const [batches, tests] = await Promise.all([
        searchCollection(db, "batches", "batch", term, cap),
        Promise.resolve([])
    ]);
    return { batches, tests };
}

function priceLabel(batch) {
    if (!batch || !batch.isPaid || batch.price <= 0) return "Free";
    const price = batch.discountedPrice > 0 && batch.discountedPrice < batch.price
        ? batch.discountedPrice
        : batch.price;
    return `₹${price}`;
}

const PAGE_CSS = `
:root{color-scheme:light}
*{box-sizing:border-box}
body{margin:0;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,Helvetica,Arial,sans-serif;color:#1a1a2e;background:#f6f7fb}
a{text-decoration:none;color:inherit}
.wrap{max-width:1100px;margin:0 auto;padding:0 16px}
header.top{background:linear-gradient(90deg,#5013a3,#8b35bf);color:#fff;padding:14px 0}
.top .bar{display:flex;align-items:center;justify-content:space-between;gap:16px}
.brand{font-weight:800;font-size:22px;letter-spacing:.3px;white-space:nowrap}
form.search{display:flex;gap:8px;flex:1;max-width:560px}
form.search input{flex:1;min-width:0;border:none;border-radius:999px;padding:11px 18px;font-size:15px}
form.search button{border:none;border-radius:999px;padding:11px 22px;background:#ffc400;color:#1a1a2e;font-weight:700;cursor:pointer}
.hero{background:linear-gradient(120deg,#5013a3,#8b35bf);color:#fff;text-align:center;padding:40px 16px 60px}
.hero h1{margin:0 0 8px;font-size:30px}
.hero p{margin:0 auto;max-width:640px;opacity:.92;line-height:1.5}
.slider{position:relative;height:210px;overflow:hidden;border-radius:16px;box-shadow:0 10px 30px rgba(0,0,0,.15);background:#ddd}
.slider .slide{position:absolute;inset:0;display:block;overflow:hidden;opacity:0;transition:opacity .6s}
.slider .slide.active{opacity:1}
.slider .slide img{width:100%;height:100%;object-fit:cover;display:block}
.slider .slide .cap{position:absolute;left:0;right:0;bottom:0;padding:34px 18px 14px;background:linear-gradient(transparent,rgba(0,0,0,.78));color:#fff}
.slider .slide .cap h3{margin:0 0 4px;font-size:19px}
.slider .slide .cap p{margin:0;font-size:14px}
.section{margin:26px 0}
h2.sec{font-size:20px;margin:0 0 14px}
.cards{display:grid;grid-template-columns:repeat(auto-fill,minmax(250px,1fr));gap:14px}
.card{background:#fff;border-radius:14px;overflow:hidden;box-shadow:0 2px 8px rgba(0,0,0,.06);transition:transform .15s ease,box-shadow .15s ease}
.card:hover{transform:translateY(-2px);box-shadow:0 8px 20px rgba(0,0,0,.1)}
.card img{width:100%;height:150px;object-fit:cover;background:#eee}
.card .ph{width:100%;height:150px;background:linear-gradient(120deg,#c9b3e8,#e6d7f6)}
.card .bd{padding:12px 14px}
.card .tt{font-weight:700;margin-bottom:4px;line-height:1.25}
.card .ex{color:#6b7280;font-size:13px;margin-bottom:6px}
.card .pr{color:#7d25b1;font-weight:800}
.meta{color:#6b7280;font-size:13px;margin-top:4px}
.empty{padding:26px;background:#fff;border-radius:12px;color:#6b7280;text-align:center}
footer{background:#1a1a2e;color:#c9c9d6;padding:26px 0;margin-top:40px;font-size:14px}
@media(max-width:620px){.top .bar{align-items:stretch;flex-direction:column;gap:10px}form.search{max-width:none}.hero{padding:32px 16px 48px}.hero h1{font-size:25px}.slider{height:165px}.cards{grid-template-columns:1fr 1fr;gap:10px}.card img,.card .ph{height:110px}.card .bd{padding:10px}.card .tt{font-size:14px}}
@media(prefers-reduced-motion:reduce){.slider .slide,.card{transition:none}}
`;

function fallbackImage(origin) {
    return `${origin}${FALLBACK_SHARE_IMAGE}`;
}

function shell({ title, description, imageUrl, imageAlt, canonicalUrl, ogType, bodyHtml, origin }) {
    const desc = esc(description || "QuizX — India's mock-test and exam-prep platform.");
    const ogTitle = esc(title || "QuizX");
    const base = normalizeOrigin(origin) || DEFAULT_ORIGIN;
    const ogUrl = esc(canonicalUrl || base);
    const safeImage = safeHttpsUrl(imageUrl) || fallbackImage(base);
    const safeImageAlt = esc(imageAlt || title || "QuizX exam preparation");
    const ogTypeMeta = ["website", "article", "product"].includes(ogType) ? ogType : "website";
    return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${ogTitle}</title>
<meta name="description" content="${desc}">
<meta name="robots" content="index,follow">
<meta property="og:type" content="${ogTypeMeta}">
<meta property="og:title" content="${ogTitle}">
<meta property="og:description" content="${desc}">
<meta property="og:image" content="${esc(safeImage)}">
<meta property="og:image:secure_url" content="${esc(safeImage)}">
<meta property="og:image:alt" content="${safeImageAlt}">
<meta property="og:site_name" content="QuizX">
<meta property="og:locale" content="en_IN">
<meta property="og:url" content="${ogUrl}">
<meta name="twitter:card" content="summary_large_image">
<meta name="twitter:title" content="${ogTitle}">
<meta name="twitter:description" content="${desc}">
<meta name="twitter:image" content="${esc(safeImage)}">
<meta name="twitter:image:alt" content="${safeImageAlt}">
<link rel="canonical" href="${ogUrl}">
<style>${PAGE_CSS}</style>
</head>
<body>${bodyHtml || ""}</body>
</html>`;
}

function headerHtml(activeQuery, baseOrigin) {
    const q = esc(activeQuery || "");
    const brandLink = esc(`${baseOrigin}/`);
    const action = esc(`${baseOrigin}/`);
    return `
<header class="top">
  <div class="wrap bar">
    <a class="brand" href="${brandLink}">QuizX</a>
    <form class="search" action="${action}" method="get">
      <input name="q" maxlength="${MAX_SEARCH_LENGTH}" placeholder="Search exams, tests, batches…" value="${q}" autocomplete="off">
      <button type="submit">Search</button>
    </form>
  </div>
</header>`;
}

function bannerHref(banner, baseOrigin) {
    const value = banner.linkValue || "";
    switch (banner.linkType) {
        case "BATCH":
            return value ? `${baseOrigin}/s/batch/${encodeURIComponent(value)}` : null;
        case "TEST":
            return value ? `${baseOrigin}/s/test/${encodeURIComponent(value)}` : null;
        case "URL":
            return safeHttpsUrl(value);
        case "NONE":
        default:
            return null;
    }
}

function sliderHtml(banners, baseOrigin) {
    if (!banners || banners.length === 0) return "";
    const slides = banners.map((banner, index) => {
        const rawTitle = banner.title || "";
        const title = esc(rawTitle);
        const subtitle = esc(banner.subtitle || "");
        const caption = title || subtitle
            ? `<div class="cap">${title ? `<h3>${title}</h3>` : ""}${subtitle ? `<p>${subtitle}</p>` : ""}</div>`
            : "";
        const image = `<img src="${esc(banner.imageUrl)}" alt="${esc(rawTitle || "QuizX promotion")}" loading="${index === 0 ? "eager" : "lazy"}">`;
        const href = bannerHref(banner, baseOrigin);
        const content = `${image}${caption}`;
        return href
            ? `<a class="slide${index === 0 ? " active" : ""}" href="${esc(href)}">${content}</a>`
            : `<div class="slide${index === 0 ? " active" : ""}">${content}</div>`;
    }).join("");
    return `
<div class="slider" aria-label="Promotions">${slides}</div>
<script>
(function(){
  var slides=document.querySelectorAll('.slider .slide');
  if(slides.length<2)return;
  var index=0;
  window.setInterval(function(){
    slides[index].classList.remove('active');
    index=(index+1)%slides.length;
    slides[index].classList.add('active');
  },3500);
})();
</script>`;
}

function cardImage(url, alt) {
    if (url) return `<img loading="lazy" src="${esc(url)}" alt="${esc(alt)}">`;
    return `<div class="ph" aria-hidden="true"></div>`;
}

function resourceCards(batches, tests) {
    const parts = [];
    const batchCards = (batches || []).map((batch) => `
  <a class="card" href="/s/batch/${encodeURIComponent(batch.id)}">
    ${cardImage(batch.thumbnailUrl, batch.title || batch.id)}
    <div class="bd">
      <div class="tt">${esc(batch.title || batch.id)}</div>
      <div class="ex">${esc(batch.examName || "Exam preparation")}</div>
      <div class="pr">${esc(priceLabel(batch))}</div>
    </div>
  </a>`).join("");
    const testCards = (tests || []).map((test) => `
  <a class="card" href="/s/test/${encodeURIComponent(test.id)}">
    ${cardImage(test.thumbnailUrl, test.title || test.id)}
    <div class="bd">
      <div class="tt">${esc(test.title || test.id)}</div>
      <div class="ex">${esc(test.examName || "Mock test")}</div>
      <div class="meta">${test.totalQuestions} questions · ${test.duration} min</div>
    </div>
  </a>`).join("");
    if (batchCards) parts.push(`<h2 class="sec">Batches</h2><div class="cards">${batchCards}</div>`);
    if (testCards) parts.push(`<h2 class="sec">Tests</h2><div class="cards">${testCards}</div>`);
    return parts.join("");
}

function emptyHtml(isSearch) {
    return `<div class="empty">${isSearch
        ? "No matching content found. Try a different exam, test, or batch name."
        : "New batches and mock tests will appear here soon."}</div>`;
}

function shareCardBody(resource, type, baseOrigin) {
    const title = esc(resource.title || (type === "batch" ? "Quiz Batch" : "Mock Test"));
    const description = esc(resource.description || (type === "batch"
        ? "Enroll and start practising on QuizX."
        : "Attempt this mock test on QuizX."));
    const image = resource.thumbnailUrl
        ? `<img src="${esc(resource.thumbnailUrl)}" alt="${title}" style="width:100%;border-radius:16px;height:260px;object-fit:cover">`
        : "";
    const details = type === "batch"
        ? `<p class="pr">${esc(priceLabel(resource))}</p>`
        : `<p class="meta">${resource.totalQuestions} questions · ${resource.duration} min</p>`;
    const exam = resource.examName ? `<p class="meta">${esc(resource.examName)}</p>` : "";
    return `
<div class="wrap" style="max-width:680px;margin:40px auto">
  ${image}
  <h1 style="margin:20px 0 6px;font-size:26px">${title}</h1>
  ${exam}
  <p style="color:#6b7280;line-height:1.5">${description}</p>
  ${details}
  <p style="margin-top:22px"><a href="${esc(baseOrigin)}/" style="display:inline-block;background:#7d25b1;color:#fff;padding:12px 22px;border-radius:999px;font-weight:700">Explore QuizX</a></p>
</div>`;
}

function setSecurityHeaders(res) {
    res.set("X-Content-Type-Options", "nosniff");
    res.set("Referrer-Policy", "strict-origin-when-cross-origin");
    res.set("X-Frame-Options", "DENY");
}

function notFoundPage(base) {
    return shell({
        title: "Not found | QuizX",
        description: "This link is no longer available.",
        canonicalUrl: `${base}/404.html`,
        bodyHtml: `<main class="wrap" style="margin:60px auto;text-align:center"><h1>Page not found</h1><p>This page may have moved or been removed.</p><p><a href="${esc(base)}/">Back to QuizX home</a></p></main>`,
        origin: base
    });
}

async function renderShareCard(db, res, base, type, id, isJson) {
    if (!id || id.length > 1500 || id.includes("/") || /[\u0000-\u001f]/.test(id)) {
        res.status(404).send(notFoundPage(base));
        return;
    }

    // No public test detail until standalone visibility can be determined.
    if (type !== "batch") {
        res.set("Cache-Control", "no-store");
        res.status(404).send(notFoundPage(base));
        return;
    }
    const collection = "batches";
    const snap = await db.collection(collection).doc(id).get();
    if (!snap.exists || !published(snap.data())) {
        res.set("Cache-Control", "no-store");
        res.status(404).send(notFoundPage(base));
        return;
    }
    const resource = publicResource(type, snap.id, snap.data());
    const canonical = `${base}/s/${type}/${encodeURIComponent(id)}`;
    const image = resource.thumbnailUrl || fallbackImage(base);
    const description = resource.description || (type === "batch"
        ? "Enroll and start practising on QuizX."
        : "Attempt this mock test on QuizX.");

    if (isJson) {
        res.set("Cache-Control", "no-store");
        res.status(200).json({ type, id, resource, canonical, image });
        return;
    }

    const body = `${headerHtml("", base)}<main>${shareCardBody(resource, type, base)}</main>`;
    res.set("Cache-Control", "no-store");
    res.status(200).send(shell({
        title: resource.title,
        description,
        imageUrl: image,
        imageAlt: resource.title,
        canonicalUrl: canonical,
        ogType: type === "batch" ? "product" : "article",
        bodyHtml: body,
        origin: base
    }));
}

function createHomepageHandler(db) {
    if (!db || typeof db.collection !== "function") {
        throw new TypeError("A Firestore-compatible database instance is required.");
    }

    return async function homepage(req, res) {
        const base = originFor(req);
        setSecurityHeaders(res);

        const method = String((req && req.method) || "GET").toUpperCase();
        if (method !== "GET" && method !== "HEAD") {
            res.set("Allow", "GET, HEAD");
            res.status(405).send("Method not allowed");
            return;
        }

        try {
            const url = new URL(req.url || req.originalUrl || "/", base);
            const pathname = url.pathname;
            const q = String(url.searchParams.get("q") || "").trim().slice(0, MAX_SEARCH_LENGTH);
            const isJson = url.searchParams.get("format") === "json" || pathname === "/home.json";
            const share = pathname.match(/^\/s\/(batch|test)\/([^/]+)\/?$/);
            if (share) {
                const id = decodeURIComponent(share[2]);
                await renderShareCard(db, res, base, share[1], id, isJson);
                return;
            }

            if (pathname !== "/" && pathname !== "/home.json") {
                res.set("Cache-Control", "public, max-age=60");
                res.status(404).send(notFoundPage(base));
                return;
            }

            const [banners, catalogue] = await Promise.all([
                getLiveBanners(db, 12),
                q ? searchCatalog(db, q, 20) : Promise.all([
                    getFeaturedBatches(db, 6),
                    getPopularTests(db, 6)
                ]).then(([batches, tests]) => ({ batches, tests }))
            ]);
            const batches = catalogue.batches;
            const tests = catalogue.tests;

            if (isJson) {
                res.set("Cache-Control", "no-store");
                res.status(200).json({ banners, batches, tests, query: q });
                return;
            }

            const heading = q ? `Results for “${esc(q)}”` : "Trending batches & tests";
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
    <div class="section"><h2 class="sec">${heading}</h2>${cards || emptyHtml(Boolean(q))}</div>
  </div>
</main>
<footer><div class="wrap">© ${new Date().getFullYear()} QuizX · ${esc(base)}</div></footer>`;

            res.set("Cache-Control", "no-store");
            res.status(200).send(shell({
                title: q ? `Search: ${q} | QuizX` : "QuizX — Exam Prep",
                description: q
                    ? `Search results for ${q} on QuizX.`
                    : "Mock tests, video lessons and live quizzes for SSC, Banking, Railway, UPSC and more.",
                imageUrl: banners[0] ? banners[0].imageUrl : fallbackImage(base),
                imageAlt: banners[0] ? banners[0].title : "QuizX exam preparation",
                canonicalUrl: q ? `${base}/?q=${encodeURIComponent(q)}` : `${base}/`,
                bodyHtml: body,
                origin: base
            }));
        } catch (error) {
            // Do not expose Firestore error details, stack traces, or request
            // data to anonymous callers. The error is logged server-side.
            console.error("[homepage] request failed", error && error.message ? error.message : error);
            res.set("Cache-Control", "no-store");
            res.status(500).send(shell({
                title: "Something went wrong | QuizX",
                description: "Please try again shortly.",
                canonicalUrl: `${base}/`,
                bodyHtml: `<main class="wrap" style="margin:60px auto;text-align:center"><h1>We hit a snag</h1><p>Please try again shortly.</p><p><a href="${esc(base)}/">Back to home</a></p></main>`,
                origin: base
            }));
        }
    };
}

// Defer loading Firebase Admin until the deployed function is invoked. This
// keeps the handler factory dependency-injectable and unit-testable without
// starting Firebase or requiring emulator credentials.
let defaultHandler;
function homepage(req, res) {
    if (!defaultHandler) {
        const { db } = require("../bootstrap");
        defaultHandler = createHomepageHandler(db);
    }
    return defaultHandler(req, res);
}

module.exports = {
    homepage,
    createHomepageHandler,
    // Exported for focused unit tests and future JSON/API consumers.
    _internals: { originFor, safeHttpsUrl, publicResource, searchCatalog, getLiveBanners }
};
