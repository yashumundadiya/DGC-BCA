import { ALLOWED_FILE_TYPES } from "./firebase-config.js";

/**
 * Safe DOM element builder — always sets text via textContent/createTextNode (no innerHTML XSS).
 */
export function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v === null || v === undefined || v === false) continue;
    if (k === "className") {
      node.className = String(v);
    } else if (k === "text") {
      node.textContent = String(v);
    } else if (k.startsWith("on") && typeof v === "function") {
      node.addEventListener(k.slice(2).toLowerCase(), v);
    } else if (k === "style" && typeof v === "object") {
      Object.assign(node.style, v);
    } else if (v === true) {
      node.setAttribute(k, "");
    } else {
      node.setAttribute(k, String(v));
    }
  }
  for (const child of children.flat()) {
    if (child === null || child === undefined || child === false) continue;
    node.appendChild(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return node;
}

export function clear(node) {
  while (node.firstChild) node.removeChild(node.firstChild);
}

let toastTimer = null;
export function showToast(message) {
  const t = document.getElementById("toast");
  if (!t) return;
  t.textContent = message;
  t.classList.remove("hidden");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.add("hidden"), 3400);
}

export function isSafeHttpsUrl(raw) {
  const s = (raw || "").trim();
  if (!s) return false;
  try {
    const u = new URL(s);
    return u.protocol === "https:" && Boolean(u.hostname);
  } catch {
    return false;
  }
}

export function extractDriveId(raw) {
  const s = (raw || "").trim();
  const m1 = s.match(/https?:\/\/drive\.google\.com\/file\/d\/([a-zA-Z0-9_-]+)/i);
  if (m1) return m1[1];
  const m2 = s.match(/https?:\/\/drive\.google\.com\/(?:open|uc|file)\?[^#]*\bid=([a-zA-Z0-9_-]+)/i);
  if (m2) return m2[1];
  const m3 = s.match(/https?:\/\/drive\.usercontent\.google\.com\/download\?[^#]*\bid=([a-zA-Z0-9_-]+)/i);
  if (m3) return m3[1];
  return null;
}

/**
 * Matches the Android app's FileTools.normalizeDirectDownloadUrl so saved links work on both platforms.
 */
export function normalizeDirectDownloadUrl(rawUrl) {
  const s = (rawUrl || "").trim();
  if (!s) return "";

  const driveId = extractDriveId(s);
  if (driveId) {
    return `https://drive.usercontent.google.com/download?id=${driveId}&export=download&confirm=t`;
  }

  const docMatch = s.match(/https?:\/\/docs\.google\.com\/document\/d\/([a-zA-Z0-9_-]+)/i);
  if (docMatch) return `https://docs.google.com/document/d/${docMatch[1]}/export?format=pdf`;

  const slideMatch = s.match(/https?:\/\/docs\.google\.com\/presentation\/d\/([a-zA-Z0-9_-]+)/i);
  if (slideMatch) return `https://docs.google.com/presentation/d/${slideMatch[1]}/export/pdf`;

  const sheetMatch = s.match(/https?:\/\/docs\.google\.com\/spreadsheets\/d\/([a-zA-Z0-9_-]+)/i);
  if (sheetMatch) return `https://docs.google.com/spreadsheets/d/${sheetMatch[1]}/export?format=pdf`;

  if (/^https?:\/\/(?:www\.)?dropbox\.com\//i.test(s)) {
    const upgraded = s.startsWith("http://") ? "https://" + s.slice(7) : s;
    if (/([?&])dl=0(?=&|#|$)/.test(upgraded)) return upgraded.replace(/([?&])dl=0(?=&|#|$)/, "$1dl=1");
    if (/([?&])dl=1(?=&|#|$)/.test(upgraded)) return upgraded;
    return upgraded.includes("?") ? `${upgraded}&dl=1` : `${upgraded}?dl=1`;
  }

  return s;
}

/**
 * Returns the best embeddable iframe preview URL for web viewing.
 */
export function getPreviewUrl(rawUrl) {
  const s = (rawUrl || "").trim();
  const driveId = extractDriveId(s);
  if (driveId) return `https://drive.google.com/file/d/${driveId}/preview`;
  return normalizeDirectDownloadUrl(s);
}

export function inferFileType(rawUrl, fallback = "PDF") {
  const clean = (rawUrl || "").split("?")[0].split("#")[0];
  const ext = (clean.includes(".") ? clean.split(".").pop() : "").toUpperCase();
  return ALLOWED_FILE_TYPES.includes(ext) ? ext : fallback;
}

export function mimeTypeFor(type) {
  switch ((type || "").toUpperCase()) {
    case "PDF": return "application/pdf";
    case "JPG":
    case "JPEG": return "image/jpeg";
    case "PNG": return "image/png";
    case "WEBP": return "image/webp";
    case "ZIP": return "application/zip";
    case "DOC": return "application/msword";
    case "DOCX": return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    case "PPT": return "application/vnd.ms-powerpoint";
    case "PPTX": return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
    default: return "application/octet-stream";
  }
}

export function sanitizeFileName(raw) {
  return (raw || "document")
    .replace(/^.*[\\/]/, "")
    .replace(/\.\./g, "_")
    .replace(/[^a-zA-Z0-9._\-() ]/g, "_")
    .trim()
    .slice(0, 140) || "document";
}

export function formatBytes(bytes) {
  if (!bytes || bytes <= 0) return "External";
  const mb = bytes / (1024 * 1024);
  if (mb >= 1) return `${mb.toFixed(2)} MB`;
  const kb = bytes / 1024;
  if (kb >= 1) return `${kb.toFixed(1)} KB`;
  return `${bytes} B`;
}

export function formatTime(ts) {
  if (!ts) return "Just now";
  const d = typeof ts.toDate === "function" ? ts.toDate() : new Date(ts);
  if (Number.isNaN(d.getTime())) return "Just now";
  return d.toLocaleString("en-IN", {
    day: "2-digit",
    month: "short",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit"
  });
}

export function todayLabel() {
  return new Date().toLocaleDateString("en-IN", {
    day: "2-digit",
    month: "short",
    year: "numeric"
  });
}

export function randomId(prefix = "id") {
  const arr = new Uint8Array(8);
  crypto.getRandomValues(arr);
  const hex = Array.from(arr, (b) => b.toString(16).padStart(2, "0")).join("");
  return `${prefix}_${hex}`;
}

export function decodeBase64ChunksToBlob(base64List, mimeType) {
  const arrays = base64List.map((b64) => {
    const bin = atob(b64.replace(/\s+/g, ""));
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
    return bytes;
  });
  return new Blob(arrays, { type: mimeType || "application/octet-stream" });
}
