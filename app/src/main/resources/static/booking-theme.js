(() => {
  const key = "booking-theme";
  const system = window.matchMedia("(prefers-color-scheme: dark)");
  let preference;

  function readPreference() {
    try {
      return localStorage.getItem(key);
    } catch {
      return null;
    }
  }

  // 화면 테마 적용
  function applyTheme() {
    const dark = preference === "dark" || (preference !== "light" && system.matches);
    document.documentElement.dataset.theme = dark ? "dark" : "light";
    document.getElementById("theme-toggle")?.setAttribute("aria-pressed", String(dark));
  }

  preference = readPreference();
  applyTheme();
  system.addEventListener("change", applyTheme);
  window.addEventListener("storage", event => {
    if (event.key === key || event.key === null) {
      preference = readPreference();
      applyTheme();
    }
  });

  // 테마 전환과 선택 저장
  document.addEventListener("DOMContentLoaded", () => {
    applyTheme();
    document.getElementById("theme-toggle").addEventListener("click", () => {
      preference = document.documentElement.dataset.theme === "dark" ? "light" : "dark";
      applyTheme();
      try {
        localStorage.setItem(key, preference);
      } catch {
        // 저장이 제한된 브라우저에서는 현재 화면에만 적용
      }
    });
  });
})();
