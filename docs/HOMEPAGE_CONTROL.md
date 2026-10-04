# PHRASE 51 — HOMEPAGE CONTROL

Implementation guide for the five homepage-control features. Each numbered
item maps to concrete files below.

## Implementation coverage

| Phrase item | Where | Files |
|---|---|---|
| 1. Homepage Banner Management | Owner admin UI (`Homepage / Marketing` tab) | `feature/owner/.../owner/banners/ManageBanners.kt`, `ManageBannersViewModel.kt`, `OwnerDashboard.kt`, `AdminScope.kt`, `Navigation.kt` |
| 2. Promo Banner Image Upload | Owner editor dialog uploads to Cloud Storage | `ManageBanners.kt` (picker + `FirebaseStorage`), `storage.rules` |
| 3. Homepage Promotional Banner Viewer | Student home carousel + public homepage carousel | `feature/dashboard/.../student/dashboard/DashboardScreen.kt`, `DashboardViewModel.kt`, `functions/handlers/homepage.js` |
| 4. Public Homepage & Search System | Server-rendered public site + search | `functions/handlers/homepage.js`, `functions/index.js`, `firebase.json` (hosting), `public/` |
| 5. Open Graph Share Preview Cards | Server-rendered OG cards for batch/test links, with in-app share actions and a default preview image | `functions/handlers/homepage.js`, `public/quizx-share-card.png`, `feature/dashboard/.../BatchDetail.kt`, `feature/quiz/.../QuizList.kt` |

Shared data layer:

- `data/engagement/.../banner/HomepageBanner.kt` — the model (fields, link
  types, scheduling window, `isLiveNow()`).
- `data/engagement/.../data/banners/HomepageBannerRepository.kt` — CRUD
  (`getAll`, `getAllActive`, `upsert`, `setActive`, `updateSortOrders`,
  `delete`) over the `homepage_banners` Firestore collection.
- `app/.../di/RepositoryModule.kt` — Hilt binding for the repository.

Banner images live in Cloud Storage at `homepage_banners/{bannerId}_{uploadId}.{ext}`.
Each replacement uploads a new object first; the previous object is removed
only after the Firestore update succeeds, and canceling an editor cleans up its
uncommitted upload. Older `{bannerId}.jpg` objects remain readable and deletable.

## How a banner becomes visible

1. The **OWNER** creates/edits a banner in the owner dashboard under the
   `Homepage / Marketing` scope → `Manage Homepage Banners`.
2. They upload a promo image (stored in Cloud Storage), set an optional
   tap destination (None / Batch / Test / HTTPS URL), active flag and an
   optional scheduling window, and save. The editor rejects non-HTTPS links,
   oversized files, invalid date windows, and unsupported image content types.
   Reordering normalizes duplicate legacy sort values; deleting a banner also
   attempts to remove its Storage image.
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
- `GET /?q=<term>` → case-insensitive prefix search by `title_lowercase`
  and `examName_lowercase` across both the `batches` and `tests` collections.
  Public responses are field-whitelisted; creator/internal fields are not sent.
- `GET /s/batch/{batchId}` / `GET /s/test/{testId}` → Open Graph share card
  (og:title / og:description / og:image / og:url + twitter tags) plus a
  browser landing. Sharing one of these URLs on WhatsApp/Facebook yields a
  rich preview.
- `GET /home.json` (or append `?format=json` to a homepage/share route) returns
  the corresponding whitelisted data as JSON.

Because it runs server-side, no Firestore security rules are loosened for
anonymous reads, and crawlers receive OG markup in the initial HTML (no JS).

## Deployment

```bash
# 1. Android (banner management + student home viewer)
./gradlew :app:assembleDebug

# 2. Rules + indexes
firebase deploy --only firestore:rules,firestore:indexes,storage

# 3. Functions (public homepage / search / OG; Node.js 22)
cd functions && npm install && npm test && cd ..
firebase deploy --only functions

# 4. Hosting (serve the homepage on your domain, e.g. quizx.studypur.com)
firebase hosting:channel:deploy preview  # optional preview channel
firebase deploy --only hosting
```

The `rewrites` in `firebase.json` route the public paths to `homepage`.
`https://quizx.studypur.com` is the default canonical origin; for a different
custom domain, configure `QUIZX_PUBLIC_ORIGIN=https://<your-domain>` in the
Functions environment so generated canonical/share-image URLs use that host.
Then point your share links at `https://<your-domain>/s/batch/<id>` etc.

### Notes on Hosting and OG images
- `public/index.html` is intentionally absent. Firebase Hosting serves a
  matching static `index.html` before applying rewrites, which would otherwise
  hide the server-rendered homepage. The `/**` rewrite now owns `/` and the
  share routes; static assets such as `quizx-share-card.png` remain available.
- Banner images are public-read in Storage, so banner previews work for
  anonymous web visitors and social crawlers.
- Batch cards use `batches.thumbnailUrl`; tests use `tests.thumbnailUrl` when
  present. Both fall back to `public/quizx-share-card.png`, so test shares
  still produce an image-based preview when no thumbnail is configured.
- `BatchDetail` and each test row in `QuizList` now share the corresponding
  `/s/batch/<id>` or `/s/test/<id>` URL. To use a custom domain, update those
  public URLs (and the Android email-link association) to match the Hosting
  domain.
