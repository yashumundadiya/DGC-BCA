import {
  collection,
  doc,
  addDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  getDocs,
  onSnapshot,
  query,
  orderBy,
  serverTimestamp
} from "https://www.gstatic.com/firebasejs/11.1.0/firebase-firestore.js";

import {
  ADMIN_EMAIL,
  ACADEMIC_YEARS,
  ALLOWED_FILE_TYPES,
  DEFAULT_CATEGORIES,
  NOTIFICATION_CATEGORIES,
  SEMESTERS,
  WEB_APP_VERSION
} from "./firebase-config.js";

import {
  clear,
  el,
  formatBytes,
  formatTime,
  inferFileType,
  isSafeHttpsUrl,
  mimeTypeFor,
  normalizeDirectDownloadUrl,
  randomId,
  sanitizeFileName,
  showToast,
  todayLabel
} from "./utils.js";

export function renderAdminView({ root, db, user, state, adminTab, setAdminTab, openModal, closeModal }) {
  clear(root);

  const tabs = [
    ["overview", "Overview"],
    ["content", "Content"],
    ["notifications", "Notifications"],
    ["queries", "Queries"],
    ["users", "Users"],
    ["updates", "Updates"]
  ];

  root.appendChild(
    el(
      "div",
      { className: "hero" },
      el("h2", { text: "Developer Dashboard" }),
      el("p", { text: `Managed by Yashu (${ADMIN_EMAIL}) • Live sync with Android App` })
    )
  );

  const subNav = el(
    "div",
    { className: "chip-row" },
    ...tabs.map(([id, label]) =>
      el("button", {
        type: "button",
        className: `chip ${adminTab === id ? "active" : ""}`,
        text: label,
        onClick: () => setAdminTab(id)
      })
    )
  );
  root.appendChild(subNav);

  const panel = el("div");
  root.appendChild(panel);

  if (adminTab === "overview") renderOverview(panel, state, setAdminTab);
  if (adminTab === "content") renderContent(panel, db, user, state, openModal, closeModal);
  if (adminTab === "notifications") renderNotifications(panel, db, state, openModal, closeModal);
  if (adminTab === "queries") renderQueries(panel, db, user, state, openModal, closeModal);
  if (adminTab === "users") renderUsers(panel, db, state, openModal, closeModal);
  if (adminTab === "updates") renderUpdates(panel, db, state);
}

function renderOverview(panel, state, setAdminTab) {
  const activeUsers = state.adminUsers.filter((u) => u.accountStatus === "ACTIVE").length;
  const blockedUsers = state.adminUsers.filter((u) => u.accountStatus !== "ACTIVE").length;
  const publishedDocs = state.adminMaterials.filter((m) => m.published).length;
  const totalDownloads = state.adminMaterials.reduce((a, m) => a + (m.downloadCount || 0), 0);
  const openQueries = state.adminQueries.filter((q) => q.status !== "RESOLVED").length;

  panel.appendChild(
    el(
      "div",
      { className: "grid grid-stats" },
      statCard(state.adminUsers.length, "Total Students"),
      statCard(activeUsers, "Active Students"),
      statCard(blockedUsers, "Blocked/Susp."),
      statCard(publishedDocs, "Published Files"),
      statCard(totalDownloads, "Total Downloads"),
      statCard(openQueries, "Open Queries")
    )
  );

  panel.appendChild(
    el(
      "div",
      { className: "section-head" },
      el("h3", { text: "Quick Actions" })
    )
  );
  panel.appendChild(
    el(
      "div",
      { className: "row" },
      el("button", { type: "button", className: "btn btn-primary", text: "Publish Study Link", onClick: () => setAdminTab("content") }),
      el("button", { type: "button", className: "btn btn-outline", text: "Send Announcement", onClick: () => setAdminTab("notifications") }),
      el("button", { type: "button", className: "btn btn-outline", text: "Reply to Queries", onClick: () => setAdminTab("queries") }),
      el("button", { type: "button", className: "btn btn-outline", text: "Maintenance / Ads", onClick: () => setAdminTab("updates") })
    )
  );
}

function statCard(value, label) {
  return el(
    "div",
    { className: "card" },
    el("div", { className: "stat-value", text: String(value ?? 0) }),
    el("div", { className: "stat-label", text: label })
  );
}

function renderContent(panel, db, user, state, openModal, closeModal) {
  const categoryNames = state.categories.length
    ? state.categories.map((c) => c.name)
    : DEFAULT_CATEGORIES;

  panel.appendChild(
    el(
      "div",
      { className: "row-between", style: { marginBottom: "14px" } },
      el("h3", { text: `Study Materials (${state.adminMaterials.length})` }),
      el(
        "div",
        { className: "row" },
        el("button", {
          type: "button",
          className: "btn btn-primary",
          text: "+ Add Drive / HTTPS Link",
          onClick: () => openAddLinkModal({ db, user, categoryNames, folders: state.folders, openModal, closeModal })
        }),
        el("button", {
          type: "button",
          className: "btn btn-outline",
          text: "+ New Category",
          onClick: () => openAddCategoryModal({ db, categories: state.categories, openModal, closeModal })
        })
      )
    )
  );

  if (!state.adminMaterials.length) {
    panel.appendChild(el("div", { className: "empty-state", text: "No documents uploaded yet. Add a Google Drive, Dropbox, or HTTPS link to publish immediately." }));
    return;
  }

  const list = el("div", { className: "grid grid-2" });
  state.adminMaterials.forEach((mat) => {
    list.appendChild(
      el(
        "div",
        { className: "card material-card" },
        el("div", { className: "material-title", text: mat.title }),
        el(
          "div",
          { className: "material-meta" },
          el("span", { className: `pill ${mat.published ? "pill-success" : "pill-warning"}`, text: mat.published ? "Published" : "Hidden" }),
          el("span", { className: "pill pill-navy", text: `Sem ${mat.semester}` }),
          el("span", { className: "pill pill-gold", text: mat.fileType }),
          el("span", { className: "tiny muted", text: `${formatBytes(mat.fileSizeBytes)} • ${mat.downloadCount || 0} dl` })
        ),
        el("div", { className: "small muted", text: `${mat.subject} • ${mat.category}` }),
        el(
          "div",
          { className: "row", style: { marginTop: "6px" } },
          el("button", {
            type: "button",
            className: "btn btn-outline btn-sm",
            text: mat.published ? "Hide" : "Publish",
            onClick: async () => {
              try {
                await updateDoc(doc(db, "materials", mat.id), {
                  published: !mat.published,
                  updatedAt: serverTimestamp()
                });
                showToast(!mat.published ? "Published to all students." : "Hidden from students.");
              } catch (err) {
                showToast(err.message || "Update failed.");
              }
            }
          }),
          el("button", {
            type: "button",
            className: "btn btn-danger btn-sm",
            text: "Delete",
            onClick: async () => {
              if (!confirm(`Delete "${mat.title}" permanently?`)) return;
              try {
                const chunksSnap = await getDocs(collection(db, "materials", mat.id, "chunks"));
                for (const ch of chunksSnap.docs) await deleteDoc(ch.ref);
                await deleteDoc(doc(db, "materials", mat.id));
                showToast("Deleted permanently.");
              } catch (err) {
                showToast(err.message || "Delete failed.");
              }
            }
          })
        )
      )
    );
  });
  panel.appendChild(list);
}

function openAddLinkModal({ db, user, categoryNames, folders, openModal, closeModal }) {
  const urlInput = el("input", { type: "url", placeholder: "https://drive.google.com/file/d/.../view?usp=sharing", required: true });
  const titleInput = el("input", { type: "text", placeholder: "e.g. DBMS 2025 Question Paper", required: true });
  const subjectInput = el("input", { type: "text", placeholder: "e.g. DBMS", required: true });
  const descInput = el("textarea", { placeholder: "Optional notes or exam instructions" });
  const semSelect = el("select", {}, ...SEMESTERS.map((s) => el("option", { value: String(s), text: `Semester ${s}` })));
  const catSelect = el("select", {}, ...categoryNames.map((c) => el("option", { value: c, text: c })));
  const yearSelect = el("select", {}, ...ACADEMIC_YEARS.map((y) => el("option", { value: y, text: y })));
  const typeSelect = el("select", {}, ...ALLOWED_FILE_TYPES.map((t) => el("option", { value: t, text: t })));
  const pubCheck = el("input", { type: "checkbox", checked: true });
  const notifyCheck = el("input", { type: "checkbox", checked: true });

  const form = el(
    "form",
    {
      onSubmit: async (e) => {
        e.preventDefault();
        const rawUrl = urlInput.value.trim();
        const directUrl = normalizeDirectDownloadUrl(rawUrl);
        if (!isSafeHttpsUrl(directUrl)) {
          showToast("Please enter a valid https:// Google Drive, Dropbox, or direct link.");
          return;
        }
        const title = titleInput.value.trim().slice(0, 160);
        const subject = subjectInput.value.trim().slice(0, 120);
        if (!title || !subject) {
          showToast("Title and Subject are required.");
          return;
        }
        const inferred = inferFileType(rawUrl, typeSelect.value);
        const finalType = ALLOWED_FILE_TYPES.includes(typeSelect.value) ? typeSelect.value : inferred;
        const sem = Number(semSelect.value);
        const category = catSelect.value;
        const fileName = sanitizeFileName(`${title.replace(/\s+/g, "_")}.${finalType.toLowerCase()}`);
        try {
          const matRef = await addDoc(collection(db, "materials"), {
            title,
            fileName,
            description: descInput.value.trim().slice(0, 1000),
            fileType: finalType,
            mimeType: mimeTypeFor(finalType),
            semester: sem,
            subject,
            category,
            academicYear: yearSelect.value,
            folderId: folders.find((f) => f.semester === sem && f.category === category)?.id || "",
            fileSizeBytes: 0,
            storageMode: "EXTERNAL_URL",
            storagePath: "",
            chunkCount: 0,
            externalUrl: directUrl.slice(0, 1000),
            published: pubCheck.checked,
            downloadCount: 0,
            uploadedBy: user.uid,
            uploadDateLabel: todayLabel(),
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp()
          });
          if (pubCheck.checked && notifyCheck.checked) {
            await addDoc(collection(db, "notifications"), {
              title: "NEW CONTENT AVAILABLE!",
              message: `${title} has been uploaded.\nSemester: ${sem}\nCategory: ${category}\nOpen DGC BCA to view or download it.`,
              semester: sem,
              category,
              materialId: matRef.id,
              type: category.toLowerCase().includes("syllabus") ? "SYLLABUS" : "CONTENT",
              targetType: "ALL",
              targetSemesters: [],
              isImportant: false,
              published: true,
              publishedBy: "Yashu",
              readCount: 0,
              createdAt: serverTimestamp()
            });
          }
          showToast("Document published & synced to Android app!");
          closeModal();
        } catch (err) {
          showToast(err.message || "Failed to publish document.");
        }
      }
    },
    el("h3", { text: "Publish Google Drive / HTTPS Link", style: { marginBottom: "12px" } }),
    el("p", { className: "tiny muted", text: "Share Google Drive files as 'Anyone with the link' — share URLs convert automatically for inline viewing & downloads." }),
    field("Google Drive / Dropbox / HTTPS URL *", urlInput),
    field("Title / Paper Name *", titleInput),
    field("Subject *", subjectInput),
    el("div", { className: "grid grid-2" }, field("Semester", semSelect), field("File Format", typeSelect)),
    el("div", { className: "grid grid-2" }, field("Category", catSelect), field("Academic Year", yearSelect)),
    field("Description", descInput),
    el("div", { className: "switch-row" }, el("span", { text: "Publish immediately" }), pubCheck),
    el("div", { className: "switch-row" }, el("span", { text: "Notify all students" }), notifyCheck),
    el(
      "div",
      { className: "row", style: { marginTop: "14px", justifyContent: "flex-end" } },
      el("button", { type: "button", className: "btn btn-outline", text: "Cancel", onClick: closeModal }),
      el("button", { type: "submit", className: "btn btn-primary", text: "Save & Sync" })
    )
  );
  openModal(el("div", { className: "modal" }, form));
}

function openAddCategoryModal({ db, categories, openModal, closeModal }) {
  const nameInput = el("input", { type: "text", placeholder: "e.g. Lab Manuals", required: true });
  const descInput = el("input", { type: "text", placeholder: "Short description (optional)" });
  const form = el(
    "form",
    {
      onSubmit: async (e) => {
        e.preventDefault();
        const name = nameInput.value.trim().slice(0, 100);
        if (!name) return;
        try {
          await addDoc(collection(db, "categories"), {
            name,
            description: descInput.value.trim().slice(0, 300),
            sortOrder: Math.min(categories.length + 1, 1000),
            createdAt: serverTimestamp()
          });
          showToast(`Category "${name}" added.`);
          closeModal();
        } catch (err) {
          showToast(err.message || "Could not create category.");
        }
      }
    },
    el("h3", { text: "Add Category", style: { marginBottom: "12px" } }),
    field("Category Name *", nameInput),
    field("Description", descInput),
    el(
      "div",
      { className: "row", style: { justifyContent: "flex-end" } },
      el("button", { type: "button", className: "btn btn-outline", text: "Cancel", onClick: closeModal }),
      el("button", { type: "submit", className: "btn btn-primary", text: "Create" })
    )
  );
  openModal(el("div", { className: "modal" }, form));
}

function renderNotifications(panel, db, state, openModal, closeModal) {
  panel.appendChild(
    el(
      "div",
      { className: "row-between", style: { marginBottom: "14px" } },
      el("h3", { text: `Announcements (${state.notifications.length})` }),
      el("button", {
        type: "button",
        className: "btn btn-primary",
        text: "+ New Announcement",
        onClick: () => openNewAnnouncementModal({ db, openModal, closeModal })
      })
    )
  );

  const list = el("div", { className: "grid" });
  state.notifications.forEach((n) => {
    list.appendChild(
      el(
        "div",
        { className: "card" },
        el(
          "div",
          { className: "row-between" },
          el("div", { className: "material-title", text: n.title }),
          el("span", { className: `pill ${n.isImportant ? "pill-danger" : "pill-gold"}`, text: n.isImportant ? "Important" : (n.category || n.type) })
        ),
        el("p", { className: "small", style: { whiteSpace: "pre-line", margin: "8px 0" }, text: n.message }),
        el(
          "div",
          { className: "row-between" },
          el("span", { className: "tiny muted", text: `${n.semester ? `Sem ${n.semester}` : "All Semesters"} • Reads: ${n.readCount || 0} • ${formatTime(n.createdAt)}` }),
          el("button", {
            type: "button",
            className: "btn btn-danger btn-sm",
            text: "Delete",
            onClick: async () => {
              if (!confirm("Delete this notification?")) return;
              try {
                await deleteDoc(doc(db, "notifications", n.id));
                showToast("Notification deleted.");
              } catch (err) {
                showToast(err.message || "Delete failed.");
              }
            }
          })
        )
      )
    );
  });
  panel.appendChild(list);
}

function openNewAnnouncementModal({ db, openModal, closeModal }) {
  const titleInput = el("input", { type: "text", placeholder: "Announcement Title", required: true });
  const msgInput = el("textarea", { placeholder: "Write message for students…", required: true });
  const semSelect = el("select", {}, el("option", { value: "0", text: "All Semesters" }), ...SEMESTERS.map((s) => el("option", { value: String(s), text: `Semester ${s}` })));
  const catSelect = el("select", {}, ...NOTIFICATION_CATEGORIES.map((c) => el("option", { value: c, text: c })));
  const impCheck = el("input", { type: "checkbox" });

  const form = el(
    "form",
    {
      onSubmit: async (e) => {
        e.preventDefault();
        const title = titleInput.value.trim().slice(0, 160);
        const message = msgInput.value.trim().slice(0, 2000);
        if (!title || !message) return;
        const sem = Number(semSelect.value);
        const cat = catSelect.value;
        const typeMap = {
          "Study Material Updates": "CONTENT",
          "Syllabus Updates": "SYLLABUS",
          "Examination Updates": "EXAM",
          "Important Notices": "IMPORTANT",
          "Maintenance Updates": "MAINTENANCE",
          "Application Updates": "UPDATE",
          "Student Query Replies": "QUERY_REPLY"
        };
        try {
          await addDoc(collection(db, "notifications"), {
            title,
            message,
            semester: sem,
            category: cat,
            type: typeMap[cat] || "ANNOUNCEMENT",
            targetType: sem === 0 ? "ALL" : "SEMESTERS",
            targetSemesters: sem === 0 ? [] : [sem],
            isImportant: impCheck.checked,
            published: true,
            publishedBy: "Yashu",
            readCount: 0,
            createdAt: serverTimestamp()
          });
          showToast("Announcement published!");
          closeModal();
        } catch (err) {
          showToast(err.message || "Failed to publish.");
        }
      }
    },
    el("h3", { text: "Publish Announcement", style: { marginBottom: "12px" } }),
    field("Title *", titleInput),
    field("Message *", msgInput),
    el("div", { className: "grid grid-2" }, field("Target", semSelect), field("Category", catSelect)),
    el("div", { className: "switch-row" }, el("span", { text: "Mark as Important" }), impCheck),
    el(
      "div",
      { className: "row", style: { marginTop: "14px", justifyContent: "flex-end" } },
      el("button", { type: "button", className: "btn btn-outline", text: "Cancel", onClick: closeModal }),
      el("button", { type: "submit", className: "btn btn-primary", text: "Send Now" })
    )
  );
  openModal(el("div", { className: "modal" }, form));
}

function renderQueries(panel, db, user, state, openModal, closeModal) {
  if (!state.adminQueries.length) {
    panel.appendChild(el("div", { className: "empty-state", text: "No student queries yet." }));
    return;
  }
  const list = el("div", { className: "grid" });
  state.adminQueries.forEach((qItem) => {
    list.appendChild(
      el(
        "div",
        { className: "card card-hover", onClick: () => openAdminQueryThread({ db, user, qItem, openModal, closeModal }) },
        el(
          "div",
          { className: "row-between" },
          el("div", { className: "material-title", text: qItem.subject }),
          el("span", { className: `pill ${qItem.status === "RESOLVED" ? "pill-success" : qItem.hasUnreadAdminMessage ? "pill-danger" : "pill-warning"}`, text: qItem.status })
        ),
        el("div", { className: "tiny muted", style: { margin: "4px 0" }, text: `${qItem.queryCode} • ${qItem.studentName} (${qItem.studentEmail}) • Sem ${qItem.semester}` }),
        el("div", { className: "small muted", text: qItem.message.slice(0, 140) })
      )
    );
  });
  panel.appendChild(list);
}

function openAdminQueryThread({ db, user, qItem, openModal, closeModal }) {
  const threadBox = el("div", { className: "thread-box" }, el("div", { className: "small muted", text: "Loading thread…" }));
  const replyInput = el("textarea", { placeholder: "Write your reply to this student…" });
  const statusSelect = el("select", {}, ...["NEW", "IN_PROGRESS", "REPLIED", "RESOLVED"].map((st) => el("option", { value: st, text: st, selected: qItem.status === st })));

  const unsub = onSnapshot(
    query(collection(db, "studentQueries", qItem.id, "messages"), orderBy("createdAt", "asc")),
    (snap) => {
      clear(threadBox);
      snap.docs.forEach((d) => {
        const m = d.data();
        threadBox.appendChild(
          el(
            "div",
            { className: `bubble ${m.senderRole === "ADMIN" ? "admin" : "student"}` },
            el("div", { className: "tiny", text: `${m.senderName} • ${formatTime(m.createdAt)}` }),
            el("div", { className: "small", style: { whiteSpace: "pre-line", marginTop: "4px" }, text: m.body })
          )
        );
      });
      threadBox.scrollTop = threadBox.scrollHeight;
    }
  );

  const safeClose = () => {
    unsub();
    closeModal();
  };

  const modal = el(
    "div",
    { className: "modal" },
    el(
      "div",
      { className: "row-between" },
      el("h3", { text: qItem.subject }),
      el("button", { type: "button", className: "btn btn-outline btn-sm", text: "Close", onClick: safeClose })
    ),
    el("div", { className: "tiny muted", text: `${qItem.studentName} (${qItem.studentEmail}) • ${qItem.category}` }),
    threadBox,
    field("Reply", replyInput),
    el(
      "div",
      { className: "row-between" },
      statusSelect,
      el("button", {
        type: "button",
        className: "btn btn-outline btn-sm",
        text: "Update Status",
        onClick: async () => {
          await updateDoc(doc(db, "studentQueries", qItem.id), {
            status: statusSelect.value,
            hasUnreadAdminMessage: false,
            updatedAt: serverTimestamp()
          });
          showToast(`Status updated to ${statusSelect.value}`);
        }
      }),
      el("button", {
        type: "button",
        className: "btn btn-primary",
        text: "Send Reply",
        onClick: async () => {
          const body = replyInput.value.trim().slice(0, 2000);
          if (!body) return;
          try {
            await addDoc(collection(db, "studentQueries", qItem.id, "messages"), {
              queryId: qItem.id,
              senderUid: user.uid,
              senderName: "Yashu (DGC BCA)",
              senderEmail: ADMIN_EMAIL,
              senderRole: "ADMIN",
              body,
              createdAt: serverTimestamp()
            });
            await updateDoc(doc(db, "studentQueries", qItem.id), {
              status: "REPLIED",
              replyCount: (qItem.replyCount || 0) + 1,
              lastReplyText: body.slice(0, 300),
              lastReplyBy: "Yashu",
              lastReplyAt: serverTimestamp(),
              hasUnreadStudentReply: true,
              hasUnreadAdminMessage: false,
              updatedAt: serverTimestamp()
            });
            await addDoc(collection(db, "users", qItem.studentUid, "personalNotifications"), {
              title: `REPLY TO QUERY: ${qItem.subject}`.slice(0, 160),
              message: `Yashu replied: ${body}`.slice(0, 2000),
              semester: qItem.semester || 0,
              category: "Student Query Replies",
              type: "QUERY_REPLY",
              targetType: "USER",
              targetUserId: qItem.studentUid,
              targetUserEmail: qItem.studentEmail,
              queryId: qItem.id,
              isImportant: true,
              published: true,
              publishedBy: "Yashu",
              readCount: 0,
              createdAt: serverTimestamp()
            });
            replyInput.value = "";
            showToast("Reply sent & student notified.");
          } catch (err) {
            showToast(err.message || "Could not send reply.");
          }
        }
      })
    )
  );
  openModal(modal, safeClose);
}

function renderUsers(panel, db, state) {
  const list = el("div", { className: "grid grid-2" });
  state.adminUsers.forEach((u) => {
    const isTargetAdmin = u.email === ADMIN_EMAIL;
    list.appendChild(
      el(
        "div",
        { className: "card" },
        el(
          "div",
          { className: "row-between" },
          el("div", { className: "material-title", text: u.displayName || "Student" }),
          el("span", { className: `pill ${u.accountStatus === "ACTIVE" ? "pill-success" : "pill-danger"}`, text: u.accountStatus })
        ),
        el("div", { className: "small muted", text: u.email }),
        el("div", { className: "tiny muted", style: { margin: "6px 0" }, text: `Role: ${u.role} • Downloads: ${u.downloadCount || 0}` }),
        !isTargetAdmin
          ? el(
              "div",
              { className: "row" },
              u.accountStatus !== "BLOCKED"
                ? el("button", {
                    type: "button",
                    className: "btn btn-danger btn-sm",
                    text: "Block",
                    onClick: () => changeUserStatus(db, u, "BLOCKED", "BLOCK")
                  })
                : null,
              u.accountStatus !== "ACTIVE"
                ? el("button", {
                    type: "button",
                    className: "btn btn-primary btn-sm",
                    text: "Unblock",
                    onClick: () => changeUserStatus(db, u, "ACTIVE", "UNBLOCK")
                  })
                : null
            )
          : el("span", { className: "pill pill-gold", text: "Primary Admin" })
      )
    );
  });
  panel.appendChild(list);
}

async function changeUserStatus(db, target, newStatus, action) {
  const reason = prompt(`Reason for ${action} (optional):`, "") ?? "";
  try {
    await updateDoc(doc(db, "users", target.userId), {
      accountStatus: newStatus,
      statusReason: reason.slice(0, 300),
      updatedAt: serverTimestamp()
    });
    await setDoc(doc(db, "blockingHistory", randomId("aud")), {
      targetUserId: target.userId,
      targetEmail: target.email,
      targetName: target.displayName || target.email,
      action,
      reason: reason.slice(0, 400),
      previousStatus: target.accountStatus,
      newStatus,
      adminEmail: ADMIN_EMAIL,
      performedAt: serverTimestamp()
    });
    showToast(`${target.displayName || target.email} set to ${newStatus}.`);
  } catch (err) {
    showToast(err.message || "Status update failed.");
  }
}

function renderUpdates(panel, db, state) {
  const cfg = state.appConfig || {};
  const maintCheck = el("input", { type: "checkbox", checked: Boolean(cfg.maintenanceMode) });
  const maintMsg = el("textarea", { placeholder: "Maintenance message shown to students" });
  maintMsg.value = cfg.maintenanceMessage || "DGC BCA is undergoing scheduled maintenance. Please check back soon.";
  const maintEta = el("input", { type: "text", placeholder: "e.g. Back by 8:00 PM" });
  maintEta.value = cfg.maintenanceEta || "";
  const adMobCheck = el("input", { type: "checkbox", checked: Boolean(cfg.adMobEnabled) });
  const adSenseCheck = el("input", { type: "checkbox", checked: Boolean(cfg.adSenseEnabled) });

  panel.appendChild(
    el(
      "div",
      { className: "card" },
      el("h3", { text: "Platform Controls (Web + Android Sync)", style: { marginBottom: "10px" } }),
      el("div", { className: "switch-row" }, el("span", { text: "Maintenance Mode (blocks students on Web & Android)" }), maintCheck),
      field("Maintenance Message", maintMsg),
      field("Estimated Time Back", maintEta),
      el("div", { className: "switch-row" }, el("span", { text: "Android Google AdMob Enabled" }), adMobCheck),
      el("div", { className: "switch-row" }, el("span", { text: "Website Google AdSense Enabled" }), adSenseCheck),
      el("button", {
        type: "button",
        className: "btn btn-primary",
        style: { marginTop: "10px" },
        text: "Save Platform Settings",
        onClick: async () => {
          try {
            await setDoc(doc(db, "appConfig", "global"), {
              latestVersion: cfg.latestVersion || "1.0.0",
              minSupportedVersion: cfg.minSupportedVersion || "1.0.0",
              releaseDateLabel: cfg.releaseDateLabel || todayLabel(),
              updateTitle: cfg.updateTitle || "",
              updateDescription: cfg.updateDescription || "",
              releaseNotes: cfg.releaseNotes || "",
              mandatoryUpdate: Boolean(cfg.mandatoryUpdate),
              updateUrl: cfg.updateUrl || "",
              maintenanceMode: maintCheck.checked,
              maintenanceMessage: maintMsg.value.trim().slice(0, 800),
              maintenanceEta: maintEta.value.trim().slice(0, 120),
              adMobEnabled: adMobCheck.checked,
              adSenseEnabled: adSenseCheck.checked,
              updatedBy: ADMIN_EMAIL,
              updatedAt: serverTimestamp()
            });
            showToast("Settings saved & synced across Web and Android!");
          } catch (err) {
            showToast(err.message || "Could not save settings.");
          }
        }
      }),
      el("p", { className: "tiny muted", style: { marginTop: "10px" }, text: `Web Client: ${WEB_APP_VERSION}` })
    )
  );
}

function field(labelText, inputNode) {
  return el("div", { className: "field" }, el("label", { text: labelText }), inputNode);
}
