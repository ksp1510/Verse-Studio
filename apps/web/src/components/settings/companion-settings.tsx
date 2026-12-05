"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  companionFailureMessage,
  companionKeys,
  getCompanionSettings,
  getCompanionUsage,
  updateCompanionSettings,
} from "@/lib/companion/api";
import { NEEDS_CONNECTION, useOnline } from "@/lib/offline/provider";

const dollars = (n: number) => "$" + n.toFixed(n > 0 && n < 0.01 ? 4 : 2);

function monthName(month: string) {
  const [year, m] = month.split("-").map(Number);
  return new Date(Date.UTC(year, m - 1, 1)).toLocaleDateString("en", { month: "long", year: "numeric", timeZone: "UTC" });
}

/** Settings → Preferences: the companion's switch and this month's spending (ADR 0005 §7–8). */
export function CompanionSettings() {
  const online = useOnline();
  const queryClient = useQueryClient();
  const settings = useQuery({ queryKey: companionKeys.settings(), queryFn: getCompanionSettings, enabled: online });
  const usage = useQuery({ queryKey: companionKeys.usage(), queryFn: getCompanionUsage, enabled: online });
  const toggle = useMutation({
    mutationFn: (on: boolean) => updateCompanionSettings(on),
    onSuccess: (saved) => queryClient.setQueryData(companionKeys.settings(), saved),
  });

  const data = settings.data;
  const enabled = toggle.isPending ? Boolean(toggle.variables) : Boolean(data?.enabled);
  const u = usage.data;
  const share = u && u.budgetUsd > 0 ? Math.min(1, u.spentUsd / u.budgetUsd) : 0;

  return (
    <section aria-labelledby="companion-settings">
      <h2 id="companion-settings" className="font-serif text-xl">
        Companion
      </h2>
      {!online && !data && <p className="mt-1 text-sm text-muted">{NEEDS_CONNECTION}: these settings live on the server.</p>}
      {settings.isError && <p className="mt-1 text-sm text-danger">{companionFailureMessage(settings.error)}</p>}
      {data && !data.available && (
        <p className="mt-1 text-sm text-muted">
          The companion isn&apos;t set up on this server: it needs an OpenAI key (<code>VERSE_OPENAI_API_KEY</code>).
        </p>
      )}

      {data && (
        <div className="mt-4 space-y-5">
          <label className="flex items-start gap-3">
            <input
              type="checkbox"
              className="mt-1"
              checked={enabled}
              disabled={!online || toggle.isPending}
              onChange={(e) => toggle.mutate(e.target.checked)}
            />
            <span>
              <span className="font-medium">Use the companion</span>
              <span className="block text-sm text-muted">
                When it&apos;s off, nothing is sent to OpenAI and the message boxes are greyed out. Your conversations are
                kept.
              </span>
            </span>
          </label>
          {toggle.isError && <p className="text-sm text-danger">{companionFailureMessage(toggle.error)}</p>}

          {u && (
            <div className="rounded-lg border border-border bg-surface p-4 text-sm">
              <div className="flex flex-wrap items-baseline justify-between gap-2">
                <span className="font-medium">{monthName(u.month)}</span>
                <span>
                  {dollars(u.spentUsd)} of {dollars(u.budgetUsd)} · {u.calls} {u.calls === 1 ? "model call" : "model calls"}
                </span>
              </div>
              <div
                className="mt-2 h-2 overflow-hidden rounded-full bg-border"
                role="progressbar"
                aria-label="Spent this month"
                aria-valuemin={0}
                aria-valuemax={100}
                aria-valuenow={Math.round(share * 100)}
              >
                <div className={u.budgetReached ? "h-full bg-danger" : "h-full bg-accent"} style={{ width: share * 100 + "%" }} />
              </div>
              <p className="mt-2 text-muted">
                {u.budgetReached
                  ? "This month's budget is used up. The companion is back next month, or when the budget is raised (VERSE_AI_MONTHLY_BUDGET_USD on the server)."
                  : "An estimate from OpenAI's prices. The companion pauses for the rest of the month if it reaches the budget."}
              </p>
            </div>
          )}
        </div>
      )}
    </section>
  );
}
