export const THEME_STORAGE_KEY = "kmvs_web_theme";
export const SHARED_LANG_STORAGE_KEY = "kmvs_shop_lang";

const VALID_THEMES = new Set(["light", "dark", "auto"]);
let currentMode = "auto";
let mediaListenerBound = false;
const subscribers = new Set();

function getSystemPrefersDark() {
  try {
    return typeof window !== "undefined" &&
      typeof window.matchMedia === "function" &&
      window.matchMedia("(prefers-color-scheme: dark)").matches;
  } catch {
    return false;
  }
}

export function loadSavedThemeMode() {
  try {
    const raw = localStorage.getItem(THEME_STORAGE_KEY);
    if (raw && VALID_THEMES.has(raw)) return raw;
  } catch {
    // ignore storage errors
  }
  return "auto";
}

export function getThemeMode() {
  return currentMode;
}

export function resolveEffectiveTheme(mode = currentMode) {
  if (mode === "dark") return "dark";
  if (mode === "light") return "light";
  return getSystemPrefersDark() ? "dark" : "light";
}

function updateMetaThemeColor(effective) {
  try {
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) {
      meta.setAttribute("content", effective === "dark" ? "#14110f" : "#146c43");
    }
  } catch {
    // ignore
  }
}

export function applyThemeMode(mode, { persist = true } = {}) {
  const safeMode = VALID_THEMES.has(mode) ? mode : "auto";
  currentMode = safeMode;
  if (persist) {
    try {
      localStorage.setItem(THEME_STORAGE_KEY, safeMode);
    } catch {
      // ignore
    }
  }
  const effective = resolveEffectiveTheme(safeMode);
  if (typeof document !== "undefined" && document.documentElement) {
    document.documentElement.setAttribute("data-theme", effective);
    document.documentElement.setAttribute("data-theme-mode", safeMode);
  }
  updateMetaThemeColor(effective);
  subscribers.forEach((fn) => {
    try { fn({ mode: safeMode, effective }); } catch { /* ignore */ }
  });
  return { mode: safeMode, effective };
}

export function toggleLightDarkTheme() {
  const effective = resolveEffectiveTheme(currentMode);
  return applyThemeMode(effective === "dark" ? "light" : "dark", { persist: true });
}

export function initSharedTheme() {
  const saved = loadSavedThemeMode();
  const state = applyThemeMode(saved, { persist: false });
  if (typeof window !== "undefined" && typeof window.matchMedia === "function" && !mediaListenerBound) {
    mediaListenerBound = true;
    const mq = window.matchMedia("(prefers-color-scheme: dark)");
    const onChange = () => {
      if (currentMode === "auto") {
        applyThemeMode("auto", { persist: false });
      }
    };
    if (typeof mq.addEventListener === "function") {
      mq.addEventListener("change", onChange);
    }
  }
  if (typeof document !== "undefined" && document.documentElement) {
    requestAnimationFrame(() => {
      document.documentElement.classList.add("theme-ready");
    });
  }
  return state;
}

export function bindThemeToggleButton(buttonEl, getLang = () => "en") {
  if (!buttonEl) return () => {};

  const renderBtn = () => {
    const effective = resolveEffectiveTheme(currentMode);
    const isDark = effective === "dark";
    const isBn = getLang() === "bn";
    const iconEl = buttonEl.querySelector(".theme-toggle-icon");
    const labelEl = buttonEl.querySelector(".theme-toggle-label");
    if (iconEl) iconEl.textContent = isDark ? "☀️" : "🌙";
    if (labelEl) {
      labelEl.textContent = isDark
        ? (isBn ? "আলো" : "Light")
        : (isBn ? "ডার্ক" : "Dark");
    }
    buttonEl.setAttribute(
      "aria-label",
      isDark
        ? (isBn ? "লাইট মোডে যান" : "Switch to light mode")
        : (isBn ? "ডার্ক মোডে যান" : "Switch to dark mode")
    );
    buttonEl.setAttribute("aria-pressed", isDark ? "true" : "false");
    buttonEl.title = buttonEl.getAttribute("aria-label") || "";
  };

  const onClick = () => {
    toggleLightDarkTheme();
  };

  buttonEl.addEventListener("click", onClick);
  subscribers.add(renderBtn);
  renderBtn();

  return {
    refresh: renderBtn,
    unbind: () => {
      buttonEl.removeEventListener("click", onClick);
      subscribers.delete(renderBtn);
    }
  };
}

export function loadSharedLang() {
  try {
    const saved = localStorage.getItem(SHARED_LANG_STORAGE_KEY);
    if (saved === "bn" || saved === "en") return saved;
  } catch {
    // ignore
  }
  return "en";
}

export function saveSharedLang(lang) {
  const safe = lang === "bn" ? "bn" : "en";
  try {
    localStorage.setItem(SHARED_LANG_STORAGE_KEY, safe);
  } catch {
    // ignore
  }
  return safe;
}
