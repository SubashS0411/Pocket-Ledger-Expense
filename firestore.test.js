const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

function sampleExpensePayload(uid, nowMs) {
  const past = new Date(nowMs - 2000);
  return {
    userId: uid,
    amountPaise: 4500,
    categoryId: "cat_food",
    subcategoryId: "sub_lunch",
    spentAtEpochMillis: nowMs - 5000,
    timeZoneId: "Asia/Kolkata",
    createdAtEpochMillis: nowMs - 5000,
    updatedAtEpochMillis: nowMs - 5000,
    paymentMethod: "UPI",
    description: "Campus canteen lunch",
    createdAt: past,
    updatedAt: past,
  };
}

test("Unauthenticated user cannot read or write any user collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("expenses").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_1")
      .set(sampleExpensePayload(ALICE_UID, Date.now()))
  );
});

test("Owner can create, update, list, and delete valid expenses", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const nowMs = Date.now();
  const ref = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("expenses")
    .doc("exp_1");

  await assertSucceeds(ref.set(sampleExpensePayload(ALICE_UID, nowMs)));
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").get()
  );
  await assertSucceeds(
    ref.update({
      amountPaise: 5500,
      description: "Updated canteen lunch",
      updatedAtEpochMillis: nowMs,
      updatedAt: new Date(nowMs - 1000),
    })
  );
  // Reject immutable createdAt mutation
  await assertFails(
    ref.update({
      createdAt: new Date(nowMs - 500),
      updatedAt: new Date(nowMs - 500),
    })
  );
  // Reject ghost/extra field including 'id'
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_2")
      .set({
        ...sampleExpensePayload(ALICE_UID, nowMs),
        id: "exp_2",
      })
  );
  // Reject non-positive amount
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_3")
      .set({
        ...sampleExpensePayload(ALICE_UID, nowMs),
        amountPaise: 0,
      })
  );
  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_4")
      .set({
        ...sampleExpensePayload(ALICE_UID, nowMs),
        updatedAt: new Date(nowMs + 60000),
      })
  );

  await assertSucceeds(ref.delete());
});

test("Cross-user read and write access is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("expenses")
      .doc("bob_exp_1")
      .set(sampleExpensePayload(BOB_UID, Date.now()));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("expenses")
      .doc("bob_exp_1")
      .get()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("expenses").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("expenses")
      .doc("bob_exp_1")
      .update({ amountPaise: 100 })
  );
});

test("Owner can manage categories, budgets, and templates with valid schema", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const nowMs = Date.now();
  const past = new Date(nowMs - 2000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("categories")
      .doc("custom_coffee")
      .set({
        userId: ALICE_UID,
        name: "Coffee",
        icon: "cafe",
        categoryType: "SUBCATEGORY",
        parentCategoryId: "cat_other",
        defaultCategory: false,
        archived: false,
        createdAt: past,
        updatedAt: past,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("budgets")
      .doc("bud_2026_12")
      .set({
        userId: ALICE_UID,
        year: 2026,
        month: 12,
        budgetAmountPaise: 500000,
        createdAtEpochMillis: nowMs - 5000,
        updatedAtEpochMillis: nowMs - 5000,
        createdAt: past,
        updatedAt: past,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("templates")
      .doc("tpl_bus")
      .set({
        userId: ALICE_UID,
        templateName: "Morning Bus",
        categoryId: "cat_transport",
        subcategoryId: "sub_morning_bus",
        defaultAmountPaise: 2000,
        paymentMethod: "Cash",
        startingLocation: "Hostel",
        destination: "College",
        createdAtEpochMillis: nowMs - 5000,
        createdAt: past,
        updatedAt: past,
      })
  );

  // Reject invalid month on budget
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("budgets")
      .doc("bud_bad")
      .set({
        userId: ALICE_UID,
        year: 2026,
        month: 13,
        budgetAmountPaise: 500000,
        createdAtEpochMillis: nowMs - 5000,
        updatedAtEpochMillis: nowMs - 5000,
        createdAt: past,
        updatedAt: past,
      })
  );
});
