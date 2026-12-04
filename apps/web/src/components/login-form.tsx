"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useRouter, useSearchParams } from "next/navigation";
import { useState, type FormEvent } from "react";
import { ApiError } from "@/lib/api/client";
import { authKeys, login } from "@/lib/auth/api";
import { safeRedirectPath } from "@/lib/auth/redirect";

function messageFor(error: unknown): string {
  if (!(error instanceof ApiError)) return "Something went wrong. Please try again.";
  if (error.isNetworkError) return "Can't reach Verse Studio. Check your connection and try again.";
  if (error.status === 401) return "That email and password don't match.";
  if (error.status === 429) return "Too many attempts. Wait a few minutes before trying again.";
  if (error.status === 400) return "Enter a valid email and your password.";
  return error.message;
}

export function LoginForm() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const queryClient = useQueryClient();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");

  const mutation = useMutation({
    mutationFn: login,
    onSuccess: (user) => {
      queryClient.setQueryData(authKeys.me, user);
      router.replace(safeRedirectPath(searchParams.get("next")));
    },
  });

  function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    mutation.mutate({ email: email.trim(), password });
  }

  return (
    <form onSubmit={onSubmit} className="space-y-4" noValidate>
      <div className="space-y-1">
        <label htmlFor="email" className="block text-sm font-medium">
          Email
        </label>
        <input
          id="email"
          type="email"
          autoComplete="username"
          required
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          className="w-full rounded-md border border-border bg-surface px-3 py-2"
        />
      </div>
      <div className="space-y-1">
        <label htmlFor="password" className="block text-sm font-medium">
          Password
        </label>
        <input
          id="password"
          type="password"
          autoComplete="current-password"
          required
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          className="w-full rounded-md border border-border bg-surface px-3 py-2"
        />
      </div>
      {mutation.isError && (
        <p role="alert" className="text-sm text-danger">
          {messageFor(mutation.error)}
        </p>
      )}
      <button
        type="submit"
        disabled={mutation.isPending || !email || !password}
        className="w-full rounded-md bg-accent px-3 py-2 font-medium text-accent-foreground disabled:opacity-60"
      >
        {mutation.isPending ? "Signing in…" : "Sign in"}
      </button>
    </form>
  );
}
