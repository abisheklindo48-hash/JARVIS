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

test("Unauthenticated user: cannot read or write tasks or command_logs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("tasks").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("command_logs").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_1").set({
      userId: ALICE_UID,
      title: "Unauthorized task",
      category: "WORK",
      priority: "HIGH",
      completed: false,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner: valid Kotlin-mirrored task create, toggle, full update, list, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const tasksRef = aliceDb.collection("users").doc(ALICE_UID).collection("tasks");

  // Create without optional fields or @DocumentId 'id'
  await assertSucceeds(
    tasksRef.doc("task_1").set({
      userId: ALICE_UID,
      title: "Review quarterly briefing",
      category: "WORK",
      priority: "HIGH",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Create with optional fields
  await assertSucceeds(
    tasksRef.doc("task_2").set({
      userId: ALICE_UID,
      title: "Evening run",
      notes: "5km along river trail",
      category: "HEALTH",
      priority: "MEDIUM",
      completed: false,
      dueTimeText: "Today 6:30 PM",
      createdAt: created,
      updatedAt: created,
    })
  );

  // List query matching repository
  await assertSucceeds(tasksRef.orderBy("createdAt", "desc").get());

  // Toggle completed action
  await assertSucceeds(
    tasksRef.doc("task_1").update({
      completed: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Full edit action preserving createdAt and userId
  await assertSucceeds(
    tasksRef.doc("task_1").update({
      title: "Review Q4 briefing deck",
      notes: "Focus on telemetry slides",
      category: "WORK",
      priority: "MEDIUM",
      completed: true,
      dueTimeText: "Tomorrow 9:00 AM",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Delete own task
  await assertSucceeds(tasksRef.doc("task_2").delete());
});

test("Security bounds: reject ghost fields, @DocumentId id, future timestamps, invalid enums, and immutable mutations", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const tasksRef = aliceDb.collection("users").doc(ALICE_UID).collection("tasks");

  await assertSucceeds(
    tasksRef.doc("task_valid").set({
      userId: ALICE_UID,
      title: "Valid task",
      category: "GENERAL",
      priority: "LOW",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject ghost field / @DocumentId id
  await assertFails(
    tasksRef.doc("task_bad_id").set({
      id: "task_bad_id",
      userId: ALICE_UID,
      title: "Has id field",
      category: "GENERAL",
      priority: "LOW",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject invalid priority enum
  await assertFails(
    tasksRef.doc("task_bad_enum").set({
      userId: ALICE_UID,
      title: "Bad priority",
      category: "GENERAL",
      priority: "URGENT",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject tampered future timestamp
  await assertFails(
    tasksRef.doc("task_future").set({
      userId: ALICE_UID,
      title: "Future task",
      category: "GENERAL",
      priority: "LOW",
      completed: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    tasksRef.doc("task_valid").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject userId spoofing on create
  await assertFails(
    tasksRef.doc("task_spoof").set({
      userId: BOB_UID,
      title: "Spoofed",
      category: "WORK",
      priority: "HIGH",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Cross-user isolation: Alice cannot read, list, update, or delete Bob's tasks or logs", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc(BOB_UID).collection("tasks").doc("bob_task").set({
      userId: BOB_UID,
      title: "Bob private task",
      category: "PERSONAL",
      priority: "HIGH",
      completed: false,
      createdAt: new Date(Date.now() - 10000),
      updatedAt: new Date(Date.now() - 10000),
    });
    await db.collection("users").doc(BOB_UID).collection("command_logs").doc("bob_log").set({
      userId: BOB_UID,
      transcript: "Turn on flashlight",
      reply: "Flashlight enabled.",
      actionSummary: "Flashlight ON",
      createdAt: new Date(Date.now() - 10000),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("tasks").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("tasks").doc("bob_task").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("tasks").doc("bob_task").update({
      completed: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("tasks").doc("bob_task").delete());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("command_logs").get());
});

test("Command logs: owner can create, list, delete; updates are forbidden", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const logsRef = aliceDb.collection("users").doc(ALICE_UID).collection("command_logs");
  const created = new Date(Date.now() - 1000);

  await assertSucceeds(
    logsRef.doc("log_1").set({
      userId: ALICE_UID,
      transcript: "Set brightness to 75 percent and add task Call Alex",
      reply: "Brightness set to 75% and I've added Call Alex to your daily tasks.",
      actionSummary: "Brightness 75% • Added task 'Call Alex'",
      createdAt: created,
    })
  );

  await assertSucceeds(logsRef.orderBy("createdAt", "desc").get());
  await assertFails(logsRef.doc("log_1").update({ reply: "Tampered" }));
  await assertSucceeds(logsRef.doc("log_1").delete());
});
