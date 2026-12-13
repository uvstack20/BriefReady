import { API_BASE } from "./config.js";

const REQUEST_TIMEOUT_MS = 15000;
const AUTH_TOKEN_KEY = "briefready_auth_token";

export function getAuthToken() {
  try {
    return window.localStorage.getItem(AUTH_TOKEN_KEY);
  } catch {
    return null;
  }
}

export function setAuthToken(token) {
  try {
    if (token) {
      window.localStorage.setItem(AUTH_TOKEN_KEY, token);
    } else {
      window.localStorage.removeItem(AUTH_TOKEN_KEY);
    }
  } catch {
    // Ignore storage quota/permission errors
  }
}

export function clearAuthToken() {
  setAuthToken(null);
}

async function request(path, options = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
  const token = getAuthToken();

  const headers = {
    Accept: "application/json",
    ...(options.body ? { "Content-Type": "application/json" } : {}),
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
    ...(options.headers || {})
  };

  try {
    const response = await fetch(`${API_BASE}${path}`, {
      ...options,
      headers,
      signal: controller.signal
    });

    if (!response.ok) {
      let message = `Request failed (${response.status})`;
      let fieldErrors = {};
      try {
        const errBody = await response.json();
        if (errBody && errBody.message) {
          message = errBody.message;
        }
        if (errBody && errBody.fieldErrors) {
          fieldErrors = errBody.fieldErrors;
        }
      } catch {
        // Response was not JSON; keep fallback HTTP message
      }
      const err = new Error(message);
      err.status = response.status;
      err.fieldErrors = fieldErrors;
      throw err;
    }

    if (response.status === 204) {
      return null;
    }

    const contentType = response.headers.get("content-type") || "";
    if (contentType.includes("application/json")) {
      return await response.json();
    }
    return await response.text();
  } catch (error) {
    if (error.name === "AbortError") {
      const timeoutErr = new Error(`Request timed out after 15 seconds while contacting ${API_BASE}.`);
      timeoutErr.isNetworkError = true;
      throw timeoutErr;
    }
    if (error instanceof TypeError) {
      const netErr = new Error(`Can't reach the BriefReady server at ${API_BASE}. Is the backend running?`);
      netErr.isNetworkError = true;
      throw netErr;
    }
    throw error;
  } finally {
    clearTimeout(timer);
  }
}

export async function checkHealth() {
  const baseRoot = API_BASE.replace(/\/api\/?$/, "");
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 5000);
  try {
    const response = await fetch(`${baseRoot}/actuator/health`, { signal: controller.signal });
    return response.ok;
  } catch {
    return false;
  } finally {
    clearTimeout(timer);
  }
}

/* --------------------------- Auth --------------------------- */

export function registerAccount(displayName, email, password) {
  return request("/auth/register", {
    method: "POST",
    body: JSON.stringify({ displayName, email, password })
  });
}

export function loginAccount(email, password) {
  return request("/auth/login", {
    method: "POST",
    body: JSON.stringify({ email, password })
  });
}

export function fetchCurrentUser() {
  return request("/auth/me");
}

export function logoutAccount() {
  return request("/auth/logout", { method: "POST" });
}

/* ------------------------- Projects ------------------------- */

export function analyzePreview(originalRequest, showAllQuestions = false) {
  const qs = showAllQuestions ? "?all=true" : "";
  return request(`/analyze${qs}`, {
    method: "POST",
    body: JSON.stringify({ originalRequest })
  });
}

export function createProject(projectName, originalRequest, showAllQuestions = false) {
  const qs = showAllQuestions ? "?all=true" : "";
  return request(`/projects${qs}`, {
    method: "POST",
    body: JSON.stringify({
      projectName: projectName || null,
      originalRequest
    })
  });
}

export function listProjects(page = 0, size = 20) {
  return request(`/projects?page=${page}&size=${size}`);
}

export function getProject(projectId, showAllQuestions = false) {
  const qs = showAllQuestions ? "?all=true" : "";
  return request(`/projects/${projectId}${qs}`);
}

export function updateProject(projectId, payload) {
  return request(`/projects/${projectId}`, {
    method: "PUT",
    body: JSON.stringify(payload)
  });
}

export function deleteProject(projectId) {
  return request(`/projects/${projectId}`, {
    method: "DELETE"
  });
}

export function reanalyzeProject(projectId, showAllQuestions = false) {
  const qs = showAllQuestions ? "?all=true" : "";
  return request(`/projects/${projectId}/reanalyze${qs}`, {
    method: "POST"
  });
}

export function updateBrief(projectId, content, fields) {
  return request(`/projects/${projectId}/brief`, {
    method: "PUT",
    body: JSON.stringify({ content, fields })
  });
}

export function getBriefHistory(projectId) {
  return request(`/projects/${projectId}/briefs`);
}

export function updateDeliverable(projectId, deliverableId, payload) {
  return request(`/projects/${projectId}/deliverables/${deliverableId}`, {
    method: "PATCH",
    body: JSON.stringify(payload)
  });
}

export function addDeliverable(projectId, text) {
  return request(`/projects/${projectId}/deliverables`, {
    method: "POST",
    body: JSON.stringify({ text })
  });
}

export function updateQuestion(projectId, questionId, payload) {
  return request(`/projects/${projectId}/questions/${questionId}`, {
    method: "PATCH",
    body: JSON.stringify(payload)
  });
}

export function exportProject(projectId, format = "markdown") {
  return request(`/projects/${projectId}/export?format=${encodeURIComponent(format)}`, {
    headers: { Accept: "text/markdown, text/plain" }
  });
}
