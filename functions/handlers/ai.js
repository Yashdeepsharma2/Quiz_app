// AI proxy handlers — Gemini key MUST stay server-side.
//
// solveAIDoubt: student-facing chatbot grounded in a content excerpt.
// generateAIQuestions: creator-facing MCQ drafter (returns raw text;
// the client's QuestionParser handles the existing format).

const { functions, db, enforceRateLimit, requireRole } = require("../bootstrap");
const logger = require("firebase-functions/logger");

let _genAI = null;
function getGenAI() {
    if (_genAI) return _genAI;
    const { GoogleGenerativeAI } = require("@google/generative-ai");
    const key = process.env.GEMINI_API_KEY ||
        (functions.config().gemini && functions.config().gemini.api_key);
    if (!key) {
        throw new functions.https.HttpsError(
            "failed-precondition",
            "AI is not configured on the server. Set GEMINI_API_KEY."
        );
    }
    _genAI = new GoogleGenerativeAI(key);
    return _genAI;
}

async function solveAIDoubt(userId, data) {
    await enforceRateLimit({ action: "solveAIDoubt", userId, windowMs: 60000, maxPerWindow: 20 });

    const { contentContext, userQuery } = data || {};
    if (typeof userQuery !== "string" || !userQuery.trim()) {
        throw new functions.https.HttpsError("invalid-argument", "Missing userQuery.");
    }
    // Cap input sizes — a hostile client could otherwise run the AI bill
    // up by sending massive prompts. Gemini Flash has plenty of context
    // but our use case never needs more than ~2k chars.
    const safeContext = String(contentContext || "").slice(0, 2000);
    const safeQuery = String(userQuery).slice(0, 1000);

    const prompt = `You are a helpful and expert teaching assistant for the "Quiz-X" learning platform.
Your job is to answer a student's doubt strictly based on the following learning material context.
If the doubt is completely unrelated to the context, politely guide the student back to the topic.
Do not provide long essays, keep it concise, polite, and educational.

=== LEARNING MATERIAL CONTEXT ===
${safeContext}
=================================

Student's Doubt: "${safeQuery}"`;

    try {
        const model = getGenAI().getGenerativeModel({ model: "gemini-1.5-flash" });
        const result = await model.generateContent(prompt);
        const text = result.response.text();
        return { text: text || "I am having trouble understanding that right now. Could you rephrase?" };
    } catch (e) {
        logger.error("solveAIDoubt failed", e);
        throw new functions.https.HttpsError("internal", "AI request failed.");
    }
}

async function generateAIQuestions(userId, data) {
    // Creator-only flow. Tighter rate cap than solveAIDoubt because one
    // creator can generate dozens of question batches in a session.
    await requireRole(userId, ["CREATOR", "OWNER"]);
    await enforceRateLimit({ action: "generateAIQuestions", userId, windowMs: 60000, maxPerWindow: 10 });

    const { topic, count, difficulty } = data || {};
    if (typeof topic !== "string" || !topic.trim()) {
        throw new functions.https.HttpsError("invalid-argument", "Missing topic.");
    }
    const safeTopic = topic.slice(0, 200);
    const safeDifficulty = ["easy", "medium", "hard"].includes(String(difficulty).toLowerCase())
        ? String(difficulty).toLowerCase()
        : "medium";
    const safeCount = Math.min(Math.max(parseInt(count, 10) || 5, 1), 50);

    const prompt = `Generate ${safeCount} multiple-choice questions on the topic: "${safeTopic}" with a "${safeDifficulty}" difficulty level.
Format the response ONLY as a JSON array of objects. Do not include markdown code blocks like \`\`\`json.
Each object must strictly have the following keys:
- "question" (string)
- "options" (array of 4 strings)
- "correctIndex" (integer, 0-based index of the correct option in the options array)
- "explanation" (string, a brief explanation)

Example format:
[
  {
    "question": "What is 2+2?",
    "options": ["3", "4", "5", "6"],
    "correctIndex": 1,
    "explanation": "Because 2 plus 2 equals 4."
  }
]`;

    try {
        const model = getGenAI().getGenerativeModel({ model: "gemini-1.5-flash" });
        const result = await model.generateContent(prompt);
        // Return raw text — the Android client's QuestionParser already
        // handles this format, so we don't reshape on the server.
        return { rawText: result.response.text() || "" };
    } catch (e) {
        logger.error("generateAIQuestions failed", e);
        throw new functions.https.HttpsError("internal", "AI request failed.");
    }
}

module.exports = { solveAIDoubt, generateAIQuestions };
