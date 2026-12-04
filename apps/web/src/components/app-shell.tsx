"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";
import { ApiError } from "@/lib/api/client";
import { authKeys, fetchCurrentUser, logout } from "@/lib/auth/api";
import { isActive, navigation } from "@/lib/navigation";

/**
 * Authenticated layout: confirms the session with the API, then renders the
 * navigation from TDD §13. Any 401 sends the user back to /login.
 */
export function AppShell({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const router = useRouter();
  const queryClient = useQueryClient();
  const me = useQuery({ queryKey: authKeys.me, queryFn: fetchCurrentUser });

  const unauthorized = me.error instanceof ApiError && me.error.isUnauthorized;

  useEffect(() => {
    if (unauthorized) router.replace(`/login?next=${encodeURIComponent(pathname)}`);
  }, [unauthorized, pathname, router]);

  const signOut = useMutation({
    mutationFn: logout,
    onSettled: () => {
      queryClient.clear();
      router.replace("/login");
    },
  });

  if (me.isPending || unauthorized) {
    return (
      <div className="flex min-h-screen items-center justify-center text-muted" role="status">
        Opening your studio…
      </div>
    );
  }

  if (me.isError) {
    return (
      <div className="flex min-h-screen flex-col items-center justify-center gap-3 px-4 text-center" role="alert">
        <p>Verse Studio couldn&apos;t reach the server.</p>
        <button className="rounded-md border border-border px-3 py-1.5" onClick={() => me.refetch()}>
          Try again
        </button>
      </div>
    );
  }

  return (
    <div className="flex min-h-screen">
      <aside className="hidden w-60 shrink-0 border-r border-border bg-surface md:flex md:flex-col">
        <div className="px-5 py-5 font-serif text-xl">Verse Studio</div>
        <nav aria-label="Main" className="flex-1 space-y-5 overflow-y-auto px-3 pb-4">
          {navigation.map((group) => (
            <div key={group.label}>
              <p className="px-2 pb-1 text-xs font-semibold uppercase tracking-wide text-muted">{group.label}</p>
              <ul className="space-y-0.5">
                {group.items.map((item) => {
                  const active = isActive(item.href, pathname);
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
        <div className="border-t border-border px-5 py-4 text-sm">
          <p className="truncate font-medium">{me.data.displayName}</p>
          <button
            className="mt-1 text-muted underline-offset-2 hover:underline"
            onClick={() => signOut.mutate()}
            disabled={signOut.isPending}
          >
            Sign out
          </button>
        </div>
      </aside>
      <main className="flex-1 px-6 py-8 md:px-10">{children}</main>
    </div>
  );
}
