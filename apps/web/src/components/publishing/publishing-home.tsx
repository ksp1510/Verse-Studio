"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useState } from "react";
import { PoemPicker } from "@/components/poems/poem-picker";
import { NEEDS_CONNECTION, useOnline } from "@/lib/offline/provider";
import { useStudio } from "@/lib/offline/studio";
import { poemKeys } from "@/lib/poems/api";
import { displayTitle } from "@/lib/poems/format";
import { listPosts, publishingFailureMessage, publishingKeys } from "@/lib/publishing/api";
import { formatWhen, GROUPS, groupPosts, KINDS, type Post } from "@/lib/publishing/model";
import { useNewPost } from "@/lib/publishing/use-new-post";
import { StatusBadge } from "./status-badge";

/** The Publishing Manager (PRD PUB-07): posts by where they are, and a new one from a poem. */
export function PublishingHome() {
  const online = useOnline();
  const posts = useQuery({ queryKey: publishingKeys.list(), queryFn: () => listPosts(), enabled: online });
  const groups = posts.data ? groupPosts(posts.data, new Date()) : null;

  return (
    <section className="mx-auto max-w-3xl">
      <h1 className="font-serif text-3xl">Publishing Manager</h1>
      <p className="mt-2 text-muted">
        Prepare Instagram posts: an image from the Design Studio, a caption and hashtags, approved by you and placed on
        the calendar. When one is due, everything you need to post it is one click away.
      </p>
      {!online && <p className="mt-6 text-sm text-muted">{NEEDS_CONNECTION}: posts are kept on the server.</p>}
      {online && (
        <>
          <div className="mt-6 flex flex-wrap items-center gap-4">
            <NewPost />
            <Link href="/calendar" className="text-sm underline-offset-2 hover:underline">
              Open the Content Calendar
            </Link>
          </div>
          {posts.isError && <p className="mt-4 text-sm text-danger">{publishingFailureMessage(posts.error)}</p>}
          {posts.data?.length === 0 && (
            <p className="mt-8 text-sm text-muted">
              No posts yet. Start one above, or with &ldquo;Plan a post&rdquo; from a poem or a design.
            </p>
          )}
          {groups &&
            posts.data!.length > 0 &&
            GROUPS.map(({ id, label, empty }) =>
              groups[id].length === 0 && !empty ? null : (
                <section key={id} aria-labelledby={`group-${id}`} className="mt-8">
                  <h2 id={`group-${id}`} className={`font-serif text-xl ${id === "due" ? "text-warning" : ""}`}>
                    {label} <span className="text-base text-muted">({groups[id].length})</span>
                  </h2>
                  {groups[id].length === 0 ? (
                    <p className="mt-2 text-sm text-muted">{empty}</p>
                  ) : (
                    <ul className="mt-3 divide-y divide-border rounded-lg border border-border bg-surface">
                      {groups[id].map((post) => (
                        <PostRow key={post.id} post={post} />
                      ))}
                    </ul>
                  )}
                </section>
              ),
            )}
        </>
      )}
    </section>
  );
}

function PostRow({ post }: { post: Post }) {
  const studio = useStudio();
  const poem = useQuery({
    queryKey: poemKeys.detail(post.poemId),
    queryFn: () => studio!.getPoem(post.poemId),
    enabled: Boolean(studio),
  });
  const when =
    post.status === "POSTED" && post.postedAt
      ? `Posted ${formatWhen(post.postedAt)}`
      : post.scheduledAt
        ? formatWhen(post.scheduledAt)
        : "No date";
  return (
    <li>
      <Link href={`/publishing/${post.id}`} className="flex flex-wrap items-baseline gap-x-3 gap-y-1 px-4 py-3 hover:bg-border/30">
        <span className="font-serif" dir="auto">
          {poem.data ? displayTitle(poem.data.title) : poem.isError ? "Poem not on this device" : "…"}
        </span>
        <StatusBadge status={post.status} />
        <span className="text-xs text-muted">
          {KINDS[post.kind]} · {when}
          {!post.designId && " · no image yet"}
          {post.engagement?.likes != null && ` · ${post.engagement.likes.toLocaleString()} likes`}
        </span>
        {post.caption && (
          <span className="w-full truncate text-sm text-muted" dir="auto">
            {post.caption.split("\n")[0]}
          </span>
        )}
      </Link>
    </li>
  );
}

function NewPost() {
  const studio = useStudio();
  const [open, setOpen] = useState(false);
  const newPost = useNewPost();
  if (!open) {
    return (
      <button type="button" onClick={() => setOpen(true)} className="rounded-md bg-accent px-4 py-2 font-medium text-accent-foreground">
        New post
      </button>
    );
  }
  return (
    <div className="w-full">
      <PoemPicker
        heading="Which poem?"
        disabled={newPost.isPending}
        onCancel={() => setOpen(false)}
        onChoose={(poemId) => studio && newPost.mutate({ studio, poemId })}
        error={newPost.isError ? publishingFailureMessage(newPost.error) : null}
      />
    </div>
  );
}
