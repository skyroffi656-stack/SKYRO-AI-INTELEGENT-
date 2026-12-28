const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_skyro_123";
const BOB_UID = "bob_skyro_456";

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

function validProfile(uid, ts) {
  return {
    userId: uid,
    displayName: "Alice",
    email: "alice@example.com",
    preferredLanguage: "en-IN",
    textModel: "gemini-4-hydrogen",
    imageModel: "gemini-nano-banana-2.1",
    autoSpeak: false,
    agentMode: true,
    autoBackup: true,
    trainingConsent: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users cannot read or write any SKYRO collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, ts)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("chats").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("backups").get());
});

test("User profile: owner create, partial update, reject spoof/ghost/future ts", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Create valid profile
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, created))
  );

  // Cross-user read/write blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Users collection list blocked
  await assertFails(aliceDb.collection("users").get());

  // Partial update allowed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "hi-IN",
      autoSpeak: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt mutation blocked
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Invalid model enum blocked
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      textModel: "gemini-1.5-pro",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost field blocked
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Future timestamp blocked
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).set(
      validProfile(BOB_UID, new Date(Date.now() + 60000))
    )
  );
});

test("Chats and messages: owner CRUD, empty list, cross-user denial, no @DocumentId field", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 10000);

  // Empty list succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chats").orderBy("updatedAt", "desc").get()
  );

  // Create chat (no `id` field)
  const chatRef = aliceDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_001");
  await assertSucceeds(
    chatRef.set({
      title: "Hinglish image edit",
      preview: "isko edit karo",
      messageCount: 1,
      pinned: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject extra `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_002").set({
      id: "chat_002",
      title: "Bad chat",
      preview: "",
      messageCount: 0,
      pinned: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Partial chat update
  await assertSucceeds(
    chatRef.update({
      preview: "Edited image ready",
      messageCount: 2,
      pinned: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Create user message & assistant message
  const msg1Ref = chatRef.collection("messages").doc("msg_001");
  await assertSucceeds(
    msg1Ref.set({
      role: "USER",
      text: "Namaste SKYRO, isko edit karo",
      attachmentType: "IMAGE",
      attachmentName: "photo.jpg",
      localMediaPath: "/data/user/0/app/files/media/photo.jpg",
      status: "COMPLETE",
      createdAt: ts,
    })
  );

  const msg2Ref = chatRef.collection("messages").doc("msg_002");
  await assertSucceeds(
    msg2Ref.set({
      role: "ASSISTANT",
      text: "Edited image saved.",
      toolUsed: "EDIT_IMAGE",
      attachmentType: "EDITED_IMAGE",
      status: "COMPLETE",
      createdAt: new Date(Date.now() - 2000),
    })
  );

  // List messages ordered by createdAt
  await assertSucceeds(
    chatRef.collection("messages").orderBy("createdAt", "asc").get()
  );

  // Cross-user cannot read or write chats or messages
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("chats").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_001").collection("messages").get());

  // Cannot mutate message role
  await assertFails(
    msg1Ref.update({
      role: "ASSISTANT",
      text: "Tampered",
    })
  );

  // Update assistant text during streaming completion
  await assertSucceeds(
    msg2Ref.update({
      text: "Updated streaming reply",
      status: "COMPLETE",
    })
  );
});

test("Projects and backups: owner create/list/delete, backups immutable", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 10000);

  const projectRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1");
  await assertSucceeds(
    projectRef.set({
      title: "PDF Contract Summary",
      category: "DOCUMENT",
      summary: "Key clauses summarized in Hinglish.",
      sourceChatId: "chat_001",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").orderBy("updatedAt", "desc").get()
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").get()
  );

  const backupRef = aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("bkp_1");
  await assertSucceeds(
    backupRef.set({
      label: "Manual JSON Backup",
      backupType: "MANUAL",
      chatCount: 1,
      messageCount: 2,
      projectCount: 1,
      sizeBytes: 1024,
      checksum: "abc123def456",
      snapshotNotes: "All chats saved",
      createdAt: ts,
    })
  );

  // Backup records are immutable once created
  await assertFails(
    backupRef.update({
      label: "Tampered backup",
    })
  );

  // Owner can delete their own backup record
  await assertSucceeds(backupRef.delete());
});
