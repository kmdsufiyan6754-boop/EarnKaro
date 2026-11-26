/**
 * EarnKaro Server-Authoritative Rewards Backend (Node.js + Express + Firebase Admin SDK)
 *
 * Requires Firebase Blaze plan (Cloud Functions / Cloud Run) for production deployment.
 * Never ship Firebase Admin credentials inside the Android APK.
 */

const crypto = require("node:crypto");
const express = require("express");
const admin = require("firebase-admin");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

admin.initializeApp({
  projectId: process.env.FIREBASE_PROJECT_ID,
});

const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || "(default)";
const db = getFirestore(admin.app(), DATABASE_ID);
const BOOTSTRAPPED_ADMIN_EMAIL = process.env.BOOTSTRAPPED_ADMIN_EMAIL || "";

const app = express();
app.use(express.json());

// Verify Firebase ID Token middleware
async function requireAuth(req, res, next) {
  const header = req.headers.authorization || "";
  if (!header.startsWith("Bearer ")) {
    return res.status(401).json({ error: "Missing Bearer token" });
  }
  try {
    const decoded = await admin.auth().verifyIdToken(header.slice(7), true);
    req.user = decoded;
    return next();
  } catch (err) {
    return res.status(401).json({ error: "Invalid or expired Firebase ID token" });
  }
}

async function requireAdmin(req, res, next) {
  await requireAuth(req, res, async () => {
    const adminDoc = await db.collection("admins").doc(req.user.uid).get();
    const isBootstrapped =
      BOOTSTRAPPED_ADMIN_EMAIL &&
      req.user.email === BOOTSTRAPPED_ADMIN_EMAIL &&
      req.user.email_verified === true;
    if (!adminDoc.exists && !isBootstrapped) {
      return res.status(403).json({ error: "Admin privileges required" });
    }
    return next();
  });
}

// Atomic, idempotent wallet credit helper
async function creditUserWallet({ userId, points, source, referenceId, title }) {
  if (points <= 0) throw new Error("Points must be positive");
  const txId = `${source}_${referenceId}`;
  const txRef = db.collection("transactions").doc(txId);
  const walletRef = db.collection("wallets").doc(userId);

  await db.runTransaction(async (tx) => {
    const existingTx = await tx.get(txRef);
    if (existingTx.exists) {
      return; // Idempotent guard: already credited
    }
    const walletSnap = await tx.get(walletRef);
    const current = walletSnap.exists
      ? walletSnap.data()
      : { availablePoints: 0, lifetimePoints: 0, earnedPoints: 0, redeemedPoints: 0 };

    tx.set(
      walletRef,
      {
        userId,
        availablePoints: (current.availablePoints || 0) + points,
        lifetimePoints: (current.lifetimePoints || 0) + points,
        earnedPoints: (current.earnedPoints || 0) + points,
        redeemedPoints: current.redeemedPoints || 0,
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );

    tx.set(txRef, {
      userId,
      type: "credit",
      source,
      points,
      referenceId,
      title,
      status: "completed",
      createdAt: FieldValue.serverTimestamp(),
    });
  });
}

// 1. Google AdMob Server-Side Verification (SSV) Callback
app.get("/api/admob/ssv", async (req, res) => {
  try {
    const { user_id: userId, transaction_id: txId, key_id: keyId, signature, custom_data: nonce, ad_unit: adUnitId } = req.query;
    if (!userId || !txId || !keyId || !signature) {
      return res.status(400).json({ error: "Missing AdMob SSV parameters" });
    }

    // Fetch official Google AdMob SSV public keys
    const keysRes = await fetch(
      process.env.ADMOB_VERIFIER_KEYS_URL || "https://www.gstatic.com/admob/reward/verifier-keys.json"
    );
    const { keys } = await keysRes.json();
    const keyEntry = (keys || []).find((k) => String(k.keyId) === String(keyId));
    if (!keyEntry) {
      return res.status(403).json({ error: "Unknown AdMob key_id" });
    }

    // Build canonical query payload excluding signature and key_id
    const rawQuery = req.originalUrl.split("?")[1] || "";
    const sigIndex = rawQuery.indexOf("&signature=");
    if (sigIndex === -1) return res.status(400).json({ error: "Malformed SSV query" });
    const messageToVerify = rawQuery.slice(0, sigIndex);

    const verifier = crypto.createVerify("SHA256");
    verifier.update(messageToVerify);
    const isValidSig = verifier.verify(keyEntry.pem, Buffer.from(String(signature), "base64url"));
    if (!isValidSig) {
      return res.status(403).json({ error: "Invalid AdMob ECDSA signature" });
    }

    const settingsSnap = await db.collection("appSettings").where("publicReadable", "==", true).limit(1).get();
    const settingsData = settingsSnap.empty ? {} : settingsSnap.docs[0].data();
    const adPoints = settingsData.adRewardPoints !== undefined ? Number(settingsData.adRewardPoints) : 15;
    const dailyAdLimit = settingsData.dailyAdLimit !== undefined ? Number(settingsData.dailyAdLimit) : 10000;

    const startOfDay = new Date();
    startOfDay.setUTCHours(0, 0, 0, 0);
    const todaysClaims = await db
      .collection("adRewards")
      .where("userId", "==", String(userId))
      .where("status", "==", "verified")
      .where("createdAt", ">=", admin.firestore.Timestamp.fromDate(startOfDay))
      .get();

    if (todaysClaims.size >= dailyAdLimit) {
      return res.status(429).json({ error: "Daily rewarded ad limit reached" });
    }

    const cleanNonce = String(nonce || `ssv_${txId}`).replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 80);
    const txDocId = `ad_reward_${String(txId).replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 100)}`;
    const txRef = db.collection("transactions").doc(txDocId);
    const walletRef = db.collection("wallets").doc(String(userId));
    const claimRef = db.collection("adRewards").doc(cleanNonce);

    await db.runTransaction(async (tx) => {
      const existingTx = await tx.get(txRef);
      if (existingTx.exists) return;

      const walletSnap = await tx.get(walletRef);
      const current = walletSnap.exists
        ? walletSnap.data()
        : { availablePoints: 0, lifetimePoints: 0, earnedPoints: 0, redeemedPoints: 0 };

      tx.set(
        walletRef,
        {
          userId: String(userId),
          availablePoints: (current.availablePoints || 0) + adPoints,
          lifetimePoints: (current.lifetimePoints || 0) + adPoints,
          earnedPoints: (current.earnedPoints || 0) + adPoints,
          redeemedPoints: current.redeemedPoints || 0,
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );

      tx.set(txRef, {
        userId: String(userId),
        type: "credit",
        source: "ad_reward",
        points: adPoints,
        referenceId: String(txId),
        title: "Verified Rewarded Ad",
        status: "completed",
        createdAt: FieldValue.serverTimestamp(),
      });

      tx.set(
        claimRef,
        {
          userId: String(userId),
          adUnitId: String(adUnitId || "ca-app-pub-8675283226763543/3635945839").slice(0, 100),
          nonce: cleanNonce,
          pointsAwarded: adPoints,
          status: "verified",
          createdAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );

      tx.set(db.collection("notifications").doc(), {
        userId: String(userId),
        title: `Rewarded Ad Verified (+${adPoints} PTS)`,
        body: `${adPoints} PTS were credited to your wallet after SSV verification.`,
        category: "reward",
        read: false,
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });
    });

    return res.status(200).send("OK");
  } catch (err) {
    return res.status(500).json({ error: err.message });
  }
});

// 2. Server-Side Quiz Grading & Atomic Reward Credit
app.post("/api/quizzes/grade", requireAuth, async (req, res) => {
  try {
    const { attemptId } = req.body;
    if (!attemptId || typeof attemptId !== "string") {
      return res.status(400).json({ error: "attemptId is required" });
    }

    const attemptRef = db.collection("quizAttempts").doc(attemptId);
    const attemptSnap = await attemptRef.get();
    if (!attemptSnap.exists) return res.status(404).json({ error: "Attempt not found" });

    const attempt = attemptSnap.data();
    if (attempt.userId !== req.user.uid) return res.status(403).json({ error: "Ownership mismatch" });
    if (attempt.status !== "submitted") return res.status(409).json({ error: "Attempt already processed" });

    const quizSnap = await db.collection("quizzes").doc(attempt.quizId).get();
    if (!quizSnap.exists) return res.status(404).json({ error: "Quiz not found" });

    const quiz = quizSnap.data();
    const questions = quiz.questions || [];
    const answers = attempt.selectedAnswers || [];
    let correctCount = 0;
    questions.forEach((q, idx) => {
      if (Number(answers[idx]) === Number(q.correctIndex)) correctCount++;
    });

    const passed = questions.length > 0 && correctCount >= Math.ceil(questions.length * 0.6);
    const awarded = passed ? Number(quiz.rewardPoints || 0) : 0;

    await attemptRef.update({
      correctCount,
      pointsAwarded: awarded,
      status: awarded > 0 ? "credited" : "rejected",
    });

    if (awarded > 0) {
      await creditUserWallet({
        userId: req.user.uid,
        points: awarded,
        source: "quiz",
        referenceId: attemptId,
        title: `Quiz Reward: ${quiz.title}`,
      });
    }

    return res.json({ status: awarded > 0 ? "credited" : "rejected", correctCount, awarded });
  } catch (err) {
    return res.status(500).json({ error: err.message });
  }
});

// 2b. Instant Task Completion Verification (only when task.requiresApproval === false)
app.post("/api/tasks/complete", requireAuth, async (req, res) => {
  try {
    const { submissionId } = req.body;
    if (!submissionId || typeof submissionId !== "string") {
      return res.status(400).json({ error: "submissionId is required" });
    }

    const subRef = db.collection("taskSubmissions").doc(submissionId);
    const awardedPoints = await db.runTransaction(async (tx) => {
      const subSnap = await tx.get(subRef);
      if (!subSnap.exists) throw new Error("Submission not found");
      const sub = subSnap.data();
      if (sub.userId !== req.user.uid) throw new Error("Ownership mismatch");
      if (sub.status !== "pending") throw new Error("Submission already processed");

      const taskSnap = await tx.get(db.collection("tasks").doc(sub.taskId));
      if (!taskSnap.exists || taskSnap.data().active !== true) {
        throw new Error("Task is not active");
      }
      const task = taskSnap.data();
      if (task.requiresApproval !== false) {
        throw new Error("This task requires admin approval before crediting points");
      }

      const points = Number(task.rewardPoints ?? task.reward_points ?? sub.rewardPoints ?? 0);
      if (points <= 0) throw new Error("Invalid task reward points");

      const txRef = db.collection("transactions").doc(`task_${sub.userId}_${sub.taskId}`);
      const existingTx = await tx.get(txRef);
      if (existingTx.exists) throw new Error("Duplicate reward blocked for this task");

      const walletRef = db.collection("wallets").doc(sub.userId);
      const walletSnap = await tx.get(walletRef);
      const current = walletSnap.exists
        ? walletSnap.data()
        : { availablePoints: 0, lifetimePoints: 0, earnedPoints: 0, redeemedPoints: 0 };

      tx.set(walletRef, {
        userId: sub.userId,
        availablePoints: (current.availablePoints || 0) + points,
        lifetimePoints: (current.lifetimePoints || 0) + points,
        earnedPoints: (current.earnedPoints || 0) + points,
        redeemedPoints: current.redeemedPoints || 0,
        updatedAt: FieldValue.serverTimestamp(),
      });

      tx.set(txRef, {
        userId: sub.userId,
        type: "credit",
        source: "task",
        points,
        referenceId: submissionId,
        title: `Task Completed: ${sub.taskTitle}`.slice(0, 160),
        status: "completed",
        createdAt: FieldValue.serverTimestamp(),
      });

      tx.update(subRef, {
        status: "approved",
        rewardPoints: points,
        reviewNote: "Auto-verified",
        updatedAt: FieldValue.serverTimestamp(),
      });

      return points;
    });

    return res.json({ ok: true, pointsAwarded: awardedPoints });
  } catch (err) {
    return res.status(400).json({ error: err.message });
  }
});

// 3. Admin Task Submission Approval & Atomic Reward Credit
app.post("/api/admin/tasks/review", requireAdmin, async (req, res) => {
  try {
    const { submissionId, decision, reviewNote } = req.body;
    if (!submissionId || !["approved", "rejected"].includes(decision)) {
      return res.status(400).json({ error: "Invalid submissionId or decision" });
    }

    const subRef = db.collection("taskSubmissions").doc(submissionId);
    const pointsAwarded = await db.runTransaction(async (tx) => {
      const subSnap = await tx.get(subRef);
      if (!subSnap.exists) throw new Error("Submission not found");
      const sub = subSnap.data();
      if (sub.status !== "pending") throw new Error("Submission already reviewed");

      const taskSnap = await tx.get(db.collection("tasks").doc(sub.taskId));
      const taskData = taskSnap.exists ? taskSnap.data() : {};
      const authoritativePoints = Number(
        taskData.rewardPoints ?? taskData.reward_points ?? sub.rewardPoints ?? 0
      );

      const txRef = db.collection("transactions").doc(`task_${sub.userId}_${sub.taskId}`);
      const existingTx = await tx.get(txRef);
      const walletRef = db.collection("wallets").doc(sub.userId);
      const walletSnap = await tx.get(walletRef);

      if (decision === "approved") {
        if (existingTx.exists) {
          throw new Error("Duplicate reward blocked: task already rewarded");
        }
        if (authoritativePoints <= 0) {
          throw new Error("Configured task rewardPoints must be positive");
        }
        const current = walletSnap.exists
          ? walletSnap.data()
          : { availablePoints: 0, lifetimePoints: 0, earnedPoints: 0, redeemedPoints: 0 };

        tx.set(walletRef, {
          userId: sub.userId,
          availablePoints: (current.availablePoints || 0) + authoritativePoints,
          lifetimePoints: (current.lifetimePoints || 0) + authoritativePoints,
          earnedPoints: (current.earnedPoints || 0) + authoritativePoints,
          redeemedPoints: current.redeemedPoints || 0,
          updatedAt: FieldValue.serverTimestamp(),
        });

        tx.set(txRef, {
          userId: sub.userId,
          type: "credit",
          source: "task",
          points: authoritativePoints,
          referenceId: submissionId,
          title: `Task Approved: ${sub.taskTitle}`.slice(0, 160),
          status: "completed",
          createdAt: FieldValue.serverTimestamp(),
        });

        tx.set(db.collection("notifications").doc(), {
          userId: sub.userId,
          title: `Task Approved (+${authoritativePoints} PTS)`.slice(0, 120),
          body: `Your proof for "${sub.taskTitle}" was approved and ${authoritativePoints} PTS were added to your wallet.`.slice(0, 500),
          category: "task",
          read: false,
          createdAt: FieldValue.serverTimestamp(),
          updatedAt: FieldValue.serverTimestamp(),
        });
      } else {
        tx.set(db.collection("notifications").doc(), {
          userId: sub.userId,
          title: "Task Proof Rejected",
          body: `"${sub.taskTitle}" was rejected: ${String(reviewNote || "Insufficient proof")}`.slice(0, 500),
          category: "task",
          read: false,
          createdAt: FieldValue.serverTimestamp(),
          updatedAt: FieldValue.serverTimestamp(),
        });
      }

      tx.update(subRef, {
        status: decision,
        rewardPoints: authoritativePoints,
        reviewNote: String(reviewNote || "").slice(0, 300),
        updatedAt: FieldValue.serverTimestamp(),
      });

      return decision === "approved" ? authoritativePoints : 0;
    });

    await db.collection("adminLogs").add({
      adminUid: req.user.uid,
      action: `TASK_${decision.toUpperCase()}`,
      targetPath: subRef.path,
      details: `${String(reviewNote || "")} (${pointsAwarded} PTS)`.trim(),
      createdAt: FieldValue.serverTimestamp(),
    });

    return res.json({ ok: true, decision, pointsAwarded });
  } catch (err) {
    return res.status(400).json({ error: err.message });
  }
});

function isExpiryDatePast(expiryDate) {
  const raw = typeof expiryDate === "string" ? expiryDate.trim() : "";
  if (!raw || raw.toLowerCase() === "no expiry") return false;
  if (!/^\d{4}-\d{2}-\d{2}$/.test(raw)) return false;
  const todayUtc = new Date().toISOString().slice(0, 10);
  return raw < todayUtc;
}

// 4. Instant Server-Side Atomic Gift Card Redemption (assigns 1 unused real code & deducts points atomically)
app.post("/api/redemptions/redeem", requireAuth, async (req, res) => {
  try {
    const { cardId, recipientEmail } = req.body;
    const cleanEmail = typeof recipientEmail === "string" ? recipientEmail.trim() : "";
    if (!cardId || typeof cardId !== "string" || cardId.length > 128) {
      return res.status(400).json({ error: "Invalid cardId" });
    }
    if (cleanEmail.length < 3 || cleanEmail.length > 120 || !cleanEmail.includes("@")) {
      return res.status(400).json({ error: "Valid recipient email required" });
    }

    const redRef = db.collection("redemptions").doc();
    const result = await db.runTransaction(async (tx) => {
      const cardRef = db.collection("giftCards").doc(cardId);
      const cardSnap = await tx.get(cardRef);
      if (!cardSnap.exists || cardSnap.data().active !== true) {
        throw new Error("Gift card is currently unavailable");
      }
      const card = cardSnap.data();
      if (isExpiryDatePast(card.expiryDate)) {
        throw new Error("This gift card has expired");
      }
      if (Number(card.stockCount || 0) <= 0) {
        throw new Error("Gift Card Out of Stock");
      }

      const codesSnap = await tx.get(
        db.collection("giftCardCodes")
          .where("cardId", "==", cardId)
          .where("status", "==", "available")
          .limit(10)
      );
      const validCodeDoc = codesSnap.docs.find((d) => !isExpiryDatePast(d.data().expiryDate));
      if (!validCodeDoc) {
        throw new Error("Gift Card Out of Stock");
      }
      const codeData = validCodeDoc.data();
      if (!codeData.code || String(codeData.code).trim().length < 4) {
        throw new Error("Gift Card Out of Stock");
      }

      const walletRef = db.collection("wallets").doc(req.user.uid);
      const walletSnap = await tx.get(walletRef);
      const w = walletSnap.exists
        ? walletSnap.data()
        : { availablePoints: 0, lifetimePoints: 0, earnedPoints: 0, redeemedPoints: 0 };
      const cost = Number(card.requiredPoints || 0);
      if (cost < 10) throw new Error("Invalid gift card point requirement");
      if (Number(w.availablePoints || 0) < cost) {
        throw new Error(`Insufficient wallet points (${w.availablePoints || 0} available, ${cost} required)`);
      }

      // Claim unused code atomically so no duplicate assignment is possible
      tx.update(validCodeDoc.ref, {
        status: "assigned",
        assignedToUserId: req.user.uid,
        assignedRedemptionId: redRef.id,
        assignedAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });

      tx.update(cardRef, {
        stockCount: Math.max(0, Number(card.stockCount || 1) - 1),
        updatedAt: FieldValue.serverTimestamp(),
      });

      tx.set(walletRef, {
        userId: req.user.uid,
        availablePoints: Number(w.availablePoints || 0) - cost,
        lifetimePoints: Number(w.lifetimePoints || 0),
        earnedPoints: Number(w.earnedPoints || 0),
        redeemedPoints: Number(w.redeemedPoints || 0) + cost,
        updatedAt: FieldValue.serverTimestamp(),
      });

      tx.set(db.collection("transactions").doc(`red_${redRef.id}`), {
        userId: req.user.uid,
        type: "debit",
        source: "redemption",
        points: cost,
        referenceId: redRef.id,
        title: `${card.brand} ${card.denominationLabel}`.slice(0, 160),
        status: "completed",
        createdAt: FieldValue.serverTimestamp(),
      });

      const redDoc = {
        userId: req.user.uid,
        cardId,
        giftCardName: String(card.title || "").slice(0, 100),
        brand: String(card.brand || "").slice(0, 60),
        denominationLabel: String(card.denominationLabel || "").slice(0, 40),
        pointsCost: cost,
        recipientEmail: cleanEmail,
        status: "delivered",
        assignedCode: String(codeData.code).trim(),
        assignedCodeId: validCodeDoc.id,
        fulfillmentNote: "Verified real code delivered",
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      };
      const codeExpiry = (codeData.expiryDate || card.expiryDate || "").trim();
      if (codeExpiry) redDoc.expiryDate = codeExpiry.slice(0, 40);
      tx.set(redRef, redDoc);

      tx.set(db.collection("notifications").doc(), {
        userId: req.user.uid,
        title: "Gift Card Redeemed",
        body: `Your ${card.brand} ${card.denominationLabel} gift card code is ready in My Redemptions.`.slice(0, 500),
        category: "redemption",
        read: false,
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });

      return { redemptionId: redRef.id, codeId: validCodeDoc.id };
    });

    return res.json({ ok: true, status: "delivered", redemptionId: result.redemptionId });
  } catch (err) {
    const statusCode = err.message === "Gift Card Out of Stock" ? 409 : 400;
    return res.status(statusCode).json({ error: err.message });
  }
});

// 5. Admin Atomic Gift Card Redemption Fulfillment
app.post("/api/admin/redemptions/fulfill", requireAdmin, async (req, res) => {
  try {
    const { redemptionId, status, fulfillmentNote } = req.body;
    if (!redemptionId || !["rejected", "delivered"].includes(status)) {
      return res.status(400).json({ error: "Invalid parameters (use delivered or rejected)" });
    }

    const redRef = db.collection("redemptions").doc(redemptionId);
    const outcome = await db.runTransaction(async (tx) => {
      const redSnap = await tx.get(redRef);
      if (!redSnap.exists) throw new Error("Redemption not found");
      const red = redSnap.data();
      if (red.status !== "pending") {
        throw new Error(`Redemption already processed (${red.status})`);
      }

      if (status === "rejected") {
        tx.update(redRef, {
          status: "rejected",
          fulfillmentNote: String(fulfillmentNote || "Rejected by admin").slice(0, 300),
          updatedAt: FieldValue.serverTimestamp(),
        });
        tx.set(db.collection("notifications").doc(), {
          userId: red.userId,
          title: "Redemption Rejected",
          body: `${red.brand} ${red.denominationLabel} request was rejected. No points were deducted.`.slice(0, 500),
          category: "redemption",
          read: false,
          createdAt: FieldValue.serverTimestamp(),
          updatedAt: FieldValue.serverTimestamp(),
        });
        return { decision: "rejected" };
      }

      const codesSnap = await tx.get(
        db.collection("giftCardCodes")
          .where("cardId", "==", red.cardId)
          .where("status", "==", "available")
          .limit(10)
      );
      const validCodeDoc = codesSnap.docs.find((d) => !isExpiryDatePast(d.data().expiryDate));
      if (!validCodeDoc) {
        throw new Error("Gift Card Out of Stock");
      }
      const codeData = validCodeDoc.data();
      if (!codeData.code || String(codeData.code).trim().length < 4) {
        throw new Error("Gift Card Out of Stock");
      }

      const txRef = db.collection("transactions").doc(`red_${redemptionId}`);
      const existingTx = await tx.get(txRef);
      if (existingTx.exists) {
        throw new Error("Duplicate redemption transaction blocked");
      }

      const walletRef = db.collection("wallets").doc(red.userId);
      const walletSnap = await tx.get(walletRef);
      const w = walletSnap.exists
        ? walletSnap.data()
        : { availablePoints: 0, lifetimePoints: 0, earnedPoints: 0, redeemedPoints: 0 };
      const cost = Number(red.pointsCost || 0);
      if (Number(w.availablePoints || 0) < cost) {
        throw new Error("Insufficient server-authoritative wallet balance");
      }

      const cardRef = db.collection("giftCards").doc(red.cardId);
      const cardSnap = await tx.get(cardRef);

      tx.update(validCodeDoc.ref, {
        status: "assigned",
        assignedToUserId: red.userId,
        assignedRedemptionId: redemptionId,
        assignedAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });

      tx.set(walletRef, {
        userId: red.userId,
        availablePoints: Number(w.availablePoints || 0) - cost,
        lifetimePoints: Number(w.lifetimePoints || 0),
        earnedPoints: Number(w.earnedPoints || 0),
        redeemedPoints: Number(w.redeemedPoints || 0) + cost,
        updatedAt: FieldValue.serverTimestamp(),
      });

      tx.set(txRef, {
        userId: red.userId,
        type: "debit",
        source: "redemption",
        points: cost,
        referenceId: redemptionId,
        title: `${red.brand} ${red.denominationLabel}`.slice(0, 160),
        status: "completed",
        createdAt: FieldValue.serverTimestamp(),
      });

      if (cardSnap.exists) {
        tx.update(cardRef, {
          stockCount: Math.max(0, Number(cardSnap.data().stockCount || 1) - 1),
          updatedAt: FieldValue.serverTimestamp(),
        });
      }

      const redUpdate = {
        status: "delivered",
        assignedCode: String(codeData.code).trim(),
        assignedCodeId: validCodeDoc.id,
        fulfillmentNote: String(fulfillmentNote || "Gift card code delivered").slice(0, 300),
        updatedAt: FieldValue.serverTimestamp(),
      };
      if (codeData.expiryDate) {
        redUpdate.expiryDate = String(codeData.expiryDate).slice(0, 40);
      }
      tx.update(redRef, redUpdate);

      tx.set(db.collection("notifications").doc(), {
        userId: red.userId,
        title: "Gift Card Delivered",
        body: `Your ${red.brand} ${red.denominationLabel} gift card code is ready in My Redemptions.`.slice(0, 500),
        category: "redemption",
        read: false,
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });

      return { decision: "delivered", codeId: validCodeDoc.id };
    });

    await db.collection("adminLogs").add({
      adminUid: req.user.uid,
      action: outcome.decision === "delivered" ? "DELIVER_REDEMPTION" : "REJECT_REDEMPTION",
      targetPath: redRef.path,
      details: outcome.decision === "delivered" ? `Assigned codeId=${outcome.codeId}` : "Rejected redemption",
      createdAt: FieldValue.serverTimestamp(),
    });

    return res.json({ ok: true, status });
  } catch (err) {
    const statusCode = err.message === "Gift Card Out of Stock" ? 409 : 400;
    return res.status(statusCode).json({ error: err.message });
  }
});

const port = process.env.PORT || 8081;
app.listen(port, () => {
  console.log(`EarnKaro authoritative backend listening on port ${port}`);
});

