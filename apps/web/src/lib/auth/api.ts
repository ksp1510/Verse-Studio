import { apiFetch } from "@/lib/api/client";

export interface CurrentUser {
  id: string;
  email: string;
  displayName: string;
}

export interface LoginInput {
  email: string;
  password: string;
}

export const authKeys = {
  me: ["auth", "me"] as const,
};

/** apiFetch obtains the CSRF token itself; login needs no extra step. */
export function login(input: LoginInput) {
  return apiFetch<CurrentUser>("/auth/login", { method: "POST", body: input });
}

export function logout() {
  return apiFetch<void>("/auth/logout", { method: "POST" });
}

export function fetchCurrentUser() {
  return apiFetch<CurrentUser>("/auth/me");
}
