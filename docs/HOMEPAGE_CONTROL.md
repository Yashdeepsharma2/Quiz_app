# PHRASE 51 — HOMEPAGE CONTROL

Implementation guide for the five homepage-control features. Each numbered
item maps to concrete files below.

## What was added

| Phrase item | Where | Files |
|---|---|---|
| 1. Homepage Banner Management | Owner admin UI (`Homepage / Marketing` tab) | `feature/owner/.../owner/banners/ManageBanners.kt`, `ManageBannersViewModel.kt`, `OwnerDashboard.kt`, `AdminScope.kt`, `Navigation.kt` |
| 2. Promo Banner Image Upload | Owner editor dialog uploads to Cloud Storage | `ManageBanners.kt` (picker + `FirebaseStorage`), `storage.rules` |
| 3. Homepage Promotional Banner Viewer | Student home carousel + public homepage carousel | `feature/dashboard/.../student/dashboard/DashboardScreen.kt`, `DashboardViewModel.kt`, `functions/handlers/homepage.js` |
| 4. Public Homepage & Search System | Server-rendered public site + search | `functions/handlers/homepage.js`, `functions/index.js`, `firebase.json` (hosting), `public/` |
| 5. Open Graph Share Preview Cards | Server-rendered OG cards per batch/test | `functions/handlers/homepage.js` (`/s/batch/:id`, `/s/test/:id`) |

Shared data layer:

- `data/engagement/.../banner/HomepageBanner.kt` — the model (fields, link
  types, scheduling window, `isLiveNow()`).
- `data/engagement/.../data/banners/HomepageBannerRepository.kt` — CRUD
  (`getAll`, `getAllActive`, `upsert`, `setActive`, `updateSortOrder`,
  `delete`) over the `homepage_banners` Firestore collection.
- `app/.../di/RepositoryModule.kt` — Hilt binding for the repository.

Banner images live in Cloud Storage at `homepage_banners/{bannerId}.jpg`.

## How a banner becomes visible

1. The **OWNER** creates/edits a banner in the owner dashboard under the
   `Homepage / Marketing` scope → `Manage Homepage Banners`.
2. They upload a promo image (stored in Cloud Storage), set an optional
   tap destination (None / Batch / Test / URL), active flag and an optional
   scheduling window, and save.
3. The row is written to Firestore `homepage_banners` (OWNER-only via
   `firestore.rules`).
4. It is rendered by both viewers only while `isActive == true` **and**
   inside its `startsAt..endsAt` window:
   - **Student home** (`DashboardScreen.HomepagePromoCarousel`).
   - **Public homepage** (`functions/handlers/homepage.js` → `getLiveBanners`).

## Data / rules changes

- `firestore.rules`: added `homepage_banners` — `read: if isAuthenticated()`,
  `write: if isOwner()`. (The public web never reads Firestore directly; it
  goes through the admin-SDK Cloud Function.)
- `storage.rules`: `homepage_banners/{fileName}` — public read (needed by the
  web carousel + OG image crawlers), write only for the OWNER, `image/*`,
  < 10 MB.
- `firestore.indexes.json`: added the `homepage_banners` composite index
  (`isActive ASC`, `sortOrder ASC`) used by `getAllActive()`.

## Backend (public homepage, search, OG)

`functions/handlers/homepage.js` exposes one HTTP function `homepage`:

- `GET /` → server-rendered homepage with a promo-banner carousel and a
  trending batches/tests section.
- `GET /?q=<term>` → case-insensitive prefix search across `title_lowercase`
  / `examName_lowercase` on the `batches` and `tests` collections.
- `GET /s/batch/{batchId}` / `GET /s/test/{testId}` → Open Graph share card
  (og:title / og:description / og:image / og:url + twitter tags) plus a
  browser landing. Sharing one of these URLs on WhatsApp/Facebook yields a
  rich preview.
- Append `?format=json` to any route to get the same data as JSON.

Because it runs server-side, no Firestore security rules are loosened for
anonymous reads, and crawlers receive OG markup in the initial HTML (no JS).

## Deployment

```bash
# 1. Android (banner management + student home viewer)
./gradlew :app:assembleDebug

# 2. Rules + indexes
firebase deploy --only firestore:rules,firestore:indexes,storage

# 3. Functions (public homepage / search / OG)
cd functions && npm install && cd ..
firebase deploy --only functions

# 4. Hosting (serve the homepage on your domain, e.g. quizx.studypur.com)
firebase hosting:channel:deploy preview  # optional preview channel
firebase deploy --only hosting
```

Add the `homepage` function to a custom Firebase Hosting site or confirm the
`rewrites` in `firebase.json` point at it. Point your chosen domain's
`og:*`/share links at `https://<your-domain>/s/batch/<id>` etc.

### Note on OG images
- Banner images are already public-read in Storage, so `og:image` for banner
  slots works out of the box.
- Batch share cards use `batches.thumbnailUrl`. Tests have no thumbnail
  today, so test cards emit `twitter:card = summary` (no image). To show an
  image for test shares, add a thumbnail field to tests and set
  `thumbnailUrl` on the docs (the handler already reads it).

### Wiring app share links (optional but recommended)
To make students share rich links, have the share intent for a batch/test use
`https://<your-domain>/s/batch/<batchId>` (or `/s/test/<testId>`) as the text
URI. This repo currently has no in-app share composer; add one where batch /
test details are viewed, or use Firebase Dynamic Links pointed at the `/s/...`
routes for installed-app deep linking.
