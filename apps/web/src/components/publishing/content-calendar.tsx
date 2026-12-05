"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useState, useSyncExternalStore } from "react";
import { PoemPicker } from "@/components/poems/poem-picker";
import { NEEDS_CONNECTION, useOnline } from "@/lib/offline/provider";
import { useStudio } from "@/lib/offline/studio";
import { poemKeys } from "@/lib/poems/api";
import { displayTitle } from "@/lib/poems/format";
import { listPosts, publishingFailureMessage, publishingKeys } from "@/lib/publishing/api";
import {
  addMonths,
  dayKey,
  dayLabel,
  eveningOf,
  gridRange,
  type Month,
  monthGrid,
  monthLabel,
  monthOf,
  WEEKDAYS,
} from "@/lib/publishing/calendar";
import { groupOf, type Post, STATUSES } from "@/lib/publishing/model";
import { useNewPost } from "@/lib/publishing/use-new-post";

const chipTone = {
  due: "border-warning/60 bg-warning/10",
  drafts: "border-border bg-background",
  scheduled: "border-accent/50 bg-accent/10",
  approved: "border-accent/50 bg-accent/10",
  posted: "border-success/50 bg-success/10",
} as const;

const noSubscription = () => () => {};

/** Today (yyyy-mm-dd) in the browser; null while rendering on the server, which can't know the writer's day. */
function useToday(): string | null {
  return useSyncExternalStore(noSubscription, () => dayKey(new Date()), () => null);
}

/** The Content Calendar (PRD PUB-08): a month of posts, and a new one on any day. */
export function ContentCalendar() {
  const today = useToday();
  if (!today) return <p className="text-muted" role="status">Opening the calendar…</p>;
  return <MonthView today={today} />;
}

function MonthView({ today }: { today: string }) {
  const online = useOnline();
  const studio = useStudio();
  const [month, setMonth] = useState<Month>(() => monthOf(new Date(`${today}T12:00:00`)));
  const [planning, setPlanning] = useState<Date | null>(null);
  const newPost = useNewPost();
  const range = gridRange(month);
  const posts = useQuery({ queryKey: publishingKeys.list(range), queryFn: () => listPosts(range), enabled: online });
  const now = new Date();

  const byDay = new Map<string, Post[]>();
  for (const post of posts.data ?? []) {
    const key = dayKey(new Date(post.scheduledAt!));
    byDay.set(key, [...(byDay.get(key) ?? []), post]);
  }
  const weeks = monthGrid(month);
  const daysThisMonth = weeks.flat().filter((d) => d.getMonth() === month.month);

  return (
    <section className="mx-auto max-w-6xl">
      <h1 className="font-serif text-3xl">Content Calendar</h1>
      <p className="mt-2 text-muted">
        Your Instagram posts by date. Plan one on any day; open one to finish or post it.{" "}
        <Link href="/publishing" className="underline-offset-2 hover:underline">
          All posts in the Publishing Manager
        </Link>
      </p>
      {!online && <p className="mt-6 text-sm text-muted">{NEEDS_CONNECTION}: posts are kept on the server.</p>}
      {online && (
        <>
          <div className="mt-6 flex flex-wrap items-center gap-2">
            <h2 className="w-full font-serif text-xl sm:mr-auto sm:w-auto" aria-live="polite">
              {monthLabel(month)}
            </h2>
            <button type="button" onClick={() => setMonth(addMonths(month, -1))} className="rounded-md border border-border px-3 py-1.5 text-sm hover:bg-border/40">
              ← Previous
            </button>
            <button type="button" onClick={() => setMonth(monthOf(new Date()))} className="rounded-md border border-border px-3 py-1.5 text-sm hover:bg-border/40">
              Today
            </button>
            <button type="button" onClick={() => setMonth(addMonths(month, 1))} className="rounded-md border border-border px-3 py-1.5 text-sm hover:bg-border/40">
              Next →
            </button>
          </div>
          {posts.isError && <p className="mt-3 text-sm text-danger">{publishingFailureMessage(posts.error)}</p>}
          {planning && (
            <PoemPicker
              heading={`Plan a post on ${dayLabel(planning)}`}
              disabled={newPost.isPending}
              onCancel={() => setPlanning(null)}
              onChoose={(poemId) => studio && newPost.mutate({ studio, poemId, scheduledAt: eveningOf(planning) })}
              error={newPost.isError ? publishingFailureMessage(newPost.error) : null}
            />
          )}

          {/* The month as a grid, from small screens up. */}
          <table className="mt-4 hidden w-full table-fixed border-collapse text-sm sm:table" aria-label={`Posts in ${monthLabel(month)}`}>
            <thead>
              <tr>
                {WEEKDAYS.map((d) => (
                  <th key={d} scope="col" className="pb-2 text-left text-xs font-semibold uppercase tracking-wide text-muted">
                    {d}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {weeks.map((week) => (
                <tr key={dayKey(week[0])}>
                  {week.map((day) => {
                    const key = dayKey(day);
                    const inMonth = day.getMonth() === month.month;
                    return (
                      <td key={key} className={`h-28 border border-border p-1.5 align-top ${inMonth ? "bg-surface" : "bg-border/20 text-muted"}`}>
                        <div className="flex items-center justify-between">
                          <span
                            className={key === today ? "rounded-full bg-accent px-1.5 font-medium text-accent-foreground" : ""}
                            aria-current={key === today ? "date" : undefined}
                          >
                            {day.getDate()}
                          </span>
                          <button
                            type="button"
                            aria-label={`Plan a post on ${dayLabel(day)}`}
                            onClick={() => setPlanning(day)}
                            className="rounded px-1 text-muted hover:bg-border/50 hover:text-foreground"
                          >
                            +
                          </button>
                        </div>
                        <ul className="mt-1 space-y-1">
                          {(byDay.get(key) ?? []).map((post) => (
                            <li key={post.id}>
                              <PostChip post={post} now={now} />
                            </li>
                          ))}
                        </ul>
                      </td>
                    );
                  })}
                </tr>
              ))}
            </tbody>
          </table>

          {/* On a phone: the month's days with posts, as a list. */}
          <div className="mt-4 sm:hidden">
            <button type="button" onClick={() => setPlanning(new Date())} className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-accent-foreground">
              Plan a post today
            </button>
            {daysThisMonth.every((d) => !byDay.has(dayKey(d))) ? (
              <p className="mt-4 text-sm text-muted">Nothing planned this month.</p>
            ) : (
              <ul className="mt-4 space-y-4" aria-label={`Posts in ${monthLabel(month)}`}>
                {daysThisMonth
                  .filter((d) => byDay.has(dayKey(d)))
                  .map((day) => (
                    <li key={dayKey(day)}>
                      <h3 className="text-sm font-medium">{dayLabel(day)}</h3>
                      <ul className="mt-1 space-y-1">
                        {byDay.get(dayKey(day))!.map((post) => (
                          <li key={post.id}>
                            <PostChip post={post} now={now} />
                          </li>
                        ))}
                      </ul>
                    </li>
                  ))}
              </ul>
            )}
          </div>
        </>
      )}
    </section>
  );
}

function PostChip({ post, now }: { post: Post; now: Date }) {
  const studio = useStudio();
  const poem = useQuery({
    queryKey: poemKeys.detail(post.poemId),
    queryFn: () => studio!.getPoem(post.poemId),
    enabled: Boolean(studio),
  });
  const group = groupOf(post, now);
  const time = new Date(post.scheduledAt!).toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" });
  const title = poem.data ? displayTitle(poem.data.title) : "…";
  const state = group === "due" ? "Due" : STATUSES[post.status];
  return (
    <Link
      href={`/publishing/${post.id}`}
      title={`${title}: ${state}, ${time}`}
      aria-label={`${title}, ${state}, ${time}`}
      className={`block truncate rounded border px-1.5 py-0.5 text-xs hover:underline ${chipTone[group]}`}
    >
      <span className="text-muted">{time}</span> <span dir="auto">{title}</span>
    </Link>
  );
}
