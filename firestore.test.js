const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_101";
const BOB_UID = "bob_uid_202";
const ADMIN_EMAIL = "kmdsufiyan6754@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("wallets").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("tasks").where("active", "==", true).get());
  await assertFails(unauthDb.collection("giftCards").where("active", "==", true).get());
  await assertFails(unauthDb.collection("giftCardCodes").get());
  await assertFails(unauthDb.collection("transactions").where("userId", "==", ALICE_UID).get());
});

test("User profile create, partial update, and tamper protection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      referralCode: "EKALICE1",
      status: "active",
      language: "en",
      themeMode: "dark",
      deletionRequested: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update of allowed fields succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      language: "hi",
      themeMode: "light",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cannot escalate status or mutate referralCode or createdAt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      status: "suspended",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      referralCode: "HACKED99",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost field rejected
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      email: "bob@example.com",
      referralCode: "EKBOB202",
      status: "active",
      language: "en",
      themeMode: "dark",
      deletionRequested: false,
      isAdmin: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob cannot read Alice's PII profile
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
});

test("Wallets and transactions are strictly server-authoritative", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      availablePoints: 500,
      lifetimePoints: 750,
      earnedPoints: 750,
      redeemedPoints: 250,
      updatedAt: new Date(Date.now() - 3000),
    });
    await db.collection("transactions").doc("tx_1").set({
      userId: ALICE_UID,
      type: "credit",
      source: "quiz",
      points: 50,
      referenceId: "quiz_1",
      title: "Daily Quiz Bonus",
      status: "completed",
      createdAt: new Date(Date.now() - 3000),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Owner can read own wallet and filtered transactions
  await assertSucceeds(aliceDb.collection("wallets").doc(ALICE_UID).get());
  await assertSucceeds(aliceDb.collection("transactions").where("userId", "==", ALICE_UID).get());

  // Unfiltered transactions list fails; cross-user read fails
  await assertFails(aliceDb.collection("transactions").get());
  await assertFails(bobDb.collection("wallets").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("transactions").where("userId", "==", ALICE_UID).get());

  // Even owner cannot write/update wallet or transactions
  await assertFails(
    aliceDb.collection("wallets").doc(ALICE_UID).update({
      availablePoints: 999999,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("transactions").doc("tx_fake").set({
      userId: ALICE_UID,
      type: "credit",
      source: "task",
      points: 10000,
      referenceId: "fake",
      title: "Fake Credit",
      status: "completed",
      createdAt: new Date(Date.now() - 1000),
    })
  );
});

test("Tasks, taskSubmissions, quizzes, quizAttempts, adRewards, referrals, giftCards, and redemptions", async () => {
  const past = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("tasks").doc("task_1").set({
      title: "Complete Profile Survey",
      description: "Share your preferences",
      instructions: "Complete and submit screenshot",
      category: "survey",
      rewardPoints: 100,
      active: true,
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("quizzes").doc("quiz_1").set({
      title: "FinTech Basics",
      category: "Finance",
      description: "Test your digital finance knowledge",
      rewardPoints: 50,
      timeLimitSeconds: 60,
      active: true,
      questions: [{ prompt: "2+2?", options: ["3", "4"], correctIndex: 1 }],
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("giftCards").doc("card_1").set({
      brand: "Amazon",
      title: "Amazon Pay Gift Card",
      denominationLabel: "₹100",
      requiredPoints: 1000,
      stockCount: 10,
      active: true,
      createdAt: past,
      updatedAt: past,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Filtered catalog queries succeed; unfiltered fail
  await assertSucceeds(aliceDb.collection("tasks").where("active", "==", true).get());
  await assertFails(aliceDb.collection("tasks").get());
  await assertSucceeds(aliceDb.collection("quizzes").where("active", "==", true).get());
  await assertFails(aliceDb.collection("quizzes").get());
  await assertSucceeds(aliceDb.collection("giftCards").where("active", "==", true).get());
  await assertFails(aliceDb.collection("giftCards").get());

  // Task submission succeeds only with status == 'pending' and existing task
  await assertSucceeds(
    aliceDb.collection("taskSubmissions").doc("sub_1").set({
      userId: ALICE_UID,
      taskId: "task_1",
      taskTitle: "Complete Profile Survey",
      proofNote: "Completed all 5 questions",
      rewardPoints: 100,
      status: "pending",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Reject pre-approved submission
  await assertFails(
    aliceDb.collection("taskSubmissions").doc("sub_bad").set({
      userId: ALICE_UID,
      taskId: "task_1",
      taskTitle: "Complete Profile Survey",
      proofNote: "Attempt auto approve",
      rewardPoints: 100,
      status: "approved",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Quiz attempt succeeds only with pointsAwarded == 0 and status == 'submitted'
  await assertSucceeds(
    aliceDb.collection("quizAttempts").doc("qa_1").set({
      userId: ALICE_UID,
      quizId: "quiz_1",
      quizTitle: "FinTech Basics",
      selectedAnswers: [1],
      correctCount: 1,
      totalQuestions: 1,
      pointsAwarded: 0,
      status: "submitted",
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("quizAttempts").doc("qa_bad").set({
      userId: ALICE_UID,
      quizId: "quiz_1",
      quizTitle: "FinTech Basics",
      selectedAnswers: [1],
      correctCount: 1,
      totalQuestions: 1,
      pointsAwarded: 50,
      status: "credited",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Ad reward claim succeeds only with pending_ssv and 0 pointsAwarded
  await assertSucceeds(
    aliceDb.collection("adRewards").doc("ad_1").set({
      userId: ALICE_UID,
      adUnitId: "ca-app-pub-3940256099942544/5224354917",
      nonce: "nonce_abc12345",
      pointsAwarded: 0,
      status: "pending_ssv",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Referral: valid referral succeeds, self-referral fails
  await assertSucceeds(
    aliceDb.collection("referrals").doc("ref_1").set({
      referrerId: BOB_UID,
      referrerCode: "EKBOB202",
      referredUserId: ALICE_UID,
      referredEmail: "alice@example.com",
      rewardPoints: 0,
      status: "pending",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("referrals").doc("ref_self").set({
      referrerId: ALICE_UID,
      referrerCode: "EKALICE1",
      referredUserId: ALICE_UID,
      referredEmail: "alice@example.com",
      rewardPoints: 0,
      status: "pending",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Redemption request succeeds with status == 'pending'
  await assertSucceeds(
    aliceDb.collection("redemptions").doc("red_1").set({
      userId: ALICE_UID,
      cardId: "card_1",
      brand: "Amazon",
      denominationLabel: "₹100",
      pointsCost: 1000,
      recipientEmail: "alice@example.com",
      status: "pending",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("redemptions").doc("red_bad").set({
      userId: ALICE_UID,
      cardId: "card_1",
      brand: "Amazon",
      denominationLabel: "₹100",
      pointsCost: 1000,
      recipientEmail: "alice@example.com",
      status: "delivered",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Admin verification blocks unverified email spoofing and allows verified admin", async () => {
  const spoofedAdminDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();

  const verifiedAdminDb = testEnv.authenticatedContext("admin_uid", {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  const taskPayload = {
    title: "Verified Feedback Task",
    description: "Provide product feedback",
    instructions: "Submit screenshot of completed form",
    category: "survey",
    rewardPoints: 75,
    reward_points: 75,
    requiresApproval: true,
    active: true,
    createdAt: new Date(Date.now() - 1000),
    updatedAt: new Date(Date.now() - 1000),
  };

  await assertFails(spoofedAdminDb.collection("tasks").doc("task_admin").set(taskPayload));
  await assertSucceeds(verifiedAdminDb.collection("tasks").doc("task_admin").set(taskPayload));

  await assertSucceeds(
    verifiedAdminDb.collection("adminLogs").doc("log_1").set({
      adminUid: "admin_uid",
      action: "CREATE_TASK",
      targetPath: "tasks/task_admin",
      details: "Created Verified Feedback Task",
      createdAt: new Date(Date.now() - 500),
    })
  );

  // User cannot tamper with task rewardPoints during submission
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  await assertFails(
    aliceDb.collection("taskSubmissions").doc(`${ALICE_UID}_task_admin`).set({
      userId: ALICE_UID,
      taskId: "task_admin",
      taskTitle: "Verified Feedback Task",
      proofNote: "Completed task",
      rewardPoints: 9999,
      status: "pending",
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Valid submission with exact task rewardPoints succeeds
  await assertSucceeds(
    aliceDb.collection("taskSubmissions").doc(`${ALICE_UID}_task_admin`).set({
      userId: ALICE_UID,
      taskId: "task_admin",
      taskTitle: "Verified Feedback Task",
      proofNote: "Completed task honestly",
      rewardPoints: 75,
      status: "pending",
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // User cannot approve own pending submission or resubmit pending submission
  await assertFails(
    aliceDb.collection("taskSubmissions").doc(`${ALICE_UID}_task_admin`).update({
      proofNote: "Duplicate spam",
      status: "pending",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Verified admin can approve submission, credit wallet, and create immutable transaction
  await assertSucceeds(
    verifiedAdminDb.collection("taskSubmissions").doc(`${ALICE_UID}_task_admin`).update({
      status: "approved",
      reviewNote: "Verified",
      rewardPoints: 75,
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertSucceeds(
    verifiedAdminDb.collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      availablePoints: 75,
      lifetimePoints: 75,
      earnedPoints: 75,
      redeemedPoints: 0,
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertSucceeds(
    verifiedAdminDb.collection("transactions").doc(`task_${ALICE_UID}_task_admin`).set({
      userId: ALICE_UID,
      type: "credit",
      source: "task",
      points: 75,
      referenceId: `${ALICE_UID}_task_admin`,
      title: "Task Approved: Verified Feedback Task",
      status: "completed",
      createdAt: new Date(Date.now() - 200),
    })
  );

  // Even admin cannot mutate or delete an existing transaction
  await assertFails(
    verifiedAdminDb.collection("transactions").doc(`task_${ALICE_UID}_task_admin`).update({
      points: 5000,
    })
  );
  await assertFails(
    verifiedAdminDb.collection("transactions").doc(`task_${ALICE_UID}_task_admin`).delete()
  );
});

test("Gift card code vault isolation, out-of-stock guards, and atomic real-code assignment", async () => {
  const past = new Date(Date.now() - 2000);
  const adminDb = testEnv.authenticatedContext("admin_uid", {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  // Seed Alice's wallet with sufficient points
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      availablePoints: 2500,
      lifetimePoints: 2500,
      earnedPoints: 2500,
      redeemedPoints: 0,
      updatedAt: past,
    });
  });

  // 1. Admin creates an in-stock gift card + real code in a WriteBatch (validates existsAfter)
  const batch = adminDb.batch();
  const cardRef = adminDb.collection("giftCards").doc("gc_amazon_100");
  const codeRef = adminDb.collection("giftCardCodes").doc("code_real_1");
  const codeRef2 = adminDb.collection("giftCardCodes").doc("code_real_2");
  batch.set(cardRef, {
    brand: "Amazon",
    title: "Amazon Pay Gift Card",
    denominationLabel: "₹100",
    requiredPoints: 1000,
    stockCount: 2,
    expiryDate: "2027-12-31",
    active: true,
    createdAt: past,
    updatedAt: past,
  });
  batch.set(codeRef, {
    cardId: "gc_amazon_100",
    brand: "Amazon",
    giftCardName: "Amazon Pay Gift Card",
    code: "AMZN-REAL-9911-ABCD",
    expiryDate: "2027-12-31",
    status: "available",
    createdAt: past,
    updatedAt: past,
  });
  batch.set(codeRef2, {
    cardId: "gc_amazon_100",
    brand: "Amazon",
    giftCardName: "Amazon Pay Gift Card",
    code: "AMZN-REAL-9922-EFGH",
    expiryDate: "2027-12-31",
    status: "available",
    createdAt: past,
    updatedAt: past,
  });
  await assertSucceeds(batch.commit());

  // 2. Non-admin users cannot read, list, create, update, or delete giftCardCodes
  await assertFails(aliceDb.collection("giftCardCodes").doc("code_real_1").get());
  await assertFails(aliceDb.collection("giftCardCodes").where("cardId", "==", "gc_amazon_100").get());
  await assertFails(
    aliceDb.collection("giftCardCodes").doc("code_forged").set({
      cardId: "gc_amazon_100",
      brand: "Amazon",
      giftCardName: "Amazon Pay Gift Card",
      code: "FAKE-CODE-1234",
      status: "available",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(aliceDb.collection("giftCardCodes").doc("code_real_1").delete());

  // 3. Admin cannot create a standalone code for a non-existent cardId or pre-assigned status
  await assertFails(
    adminDb.collection("giftCardCodes").doc("code_orphan").set({
      cardId: "non_existent_card",
      brand: "Amazon",
      giftCardName: "Orphan Card",
      code: "ORPHAN-1234",
      status: "available",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    adminDb.collection("giftCardCodes").doc("code_preassigned").set({
      cardId: "gc_amazon_100",
      brand: "Amazon",
      giftCardName: "Amazon Pay Gift Card",
      code: "PRE-ASSIGNED-1234",
      status: "assigned",
      createdAt: past,
      updatedAt: past,
    })
  );

  // 4. Out-of-stock gift card cannot be redeemed by users
  await assertSucceeds(
    adminDb.collection("giftCards").doc("gc_oos").set({
      brand: "Flipkart",
      title: "Flipkart Voucher",
      denominationLabel: "₹50",
      requiredPoints: 500,
      stockCount: 0,
      active: true,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("redemptions").doc("red_oos").set({
      userId: ALICE_UID,
      cardId: "gc_oos",
      giftCardName: "Flipkart Voucher",
      brand: "Flipkart",
      denominationLabel: "₹50",
      pointsCost: 500,
      recipientEmail: "alice@example.com",
      status: "pending",
      createdAt: past,
      updatedAt: past,
    })
  );

  // 5. User cannot tamper with pointsCost or pre-fill assignedCode on redemption request
  await assertFails(
    aliceDb.collection("redemptions").doc("red_tamper_cost").set({
      userId: ALICE_UID,
      cardId: "gc_amazon_100",
      giftCardName: "Amazon Pay Gift Card",
      brand: "Amazon",
      denominationLabel: "₹100",
      pointsCost: 10,
      recipientEmail: "alice@example.com",
      status: "pending",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("redemptions").doc("red_tamper_code").set({
      userId: ALICE_UID,
      cardId: "gc_amazon_100",
      giftCardName: "Amazon Pay Gift Card",
      brand: "Amazon",
      denominationLabel: "₹100",
      pointsCost: 1000,
      recipientEmail: "alice@example.com",
      assignedCode: "SELF-ASSIGNED-1234",
      status: "pending",
      createdAt: past,
      updatedAt: past,
    })
  );

  // 6. Valid redemption request succeeds
  await assertSucceeds(
    aliceDb.collection("redemptions").doc("red_valid_1").set({
      userId: ALICE_UID,
      cardId: "gc_amazon_100",
      giftCardName: "Amazon Pay Gift Card",
      brand: "Amazon",
      denominationLabel: "₹100",
      pointsCost: 1000,
      recipientEmail: "alice@example.com",
      expiryDate: "2027-12-31",
      status: "pending",
      createdAt: past,
      updatedAt: past,
    })
  );

  // 7. Admin CANNOT mark redemption delivered without atomically transitioning giftCardCodes -> assigned
  const now = new Date(Date.now() - 500);
  await assertFails(
    adminDb.collection("redemptions").doc("red_valid_1").update({
      status: "delivered",
      assignedCode: "AMZN-REAL-9911-ABCD",
      assignedCodeId: "code_real_1",
      fulfillmentNote: "Non-atomic attempt",
      updatedAt: now,
    })
  );

  // 8. Atomic transaction/batch assigning real code, debiting wallet, decrementing stock, and creating ledger tx succeeds
  await assertSucceeds(
    adminDb.runTransaction(async (tx) => {
      const rRef = adminDb.collection("redemptions").doc("red_valid_1");
      const cRef = adminDb.collection("giftCardCodes").doc("code_real_1");
      const wRef = adminDb.collection("wallets").doc(ALICE_UID);
      const tRef = adminDb.collection("transactions").doc("red_red_valid_1");
      const gRef = adminDb.collection("giftCards").doc("gc_amazon_100");

      await tx.get(rRef);
      await tx.get(cRef);
      await tx.get(wRef);
      await tx.get(gRef);

      tx.update(cRef, {
        status: "assigned",
        assignedToUserId: ALICE_UID,
        assignedRedemptionId: "red_valid_1",
        assignedAt: now,
        updatedAt: now,
      });
      tx.set(wRef, {
        userId: ALICE_UID,
        availablePoints: 1500,
        lifetimePoints: 2500,
        earnedPoints: 2500,
        redeemedPoints: 1000,
        updatedAt: now,
      });
      tx.set(tRef, {
        userId: ALICE_UID,
        type: "debit",
        source: "redemption",
        points: 1000,
        referenceId: "red_valid_1",
        title: "Amazon ₹100",
        status: "completed",
        createdAt: now,
      });
      tx.update(gRef, {
        stockCount: 1,
        updatedAt: now,
      });
      tx.update(rRef, {
        status: "delivered",
        assignedCode: "AMZN-REAL-9911-ABCD",
        assignedCodeId: "code_real_1",
        expiryDate: "2027-12-31",
        fulfillmentNote: "Delivered real code",
        updatedAt: now,
      });
    })
  );

  // 9. Assigned code is permanently locked: cannot be updated, reused, or deleted; redemption cannot be deleted
  await assertFails(
    adminDb.collection("giftCardCodes").doc("code_real_1").update({
      status: "available",
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    adminDb.collection("giftCardCodes").doc("code_real_1").update({
      assignedToUserId: BOB_UID,
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(adminDb.collection("giftCardCodes").doc("code_real_1").delete());
  await assertFails(adminDb.collection("redemptions").doc("red_valid_1").delete());

  // 10. Unused ('available') code CAN be edited or deleted by admin, and pending redemption CAN be rejected cleanly
  await assertSucceeds(
    adminDb.collection("giftCardCodes").doc("code_real_2").update({
      code: "AMZN-REAL-9922-UPDATED",
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertSucceeds(adminDb.collection("giftCardCodes").doc("code_real_2").delete());

  await assertSucceeds(
    aliceDb.collection("redemptions").doc("red_reject_me").set({
      userId: ALICE_UID,
      cardId: "gc_amazon_100",
      giftCardName: "Amazon Pay Gift Card",
      brand: "Amazon",
      denominationLabel: "₹100",
      pointsCost: 1000,
      recipientEmail: "alice@example.com",
      status: "pending",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    adminDb.collection("redemptions").doc("red_reject_me").update({
      status: "rejected",
      fulfillmentNote: "Verification check failed",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("AppSettings supports dailyAdLimit=10000 for admins and blocks non-admins or out-of-range limits", async () => {
  const now = new Date(Date.now() - 1000);
  const adminDb = testEnv.authenticatedContext("admin_uid", {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  // Verified admin can configure dailyAdLimit = 10000
  await assertSucceeds(
    adminDb.collection("appSettings").doc("global").set({
      publicReadable: true,
      dailyAdLimit: 10000,
      dailyQuizLimit: 1,
      dailyReferralLimit: 10,
      referralRewardPoints: 100,
      adRewardPoints: 15,
      maintenanceMode: false,
      updatedAt: now,
    })
  );

  // Regular user can read public settings but cannot modify them
  await assertSucceeds(aliceDb.collection("appSettings").where("publicReadable", "==", true).get());
  await assertFails(
    aliceDb.collection("appSettings").doc("global").update({
      dailyAdLimit: 99999,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Out-of-bounds dailyAdLimit (> 100000 or < 0) rejected even for admin
  await assertFails(
    adminDb.collection("appSettings").doc("global").set({
      publicReadable: true,
      dailyAdLimit: 100001,
      dailyQuizLimit: 1,
      dailyReferralLimit: 10,
      referralRewardPoints: 100,
      adRewardPoints: 15,
      maintenanceMode: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});



