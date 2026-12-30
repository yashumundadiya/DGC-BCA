const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "yashu_admin_uid";
const ADMIN_EMAIL = "yashumundadiya@gmail.com";
const STUDENT_UID = "student_alice_123";
const STUDENT_EMAIL = "alice@dgcgurugram.edu";
const OTHER_UID = "student_bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function adminContext() {
  return testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  });
}

function studentContext(uid = STUDENT_UID, email = STUDENT_EMAIL) {
  return testEnv.authenticatedContext(uid, {
    email,
    email_verified: true,
  });
}

function validUserPayload(uid, email, role = "STUDENT", status = "ACTIVE") {
  const now = new Date(Date.now() - 1000);
  return {
    userId: uid,
    displayName: "Test User",
    email,
    photoUrl: "",
    role,
    accountStatus: status,
    statusReason: "",
    downloadCount: 0,
    appVersion: "1.0.0",
    deviceModel: "Pixel 8",
    lastLoginAt: now,
    createdAt: now,
    updatedAt: now,
  };
}

function validMaterialPayload(adminUid, published = true) {
  const now = new Date(Date.now() - 1000);
  return {
    title: "DBMS Question Paper 2024",
    fileName: "dbms_2024.pdf",
    description: "End semester paper",
    fileType: "PDF",
    mimeType: "application/pdf",
    semester: 3,
    subject: "DBMS",
    category: "Previous Year Question Papers",
    academicYear: "2024-25",
    folderId: "",
    fileSizeBytes: 120000,
    storageMode: "FIRESTORE_CHUNKS",
    chunkCount: 1,
    externalUrl: "",
    published,
    downloadCount: 0,
    uploadedBy: adminUid,
    uploadDateLabel: "30 Dec 2026",
    createdAt: now,
    updatedAt: now,
  };
}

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write protected collections", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("materials").where("published", "==", true).get());
  await assertFails(db.collection("users").doc(STUDENT_UID).get());
  await assertFails(db.collection("appConfig").doc("global").get());
  await assertFails(db.collection("loginLogs").get());
});

test("Admin email spoofing with email_verified=false is denied", async () => {
  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();
  await assertFails(spoofDb.collection("materials").doc("mat_1").set(validMaterialPayload("spoof_uid")));
  await assertFails(spoofDb.collection("users").get());
});

test("Student can create own active profile, cannot escalate role or block self", async () => {
  const aliceDb = studentContext().firestore();
  await assertSucceeds(
    aliceDb.collection("users").doc(STUDENT_UID).set(validUserPayload(STUDENT_UID, STUDENT_EMAIL))
  );

  // Cannot escalate role on create
  await assertFails(
    studentContext(OTHER_UID, "bob@example.com").firestore()
      .collection("users").doc(OTHER_UID)
      .set(validUserPayload(OTHER_UID, "bob@example.com", "ADMIN", "ACTIVE"))
  );

  // Cannot read another user's profile
  await assertFails(aliceDb.collection("users").doc(OTHER_UID).get());

  // Cannot list users collection
  await assertFails(aliceDb.collection("users").get());

  // Cannot change accountStatus or role on update
  await assertFails(
    aliceDb.collection("users").doc(STUDENT_UID).update({
      role: "ADMIN",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(STUDENT_UID).update({
      accountStatus: "BLOCKED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Admin uploads material and chunk; active student reads & increments downloadCount; blocked student denied", async () => {
  const adminDb = adminContext().firestore();
  const aliceDb = studentContext().firestore();
  const bobDb = studentContext(OTHER_UID, "bob@dgcgurugram.edu").firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(aliceDb.collection("users").doc(STUDENT_UID).set(validUserPayload(STUDENT_UID, STUDENT_EMAIL)));
  await assertSucceeds(bobDb.collection("users").doc(OTHER_UID).set(validUserPayload(OTHER_UID, "bob@dgcgurugram.edu")));

  // Admin uploads published material & chunk
  await assertSucceeds(adminDb.collection("materials").doc("mat_1").set(validMaterialPayload(ADMIN_UID, true)));
  await assertSucceeds(adminDb.collection("materials").doc("mat_1").collection("chunks").doc("0").set({
    index: 0,
    dataBase64: "JVBERi0xLjQK",
    createdAt: now,
  }));
  // Admin uploads unpublished draft
  await assertSucceeds(adminDb.collection("materials").doc("mat_draft").set(validMaterialPayload(ADMIN_UID, false)));

  // Active student can list published materials (matching Kotlin query) and get chunks
  await assertSucceeds(aliceDb.collection("materials").where("published", "==", true).get());
  await assertSucceeds(aliceDb.collection("materials").doc("mat_1").get());
  await assertSucceeds(aliceDb.collection("materials").doc("mat_1").collection("chunks").doc("0").get());
  await assertSucceeds(aliceDb.collection("materials").doc("mat_1").update({ downloadCount: 1 }));

  // Student CANNOT list unfiltered materials, read drafts, or mutate/delete files
  await assertFails(aliceDb.collection("materials").get());
  await assertFails(aliceDb.collection("materials").doc("mat_draft").get());
  await assertFails(aliceDb.collection("materials").doc("mat_1").update({ title: "Hacked" }));
  await assertFails(aliceDb.collection("materials").doc("mat_1").delete());

  // Admin blocks Bob and records audit log
  await assertSucceeds(adminDb.collection("users").doc(OTHER_UID).update({
    accountStatus: "BLOCKED",
    statusReason: "Policy violation",
    updatedAt: new Date(Date.now() - 500),
  }));
  await assertSucceeds(adminDb.collection("blockingHistory").doc("audit_1").set({
    targetUserId: OTHER_UID,
    targetEmail: "bob@dgcgurugram.edu",
    targetName: "Bob",
    action: "BLOCK",
    reason: "Policy violation",
    previousStatus: "ACTIVE",
    newStatus: "BLOCKED",
    adminEmail: ADMIN_EMAIL,
    performedAt: new Date(Date.now() - 500),
  }));

  // Blocked Bob cannot fetch file doc, chunk, or increment downloads
  await assertFails(bobDb.collection("materials").doc("mat_1").get());
  await assertFails(bobDb.collection("materials").doc("mat_1").collection("chunks").doc("0").get());
  await assertFails(bobDb.collection("materials").doc("mat_1").update({ downloadCount: 2 }));
  await assertFails(bobDb.collection("users").doc(OTHER_UID).update({
    accountStatus: "ACTIVE",
    updatedAt: new Date(Date.now() - 200),
  }));
});

test("App config & version control restricted to verified Admin", async () => {
  const adminDb = adminContext().firestore();
  const aliceDb = studentContext().firestore();
  const now = new Date(Date.now() - 1000);

  const cfg = {
    latestVersion: "1.1.0",
    minSupportedVersion: "1.1.0",
    releaseDateLabel: "30 Dec 2026",
    updateTitle: "NEW UPDATE AVAILABLE",
    updateDescription: "Security update",
    releaseNotes: "Fixes",
    mandatoryUpdate: true,
    updateUrl: "https://play.google.com/store/apps/details?id=com.aistudio.dgcbca.krmvqt",
    maintenanceMode: false,
    maintenanceMessage: "Maintenance soon",
    maintenanceEta: "",
    adMobEnabled: false,
    updatedBy: ADMIN_EMAIL,
    updatedAt: now,
  };

  await assertSucceeds(adminDb.collection("appConfig").doc("global").set(cfg));
  await assertSucceeds(aliceDb.collection("appConfig").doc("global").get());
  await assertFails(aliceDb.collection("appConfig").doc("global").update({ mandatoryUpdate: false, updatedAt: now }));
  await assertFails(aliceDb.collection("appConfig").doc("global").update({ latestVersion: "1.0.0", updatedAt: now }));
});

test("Login logs are write-own for students and read-only for Admin", async () => {
  const adminDb = adminContext().firestore();
  const aliceDb = studentContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(aliceDb.collection("loginLogs").doc("log_1").set({
    userId: STUDENT_UID,
    userName: "Alice",
    userEmail: STUDENT_EMAIL,
    loginStatus: "SUCCESS",
    deviceInfo: "Pixel 8",
    appVersion: "1.0.0",
    loginAt: now,
  }));

  await assertFails(aliceDb.collection("loginLogs").get());
  await assertSucceeds(adminDb.collection("loginLogs").get());
});

test("Large files up to 500 MB (5/25/100/250/500 MB), Office docs, and FIREBASE_STORAGE pass rules; >500 MB fails", async () => {
  const adminDb = adminContext().firestore();
  const MB = 1024 * 1024;
  const sizes = [
    { label: "5mb", bytes: 5 * MB, type: "DOC", mime: "application/msword" },
    { label: "25mb", bytes: 25 * MB, type: "DOCX", mime: "application/vnd.openxmlformats-officedocument.wordprocessingml.document" },
    { label: "100mb", bytes: 100 * MB, type: "PPT", mime: "application/vnd.ms-powerpoint" },
    { label: "250mb", bytes: 250 * MB, type: "PPTX", mime: "application/vnd.openxmlformats-officedocument.presentationml.presentation" },
    { label: "500mb", bytes: 500 * MB, type: "PDF", mime: "application/pdf" },
  ];

  for (const s of sizes) {
    const payload = {
      ...validMaterialPayload(ADMIN_UID, true),
      fileName: `test_${s.label}.${s.type.toLowerCase()}`,
      fileType: s.type,
      mimeType: s.mime,
      fileSizeBytes: s.bytes,
      storageMode: "FIREBASE_STORAGE",
      storagePath: `materials/sem_3/notes/${s.label}_file.${s.type.toLowerCase()}`,
      chunkCount: 0,
      externalUrl: `https://firebasestorage.googleapis.com/v0/b/gen-lang-client-0186472030.firebasestorage.app/o/test_${s.label}?alt=media`,
    };
    await assertSucceeds(adminDb.collection("materials").doc(`mat_${s.label}`).set(payload));
  }

  // Reject > 500 MB
  await assertFails(
    adminDb.collection("materials").doc("mat_over_500mb").set({
      ...validMaterialPayload(ADMIN_UID, true),
      fileSizeBytes: 500 * MB + 1,
      storageMode: "FIREBASE_STORAGE",
      storagePath: "materials/sem_3/notes/too_big.pdf",
      chunkCount: 0,
    })
  );
});

test("uploadHistory and independent adSenseEnabled flag are admin-only", async () => {
  const adminDb = adminContext().firestore();
  const aliceDb = studentContext().firestore();
  const now = new Date(Date.now() - 1000);

  const hist = {
    fileName: "dbms_250mb.pdf",
    title: "DBMS Complete Scan",
    fileType: "PDF",
    fileSizeBytes: 250 * 1024 * 1024,
    bytesUploaded: 250 * 1024 * 1024,
    semester: 3,
    subject: "DBMS",
    category: "Study Materials",
    status: "COMPLETED",
    storageMode: "FIREBASE_STORAGE",
    errorMessage: "",
    uploadedBy: ADMIN_EMAIL,
    createdAt: now,
  };

  await assertSucceeds(adminDb.collection("uploadHistory").doc("upl_1").set(hist));
  await assertSucceeds(adminDb.collection("uploadHistory").get());
  await assertFails(aliceDb.collection("uploadHistory").get());
  await assertFails(aliceDb.collection("uploadHistory").doc("upl_2").set(hist));

  // adSenseEnabled allowed independently for admin, rejected for student
  const cfg = {
    latestVersion: "1.0.0",
    minSupportedVersion: "1.0.0",
    releaseDateLabel: "30 Dec 2026",
    updateTitle: "NEW UPDATE AVAILABLE",
    updateDescription: "Dual platform sync",
    releaseNotes: "AdSense & AdMob toggles",
    mandatoryUpdate: false,
    updateUrl: "",
    maintenanceMode: false,
    maintenanceMessage: "Maintenance",
    maintenanceEta: "",
    adMobEnabled: false,
    adSenseEnabled: true,
    updatedBy: ADMIN_EMAIL,
    updatedAt: now,
  };
  await assertSucceeds(adminDb.collection("appConfig").doc("global").set(cfg));
  await assertFails(aliceDb.collection("appConfig").doc("global").update({ adSenseEnabled: false, updatedAt: now }));
});

test("Notification Management: admin CRUD, active student readCount +1 only, students cannot edit/delete", async () => {
  const adminDb = adminContext().firestore();
  const aliceDb = studentContext().firestore();
  const bobDb = studentContext(OTHER_UID, "bob@dgcgurugram.edu").firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(aliceDb.collection("users").doc(STUDENT_UID).set(validUserPayload(STUDENT_UID, STUDENT_EMAIL)));
  await assertSucceeds(bobDb.collection("users").doc(OTHER_UID).set(validUserPayload(OTHER_UID, "bob@dgcgurugram.edu")));

  const notif = {
    title: "Exam Schedule Released",
    message: "Semester 3 exams start next Monday.",
    semester: 3,
    category: "Examination Updates",
    materialId: "",
    type: "EXAM",
    targetType: "SEMESTERS",
    targetSemesters: [3],
    targetUserId: "",
    targetUserEmail: "",
    isImportant: true,
    published: true,
    publishedBy: "Yashu",
    readCount: 0,
    createdAt: now,
  };

  // Admin creates notification
  await assertSucceeds(adminDb.collection("notifications").doc("ntf_exam").set(notif));
  // Student cannot create, edit title, or delete
  await assertFails(aliceDb.collection("notifications").doc("ntf_spoof").set(notif));
  await assertFails(aliceDb.collection("notifications").doc("ntf_exam").update({ title: "Spoofed" }));
  await assertFails(aliceDb.collection("notifications").doc("ntf_exam").delete());

  // Active student can increment readCount by +1 only (not +5 or editing other fields)
  await assertSucceeds(aliceDb.collection("notifications").doc("ntf_exam").update({ readCount: 1 }));
  await assertFails(aliceDb.collection("notifications").doc("ntf_exam").update({ readCount: 5 }));

  // Private personalNotifications are strictly isolated per student
  const personalNotif = {
    title: "Reply to Query QRY-ABC123",
    message: "Here is the missing syllabus link.",
    semester: 3,
    category: "Student Query Replies",
    materialId: "",
    type: "QUERY_REPLY",
    targetType: "USER",
    targetUserId: STUDENT_UID,
    targetUserEmail: STUDENT_EMAIL,
    queryId: "qry_alice_1",
    isImportant: false,
    published: true,
    publishedBy: "Yashu",
    readCount: 0,
    createdAt: now,
  };
  await assertSucceeds(
    adminDb.collection("users").doc(STUDENT_UID).collection("personalNotifications").doc("pn_1").set(personalNotif)
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(STUDENT_UID).collection("personalNotifications").get()
  );
  await assertFails(
    bobDb.collection("users").doc(STUDENT_UID).collection("personalNotifications").get()
  );
  await assertFails(
    bobDb.collection("users").doc(STUDENT_UID).collection("personalNotifications").doc("pn_1").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(STUDENT_UID).collection("personalNotifications").doc("pn_spoof").set(personalNotif)
  );
});

test("Student Queries & two-way messages: owner/admin isolated, no impersonation or cross-student snooping", async () => {
  const adminDb = adminContext().firestore();
  const aliceDb = studentContext().firestore();
  const bobDb = studentContext(OTHER_UID, "bob@dgcgurugram.edu").firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(aliceDb.collection("users").doc(STUDENT_UID).set(validUserPayload(STUDENT_UID, STUDENT_EMAIL)));
  await assertSucceeds(bobDb.collection("users").doc(OTHER_UID).set(validUserPayload(OTHER_UID, "bob@dgcgurugram.edu")));

  const aliceQuery = {
    queryCode: "QRY-ALICE1",
    studentUid: STUDENT_UID,
    studentName: "Alice",
    studentEmail: STUDENT_EMAIL,
    semester: 3,
    category: "Missing PDF",
    subject: "DBMS 2024 paper missing",
    message: "Please upload the 2024 DBMS end-sem paper.",
    status: "NEW",
    attachmentName: "note.pdf",
    attachmentUrl: "https://firebasestorage.googleapis.com/v0/b/gen-lang-client-0186472030.firebasestorage.app/o/note.pdf?alt=media",
    attachmentStoragePath: `queries/${STUDENT_UID}/qry_alice_1/note.pdf`,
    attachmentFileType: "PDF",
    attachmentMimeType: "application/pdf",
    attachmentSizeBytes: 102400,
    replyCount: 0,
    lastReplyText: "",
    lastReplyBy: "",
    hasUnreadStudentReply: false,
    hasUnreadAdminMessage: true,
    createdAt: now,
    updatedAt: now,
  };

  // Alice creates own query
  await assertSucceeds(aliceDb.collection("studentQueries").doc("qry_alice_1").set(aliceQuery));

  // Bob CANNOT spoof Alice's UID on create
  await assertFails(bobDb.collection("studentQueries").doc("qry_spoof").set(aliceQuery));

  // Alice can list her own queries with whereEqualTo("studentUid", STUDENT_UID)
  await assertSucceeds(aliceDb.collection("studentQueries").where("studentUid", "==", STUDENT_UID).get());
  // Bob CANNOT read Alice's query or list unfiltered queries
  await assertFails(bobDb.collection("studentQueries").doc("qry_alice_1").get());
  await assertFails(bobDb.collection("studentQueries").get());

  // Admin can list all queries and reply with senderRole: ADMIN
  await assertSucceeds(adminDb.collection("studentQueries").get());
  await assertSucceeds(
    adminDb.collection("studentQueries").doc("qry_alice_1").collection("messages").doc("msg_admin_1").set({
      queryId: "qry_alice_1",
      senderUid: ADMIN_UID,
      senderName: "Yashu",
      senderEmail: ADMIN_EMAIL,
      senderRole: "ADMIN",
      body: "Uploaded! Refresh Semester 3.",
      createdAt: now,
    })
  );

  // Alice can read thread & post STUDENT reply, CANNOT impersonate ADMIN or delete query
  await assertSucceeds(aliceDb.collection("studentQueries").doc("qry_alice_1").collection("messages").get());
  await assertSucceeds(
    aliceDb.collection("studentQueries").doc("qry_alice_1").collection("messages").doc("msg_alice_1").set({
      queryId: "qry_alice_1",
      senderUid: STUDENT_UID,
      senderName: "Alice",
      senderEmail: STUDENT_EMAIL,
      senderRole: "STUDENT",
      body: "Thank you, found it!",
      createdAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("studentQueries").doc("qry_alice_1").collection("messages").doc("msg_fake_admin").set({
      queryId: "qry_alice_1",
      senderUid: STUDENT_UID,
      senderName: "Alice",
      senderEmail: STUDENT_EMAIL,
      senderRole: "ADMIN",
      body: "Fake admin reply",
      createdAt: now,
    })
  );
  await assertFails(aliceDb.collection("studentQueries").doc("qry_alice_1").delete());

  // Bob CANNOT read or reply to Alice's message thread
  await assertFails(bobDb.collection("studentQueries").doc("qry_alice_1").collection("messages").get());
  await assertFails(
    bobDb.collection("studentQueries").doc("qry_alice_1").collection("messages").doc("msg_bob_1").set({
      queryId: "qry_alice_1",
      senderUid: OTHER_UID,
      senderName: "Bob",
      senderEmail: "bob@dgcgurugram.edu",
      senderRole: "STUDENT",
      body: "Snooping",
      createdAt: now,
    })
  );

  // Admin can delete query & messages
  await assertSucceeds(adminDb.collection("studentQueries").doc("qry_alice_1").collection("messages").doc("msg_admin_1").delete());
  await assertSucceeds(adminDb.collection("studentQueries").doc("qry_alice_1").delete());
});


