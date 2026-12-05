"use client";

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useEffect, useState, type ReactNode } from "react";
import { ApiError } from "@/lib/api/client";
import { SyncProvider } from "@/lib/offline/provider";
import { subscribeTheme } from "@/lib/theme";

/**
 * Never retry auth failures, or requests that couldn't reach the server
 * (offline: say so at once; queries refetch when the connection returns).
 */
function shouldRetry(error: unknown) {
  return !(error instanceof ApiError && (error.isUnauthorized || error.status === 403 || error.isNetworkError));
}

export function makeQueryClient() {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 30_000,
        // Screens read the local copy, which works offline: never wait for the
        // browser to report a connection (React Query's default pauses them).
        networkMode: "always",
        retry: (failureCount, error) => shouldRetry(error) && failureCount < 2,
      },
      mutations: { networkMode: "always" },
    },
  });
}

export function Providers({ children }: { children: ReactNode }) {
  const [client] = useState(makeQueryClient);
  // Follow a theme chosen in another tab.
  useEffect(() => subscribeTheme(() => undefined), []);
  return (
    <QueryClientProvider client={client}>
      <SyncProvider>{children}</SyncProvider>
    </QueryClientProvider>
  );
}
