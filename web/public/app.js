import { initializeApp } from "https://www.gstatic.com/firebasejs/11.1.0/firebase-app.js";
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  signOut,
  onAuthStateChanged
} from "https://www.gstatic.com/firebasejs/11.1.0/firebase-auth.js";
import {
  getFirestore,
  collection,
  doc,
  addDoc,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  onSnapshot,
  query,
  where,
  orderBy,
  serverTimestamp,
  increment
} from "https://www.gstatic.com/firebasejs/11.1.0/firebase-firestore.js";

import {
  ADMIN_EMAIL,
  DEFAULT_CATEGORIES,
  FIREBASE_CONFIG,
  FIRESTORE_DATABASE_ID,
  QUERY_CATEGORIES,
  SEMESTERS,
  WEB_APP_VERSION
} from "./firebase-config.js";
import {
  clear,
  decodeBase64ChunksToBlob,
  el,
  formatBytes,
  formatTime,
  getPreviewUrl,
  isSafeHttpsUrl,
  normalizeDirectDownloadUrl,
  randomId,
  showToast
} from "./utils.js";
import { renderAdminView } from "./admin.js";

// Initialize Firebase using the exact shared project & named Firestore database
const app = initializeApp(FIREBASE_CONFIG);
const auth = getAuth(app);
const googleProvider = new GoogleAuthProvider();
const db = getFirestore(app, FIRESTORE_DATABASE_ID);

// Register PWA service worker
if ("serviceWorker" in navigator) {
  navigator.serviceWorker.register("/sw.js").catch(() => {});
}

// Theme initialization
const savedTheme = localStorage.getItem("dgc_theme") || "light";
document.documentElement.setAttribute("data-theme", savedTheme);

const state = {
  user: null,
  profile: null,
  isAdmin: false,
  inAdminMode: false,
  tab: "home",
  adminTab: "overview",
  semesterFilter: 0,
  categoryFilter: "All",
  searchText: "",
  appConfig: {},
  materials: [],
  folders: [],
  categories: [],
  notifications: [],
  personalNotifications: [],
  readIds: new Set(),
  queries: [],
  adminMaterials: [],
  adminUsers: [],
  adminQueries: [],
  unsubs: [],
  lastQuerySentAt: 0
};

let modalCloseCallback = null;

// DOM refs
const loadingView = document.getElementById("loading-view");
const authView = document.getElementById("auth-view");
const lockoutView = document.getElementById("lockout-view");
const appView = document.getElementById("app-view");
const primaryNav = document.getElementById("primary-nav");
const viewRoot = document.getElementById("view-root");
const modalRoot = document.getElementById("modal-root");
const adminToggleBtn = document.getElementById("admin-toggle-btn");
const themeToggleBtn = document.getElementById("theme-toggle-btn");
const signoutBtn = document.getElementById("signout-btn");
const authError = document.getElementById("auth-error");

function showScreen(name) {
  [loadingView, authView, lockoutView, appView].forEach((s) => s.classList.add("hidden"));
  if (name === "loading") loadingView.classList.remove("hidden");
  if (name === "auth") authView.classList.remove("hidden");
  if (name === "lockout") lockoutView.classList.remove("hidden");
  if (name === "app") appView.classList.remove("hidden");
}

function clearSubscriptions() {
  state.unsubs.forEach((fn) => { try { fn(); } catch {} });
  state.unsubs = [];
}

function openModal(contentNode, onCloseOverride = null) {
  clear(modalRoot);
  modalCloseCallback = onCloseOverride;
  const backdrop = el(
    "div",
    {
      className: "modal-backdrop",
      onClick: (e) => {
        if (e.target === backdrop) closeModal();
      }
    },
    contentNode
  );
  modalRoot.appendChild(backdrop);
  modalRoot.classList.remove("hidden");
}

function closeModal() {
  if (modalCloseCallback) {
    const cb = modalCloseCallback;
    modalCloseCallback = null;
    cb();
    return;
  }
  clear(modalRoot);
  modalRoot.classList.add("hidden");
}

// Theme toggle
themeToggleBtn.addEventListener("click", () => {
  const next = document.documentElement.getAttribute("data-theme") === "dark" ? "light" : "dark";
  document.documentElement.setAttribute("data-theme", next);
  localStorage.setItem("dgc_theme", next);
});

// Admin mode toggle
adminToggleBtn.addEventListener("click", () => {
  if (!state.isAdmin) return;
  state.inAdminMode = !state.inAdminMode;
  adminToggleBtn.textContent = state.inAdminMode ? "Student View" : "Admin";
  renderApp();
});

// Sign-in / Sign-out
document.getElementById("google-signin-btn").addEventListener("click", async () => {
  authError.textContent = "";
  try {
    await signInWithPopup(auth, googleProvider);
  } catch (err) {
    if (err?.code === "auth/popup-blocked") {
      await signInWithRedirect(auth, googleProvider);
    } else {
      authError.textContent = err.message || "Google Sign-In failed.";
    }
  }
});

const doSignOut = async () => {
  clearSubscriptions();
  state.inAdminMode = false;
  await signOut(auth);
};
signoutBtn.addEventListener("click", doSignOut);
document.getElementById("lockout-signout-btn").addEventListener("click", doSignOut);

getRedirectResult(auth).catch((err) => {
  if (err) authError.textContent = err.message || "Sign-in redirect failed.";
});

// Auth Lifecycle
onAuthStateChanged(auth, async (user) => {
  clearSubscriptions();
  if (!user) {
    state.user = null;
    state.profile = null;
    state.isAdmin = false;
    showScreen("auth");
    return;
  }

  showScreen("loading");
  state.user = user;
  state.isAdmin = user.email === ADMIN_EMAIL && user.emailVerified === true;
  adminToggleBtn.classList.toggle("hidden", !state.isAdmin);
  adminToggleBtn.textContent = "Admin";

  try {
    const profile = await syncUserProfileAndLog(user, state.isAdmin);
    state.profile = profile;

    if (!state.isAdmin && profile.accountStatus !== "ACTIVE") {
      showLockout(
        profile.accountStatus === "SUSPENDED" ? "Account Suspended" : "Account Blocked",
        profile.statusReason || "Your access to DGC BCA has been restricted by the administrator.",
        "Contact Yashu (yashumundadiya@gmail.com) for assistance."
      );
      return;
    }

    attachRealtimeListeners(user, state.isAdmin);
    showScreen("app");
    showToast("Welcome to DGC BCA – Your learning library is ready.");
    renderApp();
  } catch (err) {
    authError.textContent = err.message || "Could not load your account.";
    showScreen("auth");
  }
});

async function syncUserProfileAndLog(user, isAdmin) {
  const userRef = doc(db, "users", user.uid);
  const snap = await getDoc(userRef);
  const deviceModel = (navigator.userAgent || "Web Browser").slice(0, 120);
  const displayName = (user.displayName || user.email?.split("@")[0] || "Student").slice(0, 120);
  const photoUrl = isSafeHttpsUrl(user.photoURL) ? user.photoURL.slice(0, 600) : "";

  let finalProfile;
  if (!snap.exists()) {
    finalProfile = {
      userId: user.uid,
      displayName,
      email: (user.email || "").slice(0, 160),
      photoUrl,
      role: isAdmin ? "ADMIN" : "STUDENT",
      accountStatus: "ACTIVE",
      statusReason: "",
      downloadCount: 0,
      appVersion: WEB_APP_VERSION,
      deviceModel,
      lastLoginAt: serverTimestamp(),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp()
    };
    await setDoc(userRef, finalProfile);
  } else {
    const existing = snap.data();
    const updatePayload = {
      displayName,
      photoUrl,
      appVersion: WEB_APP_VERSION,
      deviceModel,
      lastLoginAt: serverTimestamp(),
      updatedAt: serverTimestamp()
    };
    if (isAdmin && existing.role !== "ADMIN") {
      updatePayload.role = "ADMIN";
    }
    if (isAdmin || existing.accountStatus === "ACTIVE") {
      await updateDoc(userRef, updatePayload);
    }
    finalProfile = { ...existing, displayName, photoUrl };
  }

  // Record login log (allowed by firestore.rules for any signed-in user)
  const statusMap = {
    BLOCKED: "BLOCKED_ATTEMPT",
    SUSPENDED: "SUSPENDED_ATTEMPT"
  };
  await setDoc(doc(db, "loginLogs", randomId("log")), {
    userId: user.uid,
    userName: displayName,
    userEmail: (user.email || "").slice(0, 160),
    loginStatus: isAdmin ? "SUCCESS" : (statusMap[finalProfile.accountStatus] || "SUCCESS"),
    deviceInfo: deviceModel.slice(0, 160),
    appVersion: WEB_APP_VERSION,
    loginAt: serverTimestamp()
  }).catch(() => {});

  return finalProfile;
}

function showLockout(title, msg, meta) {
  document.getElementById("lockout-title").textContent = title;
  document.getElementById("lockout-message").textContent = msg;
  document.getElementById("lockout-meta").textContent = meta || "";
  showScreen("lockout");
}

function attachRealtimeListeners(user, isAdmin) {
  const push = (unsub) => state.unsubs.push(unsub);

  push(onSnapshot(doc(db, "appConfig", "global"), (snap) => {
    if (snap.exists()) {
      state.appConfig = snap.data();
      if (!isAdmin && state.appConfig.maintenanceMode) {
        showLockout(
          "Maintenance Mode",
          state.appConfig.maintenanceMessage || "DGC BCA is undergoing scheduled maintenance.",
          state.appConfig.maintenanceEta ? `ETA: ${state.appConfig.maintenanceEta}` : "Please check back shortly."
        );
      } else if (state.profile && (isAdmin || state.profile.accountStatus === "ACTIVE")) {
        showScreen("app");
      }
      renderApp();
    }
  }));

  push(onSnapshot(doc(db, "users", user.uid), (snap) => {
    if (snap.exists()) {
      state.profile = snap.data();
      if (!isAdmin && state.profile.accountStatus !== "ACTIVE") {
        showLockout(
          state.profile.accountStatus === "SUSPENDED" ? "Account Suspended" : "Account Blocked",
          state.profile.statusReason || "Your access has been restricted by the administrator.",
          "Contact Yashu (yashumundadiya@gmail.com)."
        );
      }
    }
  }));

  push(onSnapshot(
    query(collection(db, "materials"), where("published", "==", true)),
    (snap) => {
      state.materials = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
      renderApp();
    }
  ));

  push(onSnapshot(collection(db, "folders"), (snap) => {
    state.folders = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
    renderApp();
  }));

  push(onSnapshot(collection(db, "categories"), (snap) => {
    state.categories = snap.docs
      .map((d) => ({ id: d.id, ...d.data() }))
      .sort((a, b) => (a.sortOrder || 0) - (b.sortOrder || 0));
    renderApp();
  }));

  push(onSnapshot(collection(db, "notifications"), (snap) => {
    state.notifications = snap.docs
      .map((d) => ({ id: d.id, ...d.data() }))
      .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
    renderApp();
  }));

  push(onSnapshot(collection(db, "users", user.uid, "personalNotifications"), (snap) => {
    state.personalNotifications = snap.docs
      .map((d) => ({ id: d.id, ...d.data(), isPersonal: true }))
      .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
    renderApp();
  }));

  push(onSnapshot(collection(db, "users", user.uid, "readNotifications"), (snap) => {
    state.readIds = new Set(snap.docs.map((d) => d.id));
    renderApp();
  }));

  push(onSnapshot(
    query(collection(db, "studentQueries"), where("studentUid", "==", user.uid)),
    (snap) => {
      state.queries = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => (b.updatedAt?.seconds || 0) - (a.updatedAt?.seconds || 0));
      renderApp();
    }
  ));

  if (isAdmin) {
    push(onSnapshot(collection(db, "materials"), (snap) => {
      state.adminMaterials = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
      if (state.inAdminMode) renderApp();
    }));
    push(onSnapshot(collection(db, "users"), (snap) => {
      state.adminUsers = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      if (state.inAdminMode) renderApp();
    }));
    push(onSnapshot(collection(db, "studentQueries"), (snap) => {
      state.adminQueries = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => (b.updatedAt?.seconds || 0) - (a.updatedAt?.seconds || 0));
      if (state.inAdminMode) renderApp();
    }));
  }
}

function getAllVisibleNotifications() {
  const now = Date.now();
  const globals = state.notifications.filter((n) => {
    if (n.published === false) return false;
    if (n.scheduledAt?.toDate && n.scheduledAt.toDate().getTime() > now) return false;
    return true;
  });
  return [...state.personalNotifications, ...globals]
    .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
}

function renderApp() {
  if (!state.user || appView.classList.contains("hidden")) return;

  if (state.inAdminMode && state.isAdmin) {
    primaryNav.classList.add("hidden");
    renderAdminView({
      root: viewRoot,
      db,
      user: state.user,
      state,
      adminTab: state.adminTab,
      setAdminTab: (t) => { state.adminTab = t; renderApp(); },
      openModal,
      closeModal
    });
    return;
  }

  primaryNav.classList.remove("hidden");
  const allNotifs = getAllVisibleNotifications();
  const unreadCount = allNotifs.filter((n) => !state.readIds.has(n.id)).length;

  clear(primaryNav);
  const navItems = [
    ["home", "Home"],
    ["library", "Library"],
    ["alerts", "Alerts", unreadCount],
    ["queries", "Ask Your Query"],
    ["about", "Profile & About"]
  ];
  navItems.forEach(([id, label, badge]) => {
    primaryNav.appendChild(
      el(
        "button",
        {
          type: "button",
          className: `nav-tab ${state.tab === id ? "active" : ""}`,
          onClick: () => { state.tab = id; renderApp(); }
        },
        label,
        badge > 0 ? el("span", { className: "count-badge", text: String(badge) }) : null
      )
    );
  });

  if (state.tab === "home") renderHome();
  if (state.tab === "library") renderLibrary();
  if (state.tab === "alerts") renderAlerts(allNotifs);
  if (state.tab === "queries") renderStudentQueries();
  if (state.tab === "about") renderAbout();
}

function renderHome() {
  clear(viewRoot);
  const firstName = (state.profile?.displayName || "Student").split(" ")[0];
  viewRoot.appendChild(
    el(
      "div",
      { className: "hero" },
      el("h2", { text: `Welcome back, ${firstName}` }),
      el("p", { text: "Welcome to DGC BCA – Your learning library is ready." })
    )
  );

  viewRoot.appendChild(
    el(
      "div",
      { className: "grid grid-stats" },
      el("div", { className: "card" }, el("div", { className: "stat-value", text: String(state.materials.length) }), el("div", { className: "stat-label", text: "Study Materials" })),
      el("div", { className: "card" }, el("div", { className: "stat-value", text: "6" }), el("div", { className: "stat-label", text: "Semesters" })),
      el("div", { className: "card" }, el("div", { className: "stat-value", text: String(state.profile?.downloadCount || 0) }), el("div", { className: "stat-label", text: "Your Downloads" }))
    )
  );

  viewRoot.appendChild(el("div", { className: "section-head" }, el("h3", { text: "Browse by Semester" })));
  const semGrid = el("div", { className: "grid grid-3" });
  SEMESTERS.forEach((s) => {
    const count = state.materials.filter((m) => m.semester === s).length;
    semGrid.appendChild(
      el(
        "div",
        {
          className: "card card-hover",
          onClick: () => { state.semesterFilter = s; state.tab = "library"; renderApp(); }
        },
        el("span", { className: "pill pill-gold", text: `BCA Sem ${s}` }),
        el("div", { className: "material-title", style: { marginTop: "8px" }, text: `Semester ${s} Materials` }),
        el("div", { className: "small muted", text: `${count} document${count === 1 ? "" : "s"} available` })
      )
    );
  });
  viewRoot.appendChild(semGrid);

  const recent = state.materials.slice(0, 6);
  viewRoot.appendChild(
    el(
      "div",
      { className: "section-head" },
      el("h3", { text: "Recently Uploaded" }),
      el("button", { type: "button", className: "btn btn-outline btn-sm", text: "View All", onClick: () => { state.semesterFilter = 0; state.tab = "library"; renderApp(); } })
    )
  );
  if (!recent.length) {
    viewRoot.appendChild(el("div", { className: "empty-state", text: "No study materials published yet. Check back soon!" }));
  } else {
    const grid = el("div", { className: "grid grid-2" });
    recent.forEach((m) => grid.appendChild(buildMaterialCard(m)));
    viewRoot.appendChild(grid);
  }
}

function renderLibrary() {
  clear(viewRoot);
  const categories = ["All", ...(state.categories.length ? state.categories.map((c) => c.name) : DEFAULT_CATEGORIES)];

  const searchInput = el("input", {
    type: "search",
    placeholder: "Search papers, subjects, syllabus, or notes…",
    value: state.searchText
  });
  searchInput.addEventListener("input", (e) => {
    state.searchText = e.target.value;
    drawResults();
  });

  viewRoot.appendChild(el("div", { className: "field" }, searchInput));
  viewRoot.appendChild(
    el(
      "div",
      { className: "chip-row" },
      el("button", { type: "button", className: `chip ${state.semesterFilter === 0 ? "active" : ""}`, text: "All Semesters", onClick: () => { state.semesterFilter = 0; renderLibrary(); } }),
      ...SEMESTERS.map((s) =>
        el("button", { type: "button", className: `chip ${state.semesterFilter === s ? "active" : ""}`, text: `Sem ${s}`, onClick: () => { state.semesterFilter = s; renderLibrary(); } })
      )
    )
  );
  viewRoot.appendChild(
    el(
      "div",
      { className: "chip-row" },
      ...categories.map((c) =>
        el("button", { type: "button", className: `chip ${state.categoryFilter === c ? "active" : ""}`, text: c, onClick: () => { state.categoryFilter = c; renderLibrary(); } })
      )
    )
  );

  const resultsBox = el("div");
  viewRoot.appendChild(resultsBox);

  const drawResults = () => {
    clear(resultsBox);
    const q = state.searchText.trim().toLowerCase();
    const filtered = state.materials.filter((m) => {
      if (state.semesterFilter && m.semester !== state.semesterFilter) return false;
      if (state.categoryFilter !== "All" && m.category !== state.categoryFilter) return false;
      if (!q) return true;
      return [m.title, m.subject, m.description, m.fileName, m.category]
        .filter(Boolean)
        .some((v) => v.toLowerCase().includes(q));
    });
    if (!filtered.length) {
      resultsBox.appendChild(el("div", { className: "empty-state", text: "No matching documents found." }));
      return;
    }
    const grid = el("div", { className: "grid grid-2" });
    filtered.forEach((m) => grid.appendChild(buildMaterialCard(m)));
    resultsBox.appendChild(grid);
  };
  drawResults();
}

function buildMaterialCard(mat) {
  return el(
    "div",
    { className: "card material-card" },
    el("div", { className: "material-title", text: mat.title }),
    el(
      "div",
      { className: "material-meta" },
      el("span", { className: "pill pill-navy", text: `Sem ${mat.semester}` }),
      el("span", { className: "pill pill-gold", text: mat.fileType }),
      el("span", { className: "tiny muted", text: formatBytes(mat.fileSizeBytes) })
    ),
    el("div", { className: "small muted", text: `${mat.subject} • ${mat.category}` }),
    mat.description ? el("div", { className: "tiny muted", text: mat.description }) : null,
    el(
      "div",
      { className: "row", style: { marginTop: "6px" } },
      el("button", { type: "button", className: "btn btn-primary btn-sm", text: "View", onClick: () => openMaterialViewer(mat) }),
      el("button", { type: "button", className: "btn btn-outline btn-sm", text: "Download", onClick: () => downloadMaterial(mat) }),
      el("span", { className: "spacer" }),
      el("span", { className: "tiny muted", text: `${mat.downloadCount || 0} dl` })
    )
  );
}

async function fetchMaterialBlob(mat) {
  const total = Number(mat.chunkCount || 0);
  const chunks = [];
  for (let i = 0; i < total; i++) {
    const snap = await getDoc(doc(db, "materials", mat.id, "chunks", String(i)));
    if (!snap.exists()) {
      throw new Error(`Missing file chunk ${i + 1} of ${total}.`);
    }
    chunks.push(snap.data().dataBase64);
  }
  return decodeBase64ChunksToBlob(chunks, mat.mimeType);
}

async function openMaterialViewer(mat) {
  const bodyWrap = el("div", { style: { flex: "1", display: "flex", alignItems: "center", justifyContent: "center", minHeight: "360px" } }, el("div", { className: "spinner" }));
  let objectUrl = null;

  const modal = el(
    "div",
    { className: "modal modal-viewer" },
    el(
      "div",
      { className: "row-between", style: { marginBottom: "10px" } },
      el(
        "div",
        {},
        el("h3", { text: mat.title }),
        el("div", { className: "tiny muted", text: `Sem ${mat.semester} • ${mat.subject} • ${mat.fileType}` })
      ),
      el(
        "div",
        { className: "row" },
        el("button", { type: "button", className: "btn btn-primary btn-sm", text: "Download", onClick: () => downloadMaterial(mat) }),
        el("button", { type: "button", className: "btn btn-outline btn-sm", text: "Close", onClick: () => closeModal() })
      )
    ),
    bodyWrap
  );

  openModal(modal, () => {
    if (objectUrl) URL.revokeObjectURL(objectUrl);
    clear(modalRoot);
    modalRoot.classList.add("hidden");
  });

  try {
    clear(bodyWrap);
    if (mat.storageMode === "FIRESTORE_CHUNKS" && mat.chunkCount > 0) {
      const blob = await fetchMaterialBlob(mat);
      objectUrl = URL.createObjectURL(blob);
      if (["JPG", "JPEG", "PNG", "WEBP"].includes(mat.fileType)) {
        bodyWrap.appendChild(el("img", { src: objectUrl, alt: mat.title, className: "viewer-img" }));
      } else if (mat.fileType === "PDF") {
        bodyWrap.appendChild(el("iframe", { src: objectUrl, className: "viewer-frame", title: mat.title }));
      } else {
        bodyWrap.appendChild(el("div", { className: "empty-state", text: `${mat.fileType} file ready — click Download above to save it.` }));
      }
    } else if (mat.externalUrl && isSafeHttpsUrl(mat.externalUrl)) {
      const previewUrl = getPreviewUrl(mat.externalUrl);
      bodyWrap.appendChild(
        el("iframe", {
          src: previewUrl,
          className: "viewer-frame",
          title: mat.title,
          allow: "autoplay"
        })
      );
    } else {
      bodyWrap.appendChild(el("div", { className: "empty-state", text: "No preview available for this document." }));
    }
  } catch (err) {
    clear(bodyWrap);
    bodyWrap.appendChild(el("div", { className: "empty-state", text: err.message || "Could not load document preview." }));
  }
}

async function downloadMaterial(mat) {
  try {
    if (mat.storageMode === "FIRESTORE_CHUNKS" && mat.chunkCount > 0) {
      showToast("Preparing download…");
      const blob = await fetchMaterialBlob(mat);
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = mat.fileName || `${mat.title}.${mat.fileType.toLowerCase()}`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 5000);
    } else if (mat.externalUrl && isSafeHttpsUrl(mat.externalUrl)) {
      const direct = normalizeDirectDownloadUrl(mat.externalUrl);
      window.open(direct, "_blank", "noopener,noreferrer");
    } else {
      showToast("No downloadable file attached.");
      return;
    }
    // Increment counters (matching firestore.rules exactly)
    await updateDoc(doc(db, "materials", mat.id), { downloadCount: increment(1) }).catch(() => {});
    if (state.user) {
      await updateDoc(doc(db, "users", state.user.uid), {
        downloadCount: increment(1),
        updatedAt: serverTimestamp()
      }).catch(() => {});
    }
  } catch (err) {
    showToast(err.message || "Download failed.");
  }
}

function renderAlerts(allNotifs) {
  clear(viewRoot);
  viewRoot.appendChild(el("div", { className: "section-head" }, el("h3", { text: "Notification Centre" })));
  if (!allNotifs.length) {
    viewRoot.appendChild(el("div", { className: "empty-state", text: "No announcements yet. You're all caught up!" }));
    return;
  }
  const list = el("div", { className: "grid" });
  allNotifs.forEach((n) => {
    const isRead = state.readIds.has(n.id);
    list.appendChild(
      el(
        "div",
        {
          className: "card",
          style: isRead ? {} : { borderLeft: "4px solid var(--gold)" }
        },
        el(
          "div",
          { className: "row-between" },
          el("div", { className: "material-title", text: n.title }),
          el("span", { className: `pill ${n.isImportant ? "pill-danger" : isRead ? "pill-navy" : "pill-gold"}`, text: n.isImportant ? "Important" : isRead ? "Read" : "New" })
        ),
        el("p", { className: "small", style: { whiteSpace: "pre-line", margin: "8px 0" }, text: n.message }),
        el(
          "div",
          { className: "row-between" },
          el("span", { className: "tiny muted", text: `${n.category || n.type} • Published by ${n.publishedBy || "Yashu"} • ${formatTime(n.createdAt)}` }),
          !isRead
            ? el("button", {
                type: "button",
                className: "btn btn-outline btn-sm",
                text: "Mark Read",
                onClick: async () => {
                  await setDoc(doc(db, "users", state.user.uid, "readNotifications", n.id), {
                    notifId: n.id,
                    readAt: serverTimestamp()
                  });
                  if (!n.isPersonal) {
                    await updateDoc(doc(db, "notifications", n.id), { readCount: increment(1) }).catch(() => {});
                  }
                }
              })
            : null
        )
      )
    );
  });
  viewRoot.appendChild(list);
}

function renderStudentQueries() {
  clear(viewRoot);
  viewRoot.appendChild(
    el(
      "div",
      { className: "row-between", style: { marginBottom: "14px" } },
      el("h3", { text: "Ask Your Query" }),
      el("button", { type: "button", className: "btn btn-primary", text: "+ Submit New Query", onClick: openNewQueryModal })
    )
  );
  if (!state.queries.length) {
    viewRoot.appendChild(el("div", { className: "empty-state", text: "Need a missing PDF or have a question? Submit a query directly to Yashu." }));
    return;
  }
  const list = el("div", { className: "grid" });
  state.queries.forEach((qItem) => {
    list.appendChild(
      el(
        "div",
        { className: "card card-hover", onClick: () => openStudentQueryThread(qItem) },
        el(
          "div",
          { className: "row-between" },
          el("div", { className: "material-title", text: qItem.subject }),
          el("span", { className: `pill ${qItem.status === "RESOLVED" ? "pill-success" : qItem.hasUnreadStudentReply ? "pill-gold" : "pill-navy"}`, text: qItem.status })
        ),
        el("div", { className: "tiny muted", style: { margin: "4px 0" }, text: `${qItem.queryCode} • ${qItem.category} • Sem ${qItem.semester}` }),
        el("div", { className: "small muted", text: qItem.lastReplyText || qItem.message.slice(0, 140) })
      )
    );
  });
  viewRoot.appendChild(list);
}

function openNewQueryModal() {
  const catSelect = el("select", {}, ...QUERY_CATEGORIES.map((c) => el("option", { value: c, text: c })));
  const semSelect = el("select", {}, el("option", { value: "0", text: "General" }), ...SEMESTERS.map((s) => el("option", { value: String(s), text: `Semester ${s}` })));
  const subjectInput = el("input", { type: "text", placeholder: "Short subject (e.g. Missing Sem 3 OS paper)", required: true });
  const msgInput = el("textarea", { placeholder: "Describe your question or issue in detail…", required: true });

  const form = el(
    "form",
    {
      onSubmit: async (e) => {
        e.preventDefault();
        if (Date.now() - state.lastQuerySentAt < 30_000) {
          showToast("Please wait 30 seconds before sending another query.");
          return;
        }
        const subject = subjectInput.value.trim().slice(0, 160);
        const message = msgInput.value.trim().slice(0, 2000);
        if (subject.length < 3 || message.length < 5) {
          showToast("Please enter a subject and at least 5 characters for your message.");
          return;
        }
        try {
          const queryCode = `QRY-${Math.random().toString(36).slice(2, 8).toUpperCase()}`;
          const qRef = await addDoc(collection(db, "studentQueries"), {
            queryCode,
            studentUid: state.user.uid,
            studentName: (state.profile?.displayName || "Student").slice(0, 120),
            studentEmail: (state.user.email || "").slice(0, 160),
            semester: Number(semSelect.value),
            category: catSelect.value,
            subject,
            message,
            status: "NEW",
            replyCount: 0,
            hasUnreadStudentReply: false,
            hasUnreadAdminMessage: true,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp()
          });
          await addDoc(collection(db, "studentQueries", qRef.id, "messages"), {
            queryId: qRef.id,
            senderUid: state.user.uid,
            senderName: (state.profile?.displayName || "Student").slice(0, 120),
            senderEmail: (state.user.email || "").slice(0, 160),
            senderRole: "STUDENT",
            body: message,
            createdAt: serverTimestamp()
          });
          state.lastQuerySentAt = Date.now();
          showToast(`Query ${queryCode} submitted!`);
          closeModal();
        } catch (err) {
          showToast(err.message || "Could not submit query.");
        }
      }
    },
    el("h3", { text: "Submit a Query to Yashu", style: { marginBottom: "12px" } }),
    el("div", { className: "grid grid-2" }, fieldWrap("Category", catSelect), fieldWrap("Semester", semSelect)),
    fieldWrap("Subject *", subjectInput),
    fieldWrap("Message *", msgInput),
    el(
      "div",
      { className: "row", style: { justifyContent: "flex-end" } },
      el("button", { type: "button", className: "btn btn-outline", text: "Cancel", onClick: closeModal }),
      el("button", { type: "submit", className: "btn btn-primary", text: "Submit Query" })
    )
  );
  openModal(el("div", { className: "modal" }, form));
}

function openStudentQueryThread(qItem) {
  const threadBox = el("div", { className: "thread-box" }, el("div", { className: "small muted", text: "Loading…" }));
  const replyInput = el("textarea", { placeholder: "Write a follow-up message…" });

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

  if (qItem.hasUnreadStudentReply) {
    updateDoc(doc(db, "studentQueries", qItem.id), {
      hasUnreadStudentReply: false,
      updatedAt: serverTimestamp()
    }).catch(() => {});
  }

  const safeClose = () => {
    unsub();
    closeModal();
  };

  openModal(
    el(
      "div",
      { className: "modal" },
      el(
        "div",
        { className: "row-between" },
        el("h3", { text: qItem.subject }),
        el("button", { type: "button", className: "btn btn-outline btn-sm", text: "Close", onClick: safeClose })
      ),
      el("div", { className: "tiny muted", text: `${qItem.queryCode} • ${qItem.category} • Status: ${qItem.status}` }),
      threadBox,
      fieldWrap("Follow-up Reply", replyInput),
      el(
        "div",
        { className: "row", style: { justifyContent: "flex-end" } },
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
                senderUid: state.user.uid,
                senderName: (state.profile?.displayName || "Student").slice(0, 120),
                senderEmail: (state.user.email || "").slice(0, 160),
                senderRole: "STUDENT",
                body,
                createdAt: serverTimestamp()
              });
              await updateDoc(doc(db, "studentQueries", qItem.id), {
                replyCount: (qItem.replyCount || 0) + 1,
                lastReplyText: body.slice(0, 300),
                lastReplyBy: (state.profile?.displayName || "Student").slice(0, 120),
                lastReplyAt: serverTimestamp(),
                hasUnreadAdminMessage: true,
                hasUnreadStudentReply: false,
                updatedAt: serverTimestamp()
              });
              replyInput.value = "";
              showToast("Reply sent.");
            } catch (err) {
              showToast(err.message || "Could not send reply.");
            }
          }
        })
      )
    ),
    safeClose
  );
}

function renderAbout() {
  clear(viewRoot);
  const p = state.profile || {};
  viewRoot.appendChild(
    el(
      "div",
      { className: "grid grid-2" },
      el(
        "div",
        { className: "card" },
        el(
          "div",
          { className: "row" },
          p.photoUrl && isSafeHttpsUrl(p.photoUrl) ? el("img", { src: p.photoUrl, alt: p.displayName || "User", className: "avatar" }) : null,
          el(
            "div",
            {},
            el("h3", { text: p.displayName || "Student" }),
            el("div", { className: "small muted", text: p.email || state.user?.email || "" }),
            el("span", { className: "pill pill-gold", style: { marginTop: "6px" }, text: state.isAdmin ? "Developer / Admin" : "Student" })
          )
        ),
        el("div", { className: "gold-rule", style: { margin: "16px 0" } }),
        el("div", { className: "small muted", text: `Account Status: ${p.accountStatus || "ACTIVE"} • Downloads: ${p.downloadCount || 0}` }),
        el("button", { type: "button", className: "btn btn-outline", style: { marginTop: "14px" }, text: "Sign Out", onClick: doSignOut })
      ),
      el(
        "div",
        { className: "card" },
        el("h3", { text: "About DGC BCA" }),
        el("p", { className: "small muted", style: { marginTop: "8px" }, text: "Your BCA Study Materials, All in One Place. Built exclusively for BCA students of DGC Gurugram with real-time sync between Website and Android App." }),
        el("p", { className: "small", text: `Developed & Managed by: Yashu (${ADMIN_EMAIL})` }),
        el("p", { className: "tiny muted", text: `Web Version: ${WEB_APP_VERSION}` })
      )
    )
  );
}

function fieldWrap(label, input) {
  return el("div", { className: "field" }, el("label", { text: label }), input);
}
