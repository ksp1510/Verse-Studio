"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { type ReactNode, useEffect, useRef, useSyncExternalStore } from "react";
import { useCompanionStatus } from "@/lib/companion/use-companion-status";
import { browserZone, getInsights, type Insights, insightsFailureMessage, insightsKeys, reflect } from "@/lib/insights/api";
import { heatmapCells, languageLabel, level, monthLabel, monthStarts, PART_HOURS, PARTS, WEEKDAYS } from "@/lib/insights/model";
import { NEEDS_CONNECTION, useOnline } from "@/lib/offline/provider";
import { displayTitle } from "@/lib/poems/format";
import { KINDS } from "@/lib/publishing/model";

const noSubscription = () => () => {};

/** The browser's time zone; null while rendering on the server. */
function useZone(): string | null {
  return useSyncExternalStore(noSubscription, browserZone, () => null);
}

const n = (value: number) => value.toLocaleString();

/** Creative Insights (PRD INS-02 to INS-11). */
export function InsightsPage() {
  const online = useOnline();
  const zone = useZone();
  const insights = useQuery({
    queryKey: insightsKeys.get(zone ?? ""),
    queryFn: () => getInsights(zone!),
    enabled: online && Boolean(zone),
  });

  return (
    <section className="mx-auto max-w-5xl">
      <h1 className="font-serif text-3xl">Creative Insights</h1>
      <p className="mt-2 text-muted">Your writing, shown back to you: when and how much you write, what you return to, and what reached people.</p>
      {!online && <p className="mt-6 text-sm text-muted">{NEEDS_CONNECTION}: insights are worked out on the server.</p>}
      {online && insights.isPending && <p className="mt-6 text-muted" role="status">Looking through your work…</p>}
      {insights.isError && <p role="alert" className="mt-6 text-danger">{insightsFailureMessage(insights.error)}</p>}
      {insights.data && zone && (insights.data.totals.poems === 0 ? <Empty /> : <Sections data={insights.data} zone={zone} />)}
    </section>
  );
}

function Empty() {
  return (
    <p className="mt-8 text-muted">
      Nothing to show yet. Insights appear as you write:{" "}
      <Link href="/library" className="underline-offset-2 hover:underline">
        start a poem
      </Link>{" "}
      or import your earlier work.
    </p>
  );
}

function Sections({ data, zone }: { data: Insights; zone: string }) {
  return (
    <div className="mt-8 space-y-12">
      <Noticed data={data} zone={zone} />
      <Glance data={data} />
      <Section id="activity" title="Activity">
        <Heatmap data={data} />
      </Section>
      <div className="grid gap-12 lg:grid-cols-2">
        <Section id="months" title="Poems by month">
          <Months data={data} />
        </Section>
        <Section id="rhythm" title="When you write">
          <Rhythm data={data} />
        </Section>
      </div>
      <div className="grid gap-12 lg:grid-cols-2">
        <Section id="languages" title="Languages">
          <Languages data={data} />
        </Section>
        <Section id="themes" title="Themes">
          <Themes data={data} />
        </Section>
      </div>
      <Section id="collections" title="Collections">
        <Collections data={data} />
      </Section>
      <Section id="publishing" title="Publishing">
        <Publishing data={data} />
      </Section>
      <Section id="timeline" title="Timeline">
        <Timeline data={data} />
      </Section>
    </div>
  );
}

function Section({ id, title, children }: { id: string; title: string; children: ReactNode }) {
  return (
    <section aria-labelledby={`${id}-heading`}>
      <h2 id={`${id}-heading`} className="font-serif text-xl">
        {title}
      </h2>
      <div className="mt-4">{children}</div>
    </section>
  );
}

// ---- Noticed and the reflection -------------------------------------------

function Noticed({ data, zone }: { data: Insights; zone: string }) {
  const companion = useCompanionStatus();
  const reflection = useMutation({ mutationFn: () => reflect(zone) });
  return (
    <section aria-labelledby="noticed-heading" className="rounded-lg border border-border bg-surface p-5">
      <h2 id="noticed-heading" className="font-serif text-xl">
        Noticed
      </h2>
      {data.noticed.length === 0 ? (
        <p className="mt-2 text-sm text-muted">Nothing stands out right now.</p>
      ) : (
        <ul className="mt-3 space-y-2">
          {data.noticed.map((o) => (
            <li key={o.kind} className="flex gap-2">
              <span aria-hidden className="text-accent">
                •
              </span>
              <span>
                {o.text}{" "}
                {o.href && (
                  <Link href={o.href} className="whitespace-nowrap text-sm text-accent underline-offset-2 hover:underline">
                    {o.href.startsWith("/write") ? "Open it" : o.href.startsWith("/library") ? "See them" : "Go there"} →
                  </Link>
                )}
              </span>
            </li>
          ))}
        </ul>
      )}
      <div className="mt-4 border-t border-border pt-4">
        <button
          type="button"
          disabled={!companion.ready || reflection.isPending}
          title={companion.ready ? undefined : companion.reason}
          onClick={() => reflection.mutate()}
          className="rounded-md border border-border px-3 py-1.5 text-sm hover:bg-border/40 disabled:opacity-50"
        >
          {reflection.isPending ? "Reflecting…" : reflection.data ? "Ask again" : "Ask the companion about this month"}
        </button>
        {reflection.data && (
          <blockquote className="mt-3 border-l-2 border-accent pl-4 font-serif leading-7" aria-live="polite">
            {reflection.data.reflection}
          </blockquote>
        )}
        {reflection.isError && (
          <p role="alert" className="mt-2 text-sm text-danger">
            {insightsFailureMessage(reflection.error)}
          </p>
        )}
        <p className="mt-2 text-xs text-muted">
          The companion sees this month&apos;s numbers and poem titles, not the poems. Kept-away poems are left out.
        </p>
      </div>
    </section>
  );
}

// ---- At a glance ------------------------------------------------------------

function Glance({ data }: { data: Insights }) {
  const t = data.totals;
  const tiles: [string, string, string?][] = [
    [n(t.poems), "poems", `${n(t.finished)} finished · ${n(t.revising)} revising · ${n(t.draft)} drafts`],
    [n(t.words), "words"],
    [n(t.languages), t.languages === 1 ? "language" : "languages"],
    [n(t.collections), t.collections === 1 ? "collection" : "collections"],
    [n(t.posted), "posted"],
    [n(t.daysWrittenThisYear), "days written this year"],
  ];
  return (
    <section aria-label="At a glance">
      <ul className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-6">
        {tiles.map(([value, label, detail]) => (
          <li key={label} className="rounded-lg border border-border bg-surface p-3">
            <p className="font-serif text-2xl">{value}</p>
            <p className="text-sm text-muted">{label}</p>
            {detail && <p className="mt-1 text-xs text-muted">{detail}</p>}
          </li>
        ))}
      </ul>
    </section>
  );
}

// ---- Activity -----------------------------------------------------------------

const SHADES = ["var(--border)", "color-mix(in oklab, var(--accent) 45%, transparent)", "color-mix(in oklab, var(--accent) 65%, transparent)", "color-mix(in oklab, var(--accent) 85%, transparent)", "var(--accent)"];

function Heatmap({ data }: { data: Insights }) {
  const { cells, weeks } = heatmapCells(data.activity.days);
  // A label needs about three columns: drop one that would run off the end.
  const months = monthStarts(cells).filter((m) => m.column <= weeks - 3);
  const scroller = useRef<HTMLDivElement>(null);
  // Open at the most recent weeks when the year doesn't fit (phones).
  useEffect(() => {
    if (scroller.current) scroller.current.scrollLeft = scroller.current.scrollWidth;
  }, [weeks]);
  const size = 11;
  const gap = 3;
  const left = 28;
  const top = 16;
  const a = data.activity;
  return (
    <div>
      <p className="text-sm">
        {n(a.activeDays)} days with writing in the last year. Current streak:{" "}
        <strong>{a.currentStreak === 1 ? "1 day" : `${n(a.currentStreak)} days`}</strong>; longest:{" "}
        <strong>{a.longestStreak === 1 ? "1 day" : `${n(a.longestStreak)} days`}</strong>.
      </p>
      <div ref={scroller} className="mt-3 overflow-x-auto">
        <svg
          role="img"
          aria-label={`A year of writing activity: ${a.activeDays} days with writing`}
          width={left + weeks * (size + gap)}
          height={top + 7 * (size + gap)}
          className="text-muted"
        >
          {months.map((m) => (
            <text key={`${m.column}-${m.label}`} x={left + m.column * (size + gap)} y={10} fontSize={10} fill="currentColor">
              {m.label}
            </text>
          ))}
          {["Mon", "Wed", "Fri"].map((d, i) => (
            <text key={d} x={0} y={top + (i * 2) * (size + gap) + size - 2} fontSize={10} fill="currentColor">
              {d}
            </text>
          ))}
          {cells.map((c) => (
            <rect
              key={c.date}
              x={left + c.column * (size + gap)}
              y={top + c.row * (size + gap)}
              width={size}
              height={size}
              rx={2}
              fill={SHADES[level(c.count)]}
            >
              <title>{`${c.date}: ${c.count === 0 ? "nothing" : `${c.count} ${c.count === 1 ? "change" : "changes"}`}`}</title>
            </rect>
          ))}
        </svg>
      </div>
      <p className="mt-1 text-xs text-muted">Each square is a day: poems written or edited and versions saved. Darker means more.</p>
    </div>
  );
}

// ---- Months and rhythm ------------------------------------------------------------

function Months({ data }: { data: Insights }) {
  const max = Math.max(1, ...data.months.map((m) => m.poems));
  return (
    <div>
      <div className="flex h-40 items-end gap-1.5" aria-hidden>
        {data.months.map((m) => (
          <div key={m.month} className="flex h-full flex-1 flex-col items-center justify-end gap-1">
            <span className="text-xs text-muted">{m.poems || ""}</span>
            <div className="w-full rounded-t bg-accent/70" style={{ height: `${(m.poems / max) * 100}%`, minHeight: m.poems ? 2 : 0 }} />
            <span className="text-[10px] text-muted">{monthLabel(m.month)}</span>
          </div>
        ))}
      </div>
      <table className="sr-only">
        <caption>Poems written per month</caption>
        <thead>
          <tr>
            <th scope="col">Month</th>
            <th scope="col">Poems</th>
            <th scope="col">Words</th>
          </tr>
        </thead>
        <tbody>
          {data.months.map((m) => (
            <tr key={m.month}>
              <th scope="row">{monthLabel(m.month, "long")}</th>
              <td>{m.poems}</td>
              <td>{m.words}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function Rhythm({ data }: { data: Insights }) {
  const { counts, total } = data.rhythm;
  const max = Math.max(1, ...counts.flat());
  if (total === 0) return <p className="text-sm text-muted">No poems written in the last year.</p>;
  return (
    <div>
      <table className="w-full table-fixed border-separate border-spacing-1 text-xs">
        <caption className="sr-only">Poems written in the last year, by day of the week and part of the day</caption>
        <thead>
          <tr>
            <td />
            {PARTS.map((p, i) => (
              <th key={p} scope="col" title={PART_HOURS[i]} className="font-normal text-muted">
                {p}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {WEEKDAYS.map((day, d) => (
            <tr key={day}>
              <th scope="row" className="w-10 text-left font-normal text-muted">
                {day.slice(0, 3)}
              </th>
              {counts[d].map((c, p) => (
                <td
                  key={p}
                  className="h-7 rounded text-center"
                  style={{ background: c ? `color-mix(in oklab, var(--accent) ${15 + (c / max) * 85}%, transparent)` : "var(--border)" }}
                >
                  <span className={c / max > 0.6 ? "text-accent-foreground" : ""}>{c || ""}</span>
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
      <p className="mt-2 text-xs text-muted">{n(total)} poems written in the last year, by when you started them.</p>
    </div>
  );
}

// ---- Languages and themes ---------------------------------------------------------

function Languages({ data }: { data: Insights }) {
  const max = Math.max(1, ...data.languages.map((l) => l.poems));
  return (
    <ul className="space-y-3">
      {data.languages.map((l) => (
        <li key={l.language}>
          <div className="flex justify-between text-sm">
            <span>{languageLabel(l.language)}</span>
            <span className="text-muted">
              {n(l.poems)} {l.poems === 1 ? "poem" : "poems"} · {n(l.words)} words
            </span>
          </div>
          <div className="mt-1 h-2 rounded bg-border" aria-hidden>
            <div className="h-2 rounded bg-accent/70" style={{ width: `${(l.poems / max) * 100}%` }} />
          </div>
        </li>
      ))}
    </ul>
  );
}

function Themes({ data }: { data: Insights }) {
  if (data.tags.length === 0) return <p className="text-sm text-muted">No tags yet. Tags on your poems show up here.</p>;
  return (
    <div>
      <ul className="flex flex-wrap gap-2">
        {data.tags.map((t) => (
          <li key={t.tag}>
            <Link
              href={`/library?tag=${encodeURIComponent(t.tag)}`}
              className={`inline-flex items-center gap-1 rounded-full border px-3 py-1 text-sm hover:underline ${t.rising ? "border-accent bg-accent/10" : "border-border bg-surface"}`}
            >
              {t.tag} <span className="text-muted">{t.poems}</span>
              {t.rising && <span className="text-xs text-accent">↑ rising</span>}
            </Link>
          </li>
        ))}
      </ul>
      <p className="mt-2 text-xs text-muted">Your most used tags. Rising: in more poems in the last three months than the three before.</p>
    </div>
  );
}

// ---- Collections, publishing, timeline -------------------------------------------------

function Collections({ data }: { data: Insights }) {
  if (data.collections.length === 0) return <p className="text-sm text-muted">No collections yet.</p>;
  return (
    <ul className="grid gap-4 sm:grid-cols-2">
      {data.collections.map((c) => (
        <li key={c.id} className="rounded-lg border border-border bg-surface p-4">
          <Link href={`/collections/${c.id}`} className="font-medium underline-offset-2 hover:underline" dir="auto">
            {displayTitle(c.title)}
          </Link>
          <p className="mt-1 text-sm text-muted">
            {c.finished} of {c.poems} finished · {c.revising} revising · {c.draft} drafts · {n(c.words)} words
          </p>
          <div
            className="mt-2 h-2 rounded bg-border"
            role="progressbar"
            aria-label={`${c.title}: poems finished`}
            aria-valuemin={0}
            aria-valuemax={c.poems}
            aria-valuenow={c.finished}
          >
            <div className="h-2 rounded bg-success" style={{ width: `${c.poems ? (c.finished / c.poems) * 100 : 0}%` }} />
          </div>
        </li>
      ))}
    </ul>
  );
}

function Publishing({ data }: { data: Insights }) {
  const p = data.publishing;
  if (p.posted === 0) {
    return (
      <p className="text-sm text-muted">
        Nothing posted yet. Plan posts in the{" "}
        <Link href="/publishing" className="underline-offset-2 hover:underline">
          Publishing Manager
        </Link>
        .
      </p>
    );
  }
  return (
    <div className="space-y-4 text-sm">
      <p>
        {n(p.posted)} posted ({n(p.feed)} feed {p.feed === 1 ? "post" : "posts"}, {n(p.story)} {p.story === 1 ? "story" : "stories"}).{" "}
        {p.withEngagement > 0
          ? `With engagement recorded on ${n(p.withEngagement)}: ${n(p.likes)} likes, ${n(p.comments)} comments, ${n(p.saves)} saves${p.reach ? `, ${n(p.reach)} accounts reached` : ""}.`
          : "Add likes and saves to posted posts to see what reached people."}
      </p>
      {p.top.length > 0 && (
        <table className="w-full text-left">
          <caption className="mb-2 text-left font-medium">Posts that reached people most</caption>
          <thead className="text-xs text-muted">
            <tr>
              <th scope="col" className="py-1 font-normal">Poem</th>
              <th scope="col" className="font-normal">Kind</th>
              <th scope="col" className="text-right font-normal">Likes</th>
              <th scope="col" className="text-right font-normal">Comments</th>
              <th scope="col" className="text-right font-normal">Saves</th>
            </tr>
          </thead>
          <tbody>
            {p.top.map((t) => (
              <tr key={t.id} className="border-t border-border">
                <td className="py-1.5">
                  <Link href={`/publishing/${t.id}`} className="underline-offset-2 hover:underline" dir="auto">
                    {displayTitle(t.title)}
                  </Link>
                </td>
                <td>{KINDS[t.kind]}</td>
                <td className="text-right">{t.likes ?? "–"}</td>
                <td className="text-right">{t.comments ?? "–"}</td>
                <td className="text-right">{t.saves ?? "–"}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {p.byLanguage.length > 1 && (
        <p>
          Average likes by language:{" "}
          {p.byLanguage.map((a) => `${languageLabel(a.key)} ${n(Math.round(a.likes))} (${a.posts} ${a.posts === 1 ? "post" : "posts"})`).join(" · ")}.
        </p>
      )}
      {p.byKind.length > 1 && (
        <p>
          Average likes by kind: {p.byKind.map((a) => `${KINDS[a.key as "FEED" | "STORY"]} ${n(Math.round(a.likes))}`).join(" · ")}.
        </p>
      )}
    </div>
  );
}

function Timeline({ data }: { data: Insights }) {
  if (data.timeline.length === 0) return null;
  return (
    <ol className="space-y-3 border-l border-border pl-5">
      {[...data.timeline].reverse().map((m) => (
        <li key={`${m.kind}-${m.date}-${m.text}`} className="relative">
          <span aria-hidden className="absolute -left-[1.6rem] top-1.5 h-2.5 w-2.5 rounded-full bg-accent" />
          <p className="text-xs text-muted">
            {new Date(m.date).toLocaleDateString(undefined, { day: "numeric", month: "long", year: "numeric" })}
          </p>
          {m.href ? (
            <Link href={m.href} className="underline-offset-2 hover:underline" dir="auto">
              {m.text}
            </Link>
          ) : (
            <p dir="auto">{m.text}</p>
          )}
        </li>
      ))}
    </ol>
  );
}
