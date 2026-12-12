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
    const key = process.env.GEMINI_API_KEY;
    if (!key) {
        throw new functions.https.HttpsError(
            "failed-precondition",
            "AI is not configured on the server. Set GEMINI_API_KEY."
        );
    }
    _genAI = new GoogleGenerativeAI(key);
    return _genAI;
}

function flashModel() {
    const model = process.env.GEMINI_MODEL?.trim() || "gemini-flash-latest";
    return getGenAI().getGenerativeModel({ model });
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
        const model = flashModel();
        const result = await model.generateContent(prompt);
        const text = result.response.text();
        return { text: text || "I am having trouble understanding that right now. Could you rephrase?" };
    } catch (e) {
        if (e instanceof functions.https.HttpsError) throw e;
        logger.error("solveAIDoubt failed", { status: e?.status ?? "unknown" });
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
    const parsedCount = parseInt(count, 10);
    const safeCount = Math.min(Math.max(Number.isNaN(parsedCount) ? 5 : parsedCount, 1), 50);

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
        const model = flashModel();
        const result = await model.generateContent(prompt);
        // Return raw text — the Android client's QuestionParser already
        // handles this format, so we don't reshape on the server.
        return { rawText: result.response.text() || "" };
    } catch (e) {
        if (e instanceof functions.https.HttpsError) throw e;
        logger.error("generateAIQuestions failed", { status: e?.status ?? "unknown" });
        throw new functions.https.HttpsError("internal", "AI request failed.");
    }
}

async function enhanceAIExplanation(userId, data) {
    await requireRole(userId, ["CREATOR", "OWNER"]);
    await enforceRateLimit({ action: "enhanceAIExplanation", userId, windowMs: 60000, maxPerWindow: 20 });

    const { question, currentExplanation, topic } = data || {};
    if (typeof question !== "string" || !question.trim()) {
        throw new functions.https.HttpsError("invalid-argument", "Missing question text.");
    }

    const safeTopic = String(topic || "").slice(0, 200);
    const safeQuestion = String(question).slice(0, 1000);
    const safeExplanation = String(currentExplanation || "").slice(0, 1000);

    const prompt = `You are an expert educator. Enhance the following explanation for a multiple-choice quiz question.
Make it more detailed, clearer, and educational. Provide ONLY the new explanation text, with no introductory or conversational phrasing.

Topic: ${safeTopic}
Question: ${safeQuestion}
Current Explanation (if any): ${safeExplanation}

Enhanced Explanation:`;

    try {
        const model = flashModel();
        const result = await model.generateContent(prompt);
        return { text: result.response.text() || "" };
    } catch (e) {
        if (e instanceof functions.https.HttpsError) throw e;
        logger.error("enhanceAIExplanation failed", { status: e?.status ?? "unknown" });
        throw new functions.https.HttpsError("internal", "AI request failed.");
    }
}

async function translateQuestion(userId, data) {
    await requireRole(userId, ["CREATOR", "OWNER"]);
    await enforceRateLimit({ action: "translateQuestion", userId, windowMs: 60000, maxPerWindow: 50 });

    const { questionPayload, targetLanguage } = data || {};
    if (!questionPayload || typeof targetLanguage !== "string" || !targetLanguage.trim()) {
        throw new functions.https.HttpsError("invalid-argument", "Missing questionPayload or targetLanguage.");
    }

    const prompt = `Translate the following quiz question content into ${targetLanguage}.
Respond ONLY with a valid JSON object matching the exact structure of the input, replacing ONLY text values with their translated equivalents. Do not translate keys or IDs.

Input JSON:
${JSON.stringify(questionPayload, null, 2)}`;

    try {
        const model = flashModel();
        const result = await model.generateContent(prompt);
        return { rawText: result.response.text() || "" };
    } catch (e) {
        if (e instanceof functions.https.HttpsError) throw e;
        logger.error("translateQuestion failed", { status: e?.status ?? "unknown" });
        throw new functions.https.HttpsError("internal", "AI request failed.");
    }
}

module.exports = { solveAIDoubt, generateAIQuestions, enhanceAIExplanation, translateQuestion };
