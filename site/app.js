(() => {
  // 1. ライト／ダークテーマ切替（OS 既定を追従し、手動切替時のみ記憶）
  const root = document.documentElement;
  const themeBtn = document.getElementById("themeToggle");
  const savedTheme = localStorage.getItem("hyco_site_theme");
  if (savedTheme === "light" || savedTheme === "dark") {
    root.dataset.theme = savedTheme;
  }

  if (themeBtn) {
    themeBtn.addEventListener("click", () => {
      const prefersDark = window.matchMedia("(prefers-color-scheme: dark)").matches;
      const current = root.dataset.theme || (prefersDark ? "dark" : "light");
      const next = current === "dark" ? "light" : "dark";
      root.dataset.theme = next;
      localStorage.setItem("hyco_site_theme", next);
    });
  }

  // 2. ヒーロー内スクリーンショット切替
  const previewButtons = document.querySelectorAll("[data-preview-btn]");
  const previewImg = document.getElementById("previewImg");
  const previewCap = document.getElementById("previewCap");
  const previewTrigger = document.getElementById("previewTrigger");
  previewButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      const src = btn.getAttribute("data-src");
      const cap = btn.getAttribute("data-cap") || "";
      if (!src || !previewImg) return;
      previewButtons.forEach((b) => {
        const active = b === btn;
        b.classList.toggle("is-active", active);
        b.setAttribute("aria-selected", String(active));
      });
      previewImg.src = src;
      previewImg.alt = cap;
      if (previewCap) previewCap.textContent = cap;
      if (previewTrigger) {
        previewTrigger.setAttribute("data-src", src);
        previewTrigger.setAttribute("data-caption", cap);
      }
    });
  });

  // 3. スクリーンショット拡大ライトボックス
  const lightbox = document.getElementById("lightbox");
  const lightboxImg = document.getElementById("lightboxImg");
  const lightboxCaption = document.getElementById("lightboxCaption");
  let lastTrigger = null;

  const closeLightbox = () => {
    if (!lightbox || lightbox.hidden) return;
    lightbox.hidden = true;
    lightboxImg.src = "";
    document.body.style.overflow = "";
    if (lastTrigger) lastTrigger.focus();
  };

  document.querySelectorAll(".lightbox-trigger").forEach((trigger) => {
    trigger.addEventListener("click", () => {
      const src = trigger.getAttribute("data-src");
      const caption = trigger.getAttribute("data-caption") || "";
      if (!src || !lightbox) return;
      lastTrigger = trigger;
      lightboxImg.src = src;
      lightboxImg.alt = caption;
      lightboxCaption.textContent = caption;
      lightbox.hidden = false;
      document.body.style.overflow = "hidden";
      const closeBtn = lightbox.querySelector(".lb-close");
      if (closeBtn) closeBtn.focus();
    });
  });

  if (lightbox) {
    lightbox.querySelectorAll("[data-lightbox-close]").forEach((el) => {
      el.addEventListener("click", closeLightbox);
    });
    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape") closeLightbox();
    });
  }

  // 4. Obtainium 用リポジトリ URL コピー
  const copyBtn = document.getElementById("copyRepoBtn");
  const repoUrl = document.getElementById("repoUrl");
  if (copyBtn && repoUrl && navigator.clipboard) {
    copyBtn.addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText(repoUrl.textContent.trim());
        const prev = copyBtn.textContent;
        copyBtn.textContent = "コピー済み";
        setTimeout(() => { copyBtn.textContent = prev; }, 1800);
      } catch {
        // クリップボード権限拒否時は何もしない
      }
    });
  }

  // 5. GitHub Releases API から最新タグ名のみ軽量補完（失敗時は静的テキストを維持）
  const versionNodes = document.querySelectorAll("[data-latest-version]");
  if (versionNodes.length > 0) {
    fetch("https://api.github.com/repos/stm7128/HycoHyco/releases/latest", {
      headers: { Accept: "application/vnd.github+json" },
    })
      .then((res) => (res.ok ? res.json() : null))
      .then((data) => {
        if (data && typeof data.tag_name === "string" && /^v[0-9]+\.[0-9]+\.[0-9]+/.test(data.tag_name)) {
          versionNodes.forEach((node) => {
            node.textContent = data.tag_name;
          });
        }
      })
      .catch(() => {});
  }
})();
