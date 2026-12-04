"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { Suspense, useEffect, type ReactNode } from "react";
import { ApiError } from "@/lib/api/client";
import { authKeys, fetchCurrentUser, logout } from "@/lib/auth/api";
import { isActive, navigation } from "@/lib/navigation";
import { useOfflineSync, useSyncForAccount } from "@/lib/offline/provider";
import { SyncStatusIndicator } from "./sync-status";

/**
 * Authenticated layout: confirms the session with the API, then renders the
 * navigation from TDD §13. Any 401 sends the user back to /login.
 */
export function AppShell({ children }: { children: ReactNode }) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const me = useQuery({ queryKey: authKeys.me, queryFn: fetchCurrentUser });

  const unauthorized = me.error instanceof ApiError && me.error.isUnauthorized;

  useEffect(() => {
    // Read the path here rather than with usePathname(): effects only run in the
    // browser, so the shell stays prerenderable on dynamic routes.
    if (unauthorized) router.replace(`/login?next=${encodeURIComponent(window.location.pathname)}`);
  }, [unauthorized, router]);

  const sync = useOfflineSync();
  useSyncForAccount(me.data?.id);

  const signOut = useMutation({
    mutationFn: logout,
    onSettled: async () => {
      // Nothing of the writer's stays in this browser after signing out.
      sync?.scheduler.stop();
      await sync?.engine.forget();
      queryClient.clear();
      router.replace("/login");
    },
  });

  function confirmSignOut() {
    const pending = sync?.engine.currentStatus.pending ?? 0;
    if (
      pending > 0 &&
      !window.confirm(
        `${pending} ${pending === 1 ? "change hasn't" : "changes haven't"} reached the server yet. ` +
          "Signing out now loses them. Sign out anyway?",
      )
    ) {
      return;
    }
    signOut.mutate();
  }

  // The page always renders, even before the session is confirmed: Next.js validates
  // every segment for instant navigation, and one tree in every state means the page
  // is not remounted once the check finishes. The API protects the data regardless.
  const ready = me.isSuccess && !unauthorized;
  const unreachable = me.isError && !unauthorized;

  return (
    <>
      {!ready &&
        (unreachable ? (
          <div className="flex min-h-screen flex-col items-center justify-center gap-3 px-4 text-center" role="alert">
            <p>Verse Studio couldn&apos;t reach the server.</p>
            <button className="rounded-md border border-border px-3 py-1.5" onClick={() => me.refetch()}>
              Try again
            </button>
          </div>
        ) : (
          <div className="flex min-h-screen items-center justify-center text-muted" role="status">
            Opening your studio…
          </div>
        ))}
      <div className="flex min-h-screen" hidden={!ready}>
        <aside className="hidden w-60 shrink-0 border-r border-border bg-surface md:flex md:flex-col">
          <div className="px-5 py-5 font-serif text-xl">Verse Studio</div>
          <Suspense fallback={<MainNav pathname={null} />}>
            <ActiveMainNav />
          </Suspense>
          <div className="space-y-2 border-t border-border px-5 py-4 text-sm">
            <SyncStatusIndicator />
            <p className="truncate font-medium">{me.data?.displayName}</p>
            <button
              className="text-muted underline-offset-2 hover:underline"
              onClick={confirmSignOut}
              disabled={signOut.isPending}
            >
              Sign out
            </button>
          </div>
        </aside>
        <main className="flex-1 px-6 py-8 md:px-10">{children}</main>
      </div>
    </>
  );
}

/** Reads the URL, so it renders inside <Suspense>; the fallback is the same nav without highlighting. */
function ActiveMainNav() {
  return <MainNav pathname={usePathname()} />;
}

function MainNav({ pathname }: { pathname: string | null }) {
  return (
    <nav aria-label="Main" className="flex-1 space-y-5 overflow-y-auto px-3 pb-4">
      {navigation.map((group) => (
        <div key={group.label}>
          <p className="px-2 pb-1 text-xs font-semibold uppercase tracking-wide text-muted">{group.label}</p>
          <ul className="space-y-0.5">
            {group.items.map((item) => {
              const active = pathname !== null && isActive(item.href, pathname);
              return (
                <li key={item.href}>
                  <Link
                    href={item.href}
                    aria-current={active ? "page" : undefined}
                    className={`block rounded-md px-2 py-1.5 text-sm ${
                      active ? "bg-accent/10 font-medium text-accent" : "hover:bg-border/40"
                    }`}
                  >
                    {item.label}
                  </Link>
                </li>
              );
            })}
          </ul>
        </div>
      ))}
    </nav>
  );
}
