// Local preview of the QuizX public web surface.
//
// WHAT THIS IS
//   Serves the EXACT same `createHomepageHandler` pipeline that the deployed
//   `homepage` Cloud Function uses (banner filtering, prefix search, share
//   cards, security headers, HTML shell) — backed by an in-memory,
//   Firestore-compatible stub pre-loaded with a full demo database
//   (scripts/preview/seed-demo.js). Static assets from public/ are served
//   first, mirroring firebase.json's hosting rewrites.
//
// WHAT THIS IS NOT
//   Not a Firebase/Firestore emulator and not connected to any real backend.
//   Auth, callables, payments, notifications, etc. are not exercised here.
//   Android app preview requires an emulator/device — not available in this
//   sandbox. Use `./gradlew :app:installDebug` locally for the full app.
//
// USAGE
//   node scripts/preview/preview-server.js   # then open http://0.0.0.0:4173
//   PORT=8080 node scripts/preview/preview-server.js

const http = require("http");
const fs = require("fs");
const path = require("path");
const { createHomepageHandler } = require("../../functions/handlers/homepage");
const seed = require("./seed-demo");

// ---------------------------------------------------------------- in-memory
// Firestore-compatible subset (collection/where/orderBy/limit/doc) — same
// surface the homepage handler consumes, with the same comparison semantics.
class FakeQuery {
  constructor(db, collection, filters = [], order = null, max = Infinity) {
    this.db = db;
    this.collectionName = collection;
    this.filters = filters;
    this.order = order;
    this.max = max;
  }
  where(field, operator, expected) {
    return new FakeQuery(this.db, this.collectionName,
      [...this.filters, { field, operator, expected }], this.order, this.max);
  }
  orderBy(field, direction = "asc") {
    return new FakeQuery(this.db, this.collectionName, this.filters, { field, direction }, this.max);
  }
  limit(max) {
    return new FakeQuery(this.db, this.collectionName, this.filters, this.order, max);
  }
  doc(id) {
    return {
      get: async () => {
        const value = this.db.rows(this.collectionName).find((row) => row.id === id);
        return value
          ? { id, exists: true, data: () => value.data }
          : { id, exists: false, data: () => undefined };
      },
    };
  }
  async get() {
    let rows = this.db.rows(this.collectionName).filter((row) =>
      this.filters.every((filter) => {
        const value = row.data[filter.field];
        if (value === undefined || value === null) return false;
        switch (filter.operator) {
          case "==": return value === filter.expected;
          case ">=": return value >= filter.expected;
          case "<=": return value <= filter.expected;
          default: throw new Error(`Unsupported operator: ${filter.operator}`);
        }
      }));
    if (this.order) {
      const { field, direction } = this.order;
      rows = rows.filter((row) => row.data[field] !== undefined);
      rows.sort((left, right) => {
        const a = left.data[field];
        const b = right.data[field];
        const compared = a < b ? -1 : a > b ? 1 : left.id.localeCompare(right.id);
        return direction === "desc" ? -compared : compared;
      });
    } else if (this.filters.length > 0) {
      // Firestore implicitly orders by the range field; keep prefix search sane.
      const rangeField = this.filters.find((f) => f.operator === ">=")?.field;
      if (rangeField) {
        rows.sort((a, b) => String(a.data[rangeField]).localeCompare(String(b.data[rangeField])));
      }
    }
    rows = rows.slice(0, this.max);
    const docs = rows.map((row) => ({ id: row.id, data: () => row.data }));
    return { docs, size: docs.length, empty: docs.length === 0, forEach: (cb) => docs.forEach(cb) };
  }
}

class FakeDb {
  constructor(seedData) {
    this.collections = new Map();
    for (const [collection, rows] of Object.entries(seedData)) {
      this.collections.set(collection, rows.map(([id, data]) => ({ id, data })));
    }
  }
  rows(collection) {
    if (!this.collections.has(collection)) this.collections.set(collection, []);
    return this.collections.get(collection);
  }
  collection(name) {
    return new FakeQuery(this, name);
  }
}

const db = new FakeDb(seed);
const homepage = createHomepageHandler(db);

// ------------------------------------------------------------- express-ish
// Minimal req/res adapters matching what the handler expects (Express-style
// req.get/req.protocol and res.status().set().send()/.json()).
const PUBLIC_DIR = path.join(__dirname, "..", "..", "public");
const MIME = {
  ".html": "text/html; charset=utf-8",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".svg": "image/svg+xml",
  ".webp": "image/webp",
  ".ico": "image/x-icon",
  ".json": "application/json; charset=utf-8",
  ".txt": "text/plain; charset=utf-8",
};

function serveStatic(pathname, res) {
  const safe = path.normalize(pathname).replace(/^(\.\.[/\\])+/, "");
  const file = path.join(PUBLIC_DIR, safe);
  if (!file.startsWith(PUBLIC_DIR) || !fs.existsSync(file) || !fs.statSync(file).isFile()) {
    return false;
  }
  res.writeHead(200, {
    "Content-Type": MIME[path.extname(file).toLowerCase()] || "application/octet-stream",
    "Cache-Control": "public, max-age=31536000, immutable",
  });
  fs.createReadStream(file).pipe(res);
  return true;
}

function adaptRequest(req) {
  return {
    method: req.method,
    url: req.url,
    originalUrl: req.url,
    protocol: "http",
    headers: req.headers,
    get(name) { return req.headers[String(name).toLowerCase()]; },
  };
}

function adaptResponse(res) {
  const state = { statusCode: 200, headers: {} };
  const adapted = {
    status(code) { state.statusCode = code; return adapted; },
    set(name, value) { state.headers[name] = value; return adapted; },
    json(body) {
      state.headers["Content-Type"] = "application/json; charset=utf-8";
      const payload = JSON.stringify(body);
      res.writeHead(state.statusCode, state.headers);
      res.end(payload);
      return adapted;
    },
    send(body) {
      if (!state.headers["Content-Type"]) state.headers["Content-Type"] = "text/html; charset=utf-8";
      res.writeHead(state.statusCode, state.headers);
      res.end(body);
      return adapted;
    },
  };
  return adapted;
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, "http://localhost");
  if (req.method === "GET" || req.method === "HEAD") {
    if (serveStatic(url.pathname, res)) return;
  }
  try {
    await homepage(adaptRequest(req), adaptResponse(res));
  } catch (error) {
    console.error("[preview] handler crashed:", error);
    res.writeHead(500, { "Content-Type": "text/plain; charset=utf-8" });
    res.end("Preview server error — see console.");
  }
});

const PORT = Number(process.env.PORT) || 4173;
server.listen(PORT, "0.0.0.0", () => {
  const banners = seed.homepage_banners.filter(([, b]) => b.isActive).length;
  console.log(`QuizX local preview (demo database) listening on http://0.0.0.0:${PORT}`);
  console.log(`Seeded: ${seed.homepage_banners.length} banners (${banners} active), ${seed.batches.length} batches, ${seed.tests.length} tests`);
  console.log("Try: /  /?q=ssc  /?q=banking  /home.json  /s/batch/ssc-cgl-2026-complete  /s/test/rrb-ntpc-cbt1-full-mock");
});
