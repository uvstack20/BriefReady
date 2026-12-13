import * as api from "./api.js";

const shellState = {
  authMode: "login",
  otpRequested: false,
  user: null
};

const shellEl = {};

export function initShell() {
  cacheShellElements();
  bindShellEvents();
  initScrollHeader();
  initRevealObserver();
  restoreAuthSession();
}

function cacheShellElements() {
  shellEl.siteHeader = document.getElementById("siteHeader");
  shellEl.mobileMenuBtn = document.getElementById("mobileMenuBtn");
  shellEl.mobileNavDrawer = document.getElementById("mobileNavDrawer");
  shellEl.mobileNavLinks = Array.from(document.querySelectorAll(".mobile-nav-link"));

  shellEl.errorBanner = document.getElementById("errorBanner");
  shellEl.errorBannerText = document.getElementById("errorBannerText");
  shellEl.dismissErrorBtn = document.getElementById("dismissErrorBtn");
  shellEl.liveRegion = document.getElementById("liveRegion");
  shellEl.toastContainer = document.getElementById("toastContainer");

  shellEl.authGuestGroup = document.getElementById("authGuestGroup");
  shellEl.authUserGroup = document.getElementById("authUserGroup");
  shellEl.authUserName = document.getElementById("authUserName");
  shellEl.loginBtn = document.getElementById("loginBtn");
  shellEl.signupBtn = document.getElementById("signupBtn");
  shellEl.mobileLoginBtn = document.getElementById("mobileLoginBtn");
  shellEl.mobileSignupBtn = document.getElementById("mobileSignupBtn");
  shellEl.logoutBtn = document.getElementById("logoutBtn");

  shellEl.authModal = document.getElementById("authModal");
  shellEl.authModalTitle = document.getElementById("authModalTitle");
  shellEl.closeAuthModalBtn = document.getElementById("closeAuthModalBtn");
  shellEl.authTabLogin = document.getElementById("authTabLogin");
  shellEl.authTabSignup = document.getElementById("authTabSignup");
  shellEl.authForm = document.getElementById("authForm");
  shellEl.authNameGroup = document.getElementById("authNameGroup");
  shellEl.authNameInput = document.getElementById("authNameInput");
  shellEl.authEmailGroup = document.getElementById("authEmailGroup");
  shellEl.authEmailInput = document.getElementById("authEmailInput");
  shellEl.authOtpGroup = document.getElementById("authOtpGroup");
  shellEl.authOtpInput = document.getElementById("authOtpInput");
  shellEl.authOtpMessage = document.getElementById("authOtpMessage");
  shellEl.authNote = document.getElementById("authNote");
  shellEl.authOtpActions = document.getElementById("authOtpActions");
  shellEl.authResendBtn = document.getElementById("authResendBtn");
  shellEl.authChangeEmailBtn = document.getElementById("authChangeEmailBtn");
  shellEl.authErrorText = document.getElementById("authErrorText");
  shellEl.authSubmitBtn = document.getElementById("authSubmitBtn");
}

function bindShellEvents() {
  if (shellEl.dismissErrorBtn) {
    shellEl.dismissErrorBtn.addEventListener("click", hideError);
  }

  if (shellEl.mobileMenuBtn && shellEl.mobileNavDrawer) {
    shellEl.mobileMenuBtn.addEventListener("click", () => {
      const nextOpen = shellEl.mobileNavDrawer.hidden;
      shellEl.mobileNavDrawer.hidden = !nextOpen;
      shellEl.mobileMenuBtn.setAttribute("aria-expanded", String(nextOpen));
    });
  }

  shellEl.mobileNavLinks.forEach((link) => {
    link.addEventListener("click", closeMobileNav);
  });

  if (shellEl.loginBtn) shellEl.loginBtn.addEventListener("click", () => openAuthModal("login"));
  if (shellEl.signupBtn) shellEl.signupBtn.addEventListener("click", () => openAuthModal("signup"));
  if (shellEl.mobileLoginBtn) {
    shellEl.mobileLoginBtn.addEventListener("click", () => {
      closeMobileNav();
      openAuthModal("login");
    });
  }
  if (shellEl.mobileSignupBtn) {
    shellEl.mobileSignupBtn.addEventListener("click", () => {
      closeMobileNav();
      openAuthModal("signup");
    });
  }
  if (shellEl.logoutBtn) shellEl.logoutBtn.addEventListener("click", handleLogout);

  if (shellEl.closeAuthModalBtn) shellEl.closeAuthModalBtn.addEventListener("click", closeAuthModal);
  if (shellEl.authModal) {
    shellEl.authModal.addEventListener("click", (event) => {
      if (event.target === shellEl.authModal) closeAuthModal();
    });
  }
  document.addEventListener("keydown", (event) => {
    if (event.key === "Escape" && shellEl.authModal && !shellEl.authModal.hidden) {
      closeAuthModal();
    }
  });

  if (shellEl.authTabLogin) shellEl.authTabLogin.addEventListener("click", () => setAuthMode("login"));
  if (shellEl.authTabSignup) shellEl.authTabSignup.addEventListener("click", () => setAuthMode("signup"));
  if (shellEl.authForm) shellEl.authForm.addEventListener("submit", handleAuthSubmit);
  if (shellEl.authResendBtn) shellEl.authResendBtn.addEventListener("click", handleResendOtp);
  if (shellEl.authChangeEmailBtn) {
    shellEl.authChangeEmailBtn.addEventListener("click", returnToEmailStep);
  }
}

function initScrollHeader() {
  if (!shellEl.siteHeader) return;
  const onScroll = () => {
    shellEl.siteHeader.classList.toggle("is-scrolled", window.scrollY > 12);
  };
  onScroll();
  window.addEventListener("scroll", onScroll, { passive: true });
}

function initRevealObserver() {
  const nodes = Array.from(document.querySelectorAll(".reveal"));
  if (!nodes.length) return;

  if (!("IntersectionObserver" in window)) {
    nodes.forEach((n) => n.classList.add("is-visible"));
    return;
  }

  const observer = new IntersectionObserver(
    (entries, obs) => {
      entries.forEach((entry) => {
        if (entry.isIntersecting) {
          entry.target.classList.add("is-visible");
          obs.unobserve(entry.target);
        }
      });
    },
    { threshold: 0.1 }
  );

  nodes.forEach((n) => observer.observe(n));
}

function closeMobileNav() {
  if (!shellEl.mobileNavDrawer || !shellEl.mobileMenuBtn) return;
  shellEl.mobileNavDrawer.hidden = true;
  shellEl.mobileMenuBtn.setAttribute("aria-expanded", "false");
}

export function showError(error) {
  const message = error instanceof Error ? error.message : String(error);
  if (shellEl.errorBannerText && shellEl.errorBanner) {
    shellEl.errorBannerText.textContent = message;
    shellEl.errorBanner.hidden = false;
  }
}

export function hideError() {
  if (!shellEl.errorBanner || !shellEl.errorBannerText) return;
  shellEl.errorBanner.hidden = true;
  shellEl.errorBannerText.textContent = "";
}

export function announce(message) {
  if (!shellEl.liveRegion) return;
  shellEl.liveRegion.textContent = "";
  setTimeout(() => {
    shellEl.liveRegion.textContent = message;
  }, 20);
}

export function showToast(message) {
  if (!shellEl.toastContainer) return;
  const toast = document.createElement("div");
  toast.className = "toast";
  toast.textContent = message;
  shellEl.toastContainer.append(toast);
  setTimeout(() => {
    toast.remove();
  }, 3200);
}

export function notifySuccess(message) {
  announce(message);
  showToast(message);
}

/* =========================================
   Accounts (Spring Boot API + bearer token)
   ========================================= */

export function isSignedIn() {
  return Boolean(shellState.user);
}

export function getCurrentUser() {
  return shellState.user;
}

export function openAuthModal(mode = "login") {
  if (!shellEl.authModal) return;
  setAuthMode(mode);
  hideAuthError();
  shellEl.authModal.hidden = false;
  if (mode === "signup" && shellEl.authNameInput) {
    shellEl.authNameInput.focus();
  } else if (shellEl.authEmailInput) {
    shellEl.authEmailInput.focus();
  }
}

function closeAuthModal() {
  if (!shellEl.authModal) return;
  shellEl.authModal.hidden = true;
  hideAuthError();
}

function setAuthMode(mode) {
  shellState.authMode = mode;
  const isSignup = mode === "signup";
  if (shellEl.authTabLogin) shellEl.authTabLogin.classList.toggle("is-active", !isSignup);
  if (shellEl.authTabSignup) shellEl.authTabSignup.classList.toggle("is-active", isSignup);
  if (shellEl.authTabLogin) shellEl.authTabLogin.setAttribute("aria-selected", String(!isSignup));
  if (shellEl.authTabSignup) shellEl.authTabSignup.setAttribute("aria-selected", String(isSignup));
  if (shellEl.authNameGroup) shellEl.authNameGroup.hidden = !isSignup;
  if (shellEl.authModalTitle) {
    shellEl.authModalTitle.textContent = isSignup ? "Create your BriefReady account" : "Sign in to BriefReady";
  }
  if (shellEl.authNote) {
    shellEl.authNote.textContent = isSignup
      ? "We'll email you a one-time code to create or access your account."
      : "We'll email you a one-time code to sign in securely.";
  }
  updateAuthSubmitLabel();
  hideAuthError();
}

function updateAuthSubmitLabel() {
  if (!shellEl.authSubmitBtn) return;
  if (shellState.otpRequested) {
    shellEl.authSubmitBtn.textContent = "Verify code";
    return;
  }
  shellEl.authSubmitBtn.textContent = "Send verification code";
}

async function handleAuthSubmit(event) {
  event.preventDefault();
  hideAuthError();

  if (!shellState.otpRequested) {
    await requestOtp();
    return;
  }

  const email = shellEl.authEmailInput.value.trim();
  const code = shellEl.authOtpInput.value.trim();
  const displayName = shellState.authMode === "signup" ? shellEl.authNameInput.value.trim() : null;
  if (shellState.authMode === "signup" && displayName.length < 2) {
    showAuthError("Please enter your full name.");
    shellEl.authNameInput.focus();
    return;
  }
  if (!/^\d{6}$/.test(code)) {
    showAuthError("Enter the 6-digit code from your email.");
    shellEl.authOtpInput.focus();
    return;
  }

  setAuthBusy(true);
  try {
    const session = await api.verifyEmailOtp(email, code, displayName);
    api.setAuthToken(session.token);
    shellState.user = session.user;
    renderAuthState();
    closeAuthModal();
    shellEl.authForm.reset();
    returnToEmailStep();
    notifySuccess(`Welcome, ${session.user.displayName}. You are signed in.`);
    emitAuthChanged();
  } catch (err) {
    showAuthError(err.message);
  } finally {
    setAuthBusy(false);
  }
}

async function requestOtp() {
  const email = shellEl.authEmailInput ? shellEl.authEmailInput.value.trim() : "";
  const displayName = shellEl.authNameInput ? shellEl.authNameInput.value.trim() : "";
  if (!email || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    showAuthError("Please enter a valid email address.");
    shellEl.authEmailInput.focus();
    return;
  }
  if (shellState.authMode === "signup" && displayName.length < 2) {
    showAuthError("Please enter your full name.");
    shellEl.authNameInput.focus();
    return;
  }

  setAuthBusy(true);
  try {
    const result = await api.requestEmailOtp(email);
    shellState.otpRequested = true;
    shellEl.authEmailInput.value = email;
    shellEl.authEmailInput.disabled = true;
    shellEl.authOtpInput.value = "";
    shellEl.authOtpGroup.hidden = false;
    shellEl.authOtpActions.hidden = false;
    shellEl.authOtpMessage.textContent = `If an account can be created or signed in with ${email}, a verification code has been sent.`;
    shellEl.authOtpMessage.hidden = false;
    if (shellEl.authNote) shellEl.authNote.hidden = true;
    updateAuthSubmitLabel();
    shellEl.authOtpInput.focus();
    notifySuccess(result.message);
  } catch (err) {
    showAuthError(err.message);
  } finally {
    setAuthBusy(false);
  }
}

async function handleResendOtp() {
  hideAuthError();
  setResendBusy(true);
  try {
    await api.requestEmailOtp(shellEl.authEmailInput.value.trim());
    shellEl.authOtpInput.value = "";
    shellEl.authOtpInput.focus();
    hideAuthError();
    shellEl.authOtpMessage.textContent = "A new verification code has been sent.";
  } catch (err) {
    showAuthError(err.message);
  } finally {
    setResendBusy(false);
  }
}

function returnToEmailStep() {
  shellState.otpRequested = false;
  if (shellEl.authEmailInput) shellEl.authEmailInput.disabled = false;
  if (shellEl.authOtpInput) shellEl.authOtpInput.value = "";
  if (shellEl.authOtpGroup) shellEl.authOtpGroup.hidden = true;
  if (shellEl.authOtpActions) shellEl.authOtpActions.hidden = true;
  if (shellEl.authOtpMessage) shellEl.authOtpMessage.hidden = true;
  if (shellEl.authNote) shellEl.authNote.hidden = false;
  hideAuthError();
  updateAuthSubmitLabel();
}

function setAuthBusy(busy) {
  if (!shellEl.authSubmitBtn) return;
  if (busy) {
    shellEl.authSubmitBtn.disabled = true;
    shellEl.authSubmitBtn.textContent = shellState.otpRequested ? "Verifying…" : "Sending code…";
  } else {
    shellEl.authSubmitBtn.disabled = false;
    updateAuthSubmitLabel();
  }
}

function setResendBusy(busy) {
  if (!shellEl.authResendBtn) return;
  shellEl.authResendBtn.disabled = busy;
  shellEl.authResendBtn.textContent = busy ? "Sending…" : "Resend code";
}

async function restoreAuthSession() {
  if (!api.getAuthToken()) {
    renderAuthState();
    return;
  }

  try {
    shellState.user = await api.fetchCurrentUser();
  } catch (err) {
    if (err.status === 401) {
      api.clearAuthToken();
      shellState.user = null;
    }
  }
  renderAuthState();
  emitAuthChanged();
}

async function handleLogout() {
  try {
    await api.logoutAccount();
  } catch {
    // The local session is cleared even if the network call fails.
  }
  api.clearAuthToken();
  shellState.user = null;
  renderAuthState();
  emitAuthChanged();
  showToast("Signed out.");
}

export function handleAuthExpired() {
  api.clearAuthToken();
  shellState.user = null;
  renderAuthState();
  emitAuthChanged();
  showError("Your session expired. Please sign in again.");
  openAuthModal("login");
}

function renderAuthState() {
  if (!shellEl.authGuestGroup || !shellEl.authUserGroup) return;
  const signedIn = Boolean(shellState.user);
  shellEl.authGuestGroup.hidden = signedIn;
  shellEl.authUserGroup.hidden = !signedIn;
  if (signedIn && shellEl.authUserName) {
    shellEl.authUserName.textContent = shellState.user.displayName || shellState.user.email;
  }
}

function emitAuthChanged() {
  window.dispatchEvent(new CustomEvent("briefready:auth-changed", {
    detail: { user: shellState.user }
  }));
}

function showAuthError(msg) {
  if (!shellEl.authErrorText) return;
  shellEl.authErrorText.textContent = msg;
  shellEl.authErrorText.hidden = false;
}

function hideAuthError() {
  if (!shellEl.authErrorText) return;
  shellEl.authErrorText.textContent = "";
  shellEl.authErrorText.hidden = true;
}

// Auto-initialize shared shell on pages that don't load app.js
if (!document.getElementById("analyzeForm")) {
  document.addEventListener("DOMContentLoaded", () => {
    initShell();
  });
}
