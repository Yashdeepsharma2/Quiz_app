// Full demo "database" for the local preview.
//
// This is REALISTIC SEED DATA standing in for the production Firestore
// collections the public homepage reads (homepage_banners / batches / tests).
// It exists because this sandbox has no access to a Firebase project or the
// Firestore emulator. The preview server feeds these rows through the SAME
// rendering + query code path the deployed `homepage` Cloud Function uses.
//
// Fields included here mirror what the production writers persist, including
// the lowercase prefix-search shadow fields (`title_lowercase`,
// `examName_lowercase`) that searchCatalog() queries.

const now = Date.now();
const DAY = 24 * 60 * 60 * 1000;
const img = (id, w) =>
  `https://images.unsplash.com/photo-${id}?auto=format&fit=crop&w=${w}&q=80`;

const batches = [
  ["ssc-cgl-2026-complete", {
    title: "SSC CGL 2026 Complete Course",
    title_lowercase: "ssc cgl 2026 complete course",
    description: "Tier 1 + Tier 2 coverage: 340+ hours of live classes, 10,000 practice questions, weekly full-length mocks and bilingual notes.",
    examName: "SSC CGL", examName_lowercase: "ssc cgl",
    state: "PUBLISHED", thumbnailUrl: img("1456513080510-7bf3a84b82f8", 800),
    isPaid: true, price: 2999, discountedPrice: 1999, purchaseCount: 15234,
  }],
  ["ibps-sbi-po-banking-pro", {
    title: "IBPS PO + SBI PO Banking Pro",
    title_lowercase: "ibps po + sbi po banking pro",
    description: "Prelims + mains strategy, sectional tests, previous-year papers and a dedicated interview guidance module for banking officers.",
    examName: "Banking (IBPS/SBI PO)", examName_lowercase: "banking (ibps/sbi po)",
    state: "PUBLISHED", thumbnailUrl: img("1522202176988-66273c2fd55f", 800),
    isPaid: true, price: 3499, discountedPrice: 2499, purchaseCount: 12480,
  }],
  ["upsc-cs-foundation-2027", {
    title: "UPSC Civil Services Foundation 2027",
    title_lowercase: "upsc civil services foundation 2027",
    description: "Prelims + Mains + Interview roadmap by ex-IAS mentors. Monthly current-affairs compilations and 1-on-1 mentorship slots.",
    examName: "UPSC CSE", examName_lowercase: "upsc cse",
    state: "PUBLISHED", thumbnailUrl: img("1524178232363-1fb2b075b655", 800),
    isPaid: true, price: 9999, discountedPrice: 7999, purchaseCount: 4201,
  }],
  ["rrb-ntpc-railway-master", {
    title: "RRB NTPC Railway Master Batch",
    title_lowercase: "rrb ntpc railway master batch",
    description: "CBT-1 & CBT-2 coverage with 6,000+ questions, speed drills, railway-specific GK capsule and 40 full mocks.",
    examName: "RRB NTPC", examName_lowercase: "rrb ntpc",
    state: "PUBLISHED", thumbnailUrl: img("1532012197267-da84d127e95", 800),
    isPaid: true, price: 1999, discountedPrice: 1499, purchaseCount: 9870,
  }],
  ["ctet-teaching-masterclass", {
    title: "CTET Teaching Exam Masterclass",
    title_lowercase: "ctet teaching exam masterclass",
    description: "Paper 1 & 2 strategy, pedagogy-focused question banks, child development modules and weekly doubt-solving sessions.",
    examName: "CTET", examName_lowercase: "ctet",
    state: "PUBLISHED", thumbnailUrl: img("1503676260728-1c00da094a0b", 800),
    isPaid: true, price: 1499, discountedPrice: 999, purchaseCount: 3105,
  }],
  ["cds-nda-defence-cracker", {
    title: "Defence CDS + NDA Cracker",
    title_lowercase: "defence cds + nda cracker",
    description: "Maths, English and GK with SSB interview preparation, recommended books, daily quizzes and fitness plans.",
    examName: "CDS / NDA", examName_lowercase: "cds / nda",
    state: "PUBLISHED", thumbnailUrl: img("1523240795612-9a054b0db644", 800),
    isPaid: true, price: 2799, discountedPrice: 1999, purchaseCount: 5640,
  }],
  ["ssc-mts-free-starter", {
    title: "SSC MTS Free Starter Batch",
    title_lowercase: "ssc mts free starter batch",
    description: "Free forever: daily practice questions, 10 free full-length mocks and a grammar refresher module.",
    examName: "SSC MTS", examName_lowercase: "ssc mts",
    state: "PUBLISHED", thumbnailUrl: img("1516321318423-f06f85e504b3", 800),
    isPaid: false, price: 0, discountedPrice: 0, purchaseCount: 21043,
  }],
  ["ras-rajasthan-2026", {
    title: "State PSC Rajasthan RAS 2026",
    title_lowercase: "state psc rajasthan ras 2026",
    description: "RAS Prelims + Mains with Rajasthan GK special, Hindi medium support and test series modelled on RPSC papers.",
    examName: "Rajasthan RAS", examName_lowercase: "rajasthan ras",
    state: "PUBLISHED", thumbnailUrl: img("1519452635265-7b1fbfd1e4e0", 800),
    isPaid: true, price: 3999, discountedPrice: 2999, purchaseCount: 2760,
  }],
];

const tests = [
  ["ssc-cgl-tier1-mock-12", {
    title: "SSC CGL Tier 1 Full Mock #12",
    title_lowercase: "ssc cgl tier 1 full mock #12",
    description: "Latest-pattern mock with detailed solutions and percentile prediction.",
    examName: "SSC CGL", examName_lowercase: "ssc cgl",
    state: "PUBLISHED", thumbnailUrl: img("1497633762265-9d179a990aa6", 800),
    isPaid: true, price: 99, discountedPrice: 0,
    totalQuestions: 100, duration: 60, attemptCount: 45210,
  }],
  ["ibps-po-quant-sectional", {
    title: "IBPS PO Prelims Sectional — Quant",
    title_lowercase: "ibps po prelims sectional — quant",
    description: "35-question speed test with sectional timing exactly like the real exam.",
    examName: "IBPS PO", examName_lowercase: "ibps po",
    state: "PUBLISHED", thumbnailUrl: img("1453738773917-9c3eff1db985", 800),
    isPaid: true, price: 49, discountedPrice: 0,
    totalQuestions: 35, duration: 20, attemptCount: 38902,
  }],
  ["upsc-prelims-gs1-mock", {
    title: "UPSC Prelims GS Paper 1 Mock",
    title_lowercase: "upsc prelims gs paper 1 mock",
    description: "Full-length general studies paper with negative marking and All-India rank.",
    examName: "UPSC CSE", examName_lowercase: "upsc cse",
    state: "PUBLISHED", thumbnailUrl: img("1524995997946-a1c2e315a42f", 800),
    isPaid: true, price: 149, discountedPrice: 99,
    totalQuestions: 100, duration: 120, attemptCount: 18765,
  }],
  ["rrb-ntpc-cbt1-full-mock", {
    title: "RRB NTPC CBT-1 Full Length Mock",
    title_lowercase: "rrb ntpc cbt-1 full length mock",
    description: "90-minute full simulation: math, reasoning and current affairs sections.",
    examName: "RRB NTPC", examName_lowercase: "rrb ntpc",
    state: "PUBLISHED", thumbnailUrl: img("1531482615713-2afd69097998", 800),
    isPaid: true, price: 79, discountedPrice: 0,
    totalQuestions: 100, duration: 90, attemptCount: 33450,
  }],
  ["ctet-paper1-complete-mock", {
    title: "CTET Paper 1 Complete Mock",
    title_lowercase: "ctet paper 1 complete mock",
    description: "Child development, pedagogy, language and EVS with detailed explanations.",
    examName: "CTET", examName_lowercase: "ctet",
    state: "PUBLISHED", thumbnailUrl: img("1509062522246-3755977927d7", 800),
    isPaid: false, price: 0, discountedPrice: 0,
    totalQuestions: 150, duration: 150, attemptCount: 12980,
  }],
  ["cds-maths-practice-set", {
    title: "CDS Mathematics Practice Set",
    title_lowercase: "cds mathematics practice set",
    description: "100 questions across arithmetic, algebra, geometry and trig.",
    examName: "CDS", examName_lowercase: "cds",
    state: "PUBLISHED", thumbnailUrl: img("1635070041078-e363dbe005cb", 800),
    isPaid: true, price: 69, discountedPrice: 0,
    totalQuestions: 100, duration: 120, attemptCount: 9540,
  }],
  ["ras-mains-answer-writing", {
    title: "RAS Mains Answer Writing Test",
    title_lowercase: "ras mains answer writing test",
    description: "Descriptive evaluation with mentor feedback within 72 hours.",
    examName: "Rajasthan RAS", examName_lowercase: "rajasthan ras",
    state: "PUBLISHED", thumbnailUrl: img("1455390582262-044cdead277a", 800),
    isPaid: true, price: 199, discountedPrice: 149,
    totalQuestions: 50, duration: 180, attemptCount: 3210,
  }],
  ["ssc-mts-free-shift-1", {
    title: "SSC MTS Free Mock — Shift 1",
    title_lowercase: "ssc mts free mock — shift 1",
    description: "Free full-length mock based on the latest MTS shift pattern.",
    examName: "SSC MTS", examName_lowercase: "ssc mts",
    state: "PUBLISHED", thumbnailUrl: img("1521587760476-6c12a4b040da", 800),
    isPaid: false, price: 0, discountedPrice: 0,
    totalQuestions: 90, duration: 90, attemptCount: 51200,
  }],
];

const banners = [
  ["banner-ssc-cgl-2026", {
    bannerId: "banner-ssc-cgl-2026",
    title: "SSC CGL 2026 — Complete Batch",
    subtitle: "340+ hours live · 10,000 questions · All-India rank",
    imageUrl: img("1523050854058-8df90110c9c", 1600),
    linkType: "BATCH", linkValue: "ssc-cgl-2026-complete",
    isActive: true, sortOrder: 1,
    startsAt: now - 7 * DAY, endsAt: now + 120 * DAY, createdAt: now - 30 * DAY,
  }],
  ["banner-banking-pro", {
    bannerId: "banner-banking-pro",
    title: "Banking Pro: IBPS PO + SBI PO",
    subtitle: "Sectional tests, previous years and interview module",
    imageUrl: img("1588072432836-e10032774350", 1600),
    linkType: "BATCH", linkValue: "ibps-sbi-po-banking-pro",
    isActive: true, sortOrder: 2,
    startsAt: now - 14 * DAY, endsAt: now + 90 * DAY, createdAt: now - 25 * DAY,
  }],
  ["banner-rrb-ntpc", {
    bannerId: "banner-rrb-ntpc",
    title: "RRB NTPC CBT-1 Full Mock",
    subtitle: "100 questions · 90 minutes · Real exam simulation",
    imageUrl: img("1509062522246-3755977927d7", 1600),
    linkType: "TEST", linkValue: "rrb-ntpc-cbt1-full-mock",
    isActive: true, sortOrder: 3,
    startsAt: now - 3 * DAY, endsAt: now + 60 * DAY, createdAt: now - 20 * DAY,
  }],
  ["banner-scholarship", {
    bannerId: "banner-scholarship",
    title: "QuizX Scholarship 2027",
    subtitle: "Top rankers win up to ₹2,00,000",
    imageUrl: img("1523240795612-9a054b0db644", 1600),
    linkType: "URL", linkValue: "https://quizx.studypur.com/",
    isActive: true, sortOrder: 4,
    startsAt: now - 1 * DAY, endsAt: now + 45 * DAY, createdAt: now - 10 * DAY,
  }],
  // Intentionally inactive / out-of-window rows — the handler must filter these.
  ["banner-expired-2025", {
    bannerId: "banner-expired-2025",
    title: "EXPIRED — Diwali Dhamaka Sale",
    subtitle: "This banner must NOT render (endsAt in the past)",
    imageUrl: img("1532012197267-da84d127e95", 1600),
    linkType: "NONE", linkValue: "",
    isActive: true, sortOrder: 0,
    startsAt: now - 90 * DAY, endsAt: now - 10 * DAY, createdAt: now - 95 * DAY,
  }],
  ["banner-draft-hidden", {
    bannerId: "banner-draft-hidden",
    title: "HIDDEN — isActive=false",
    subtitle: "This banner must NOT render",
    imageUrl: img("1519452635265-7b1fbfd1e4e0", 1600),
    linkType: "NONE", linkValue: "",
    isActive: false, sortOrder: 0,
    startsAt: now - 5 * DAY, endsAt: now + 30 * DAY, createdAt: now - 5 * DAY,
  }],
];

// Keys are the actual Firestore collection names the homepage handler reads.
module.exports = {
  batches,
  tests,
  homepage_banners: banners,
};
