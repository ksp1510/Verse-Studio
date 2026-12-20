"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { type ReactNode, useEffect, useRef, useState } from "react";
import { DesignSlides, useDesignSlides } from "@/components/design/design-slides";
import { SlideAltTexts } from "./slide-alt-texts";
import { ApiError } from "@/lib/api/client";
import { useCompanionStatus } from "@/lib/companion/use-companion-status";
import { designKeys, getBrand, getDesign, listDesigns } from "@/lib/design/api";
import { designContent } from "@/lib/design/content";
import { FORMATS } from "@/lib/design/model";
import { useNewDesign } from "@/lib/design/use-new-design";
import { NEEDS_CONNECTION, useOnline } from "@/lib/offline/provider";
import { useStudio } from "@/lib/offline/studio";
import { poemKeys } from "@/lib/poems/api";
import { displayTitle } from "@/lib/poems/format";
import {
  approvePost,
  type CaptionSuggestion,
  deletePost,
  getPost,
  type PostChanges,
  publishingFailureMessage,
  publishingKeys,
  recordEngagement,
  reopenPost,
  suggestCaption,
  updatePost,
} from "@/lib/publishing/api";
import {
  defaultAltText,
  slideAltText,
  type Engagement,
  formatProblem,
  formatWhen,
  fromLocalInput,
  KINDS,
  MAX_CAPTION,
  MAX_HASHTAGS,
  parseHashtags,
  type Post,
  type PostKind,
  postText,
  textLength,
  toLocalInput,
} from "@/lib/publishing/model";
import { useDocumentTitle } from "@/lib/use-document-title";
import { PostNow } from "./post-now";
import { StatusBadge } from "./status-badge";

const SAVE_DELAY = 700;

export function PostEditorRoute() {
  const params = useParams<{ id: string }>();
  const id = decodeURIComponent(params.id);
  const online = useOnline();
  const queryClient = useQueryClient();
  const [generation, setGeneration] = useState(0);
  const [notice, setNotice] = useState<string | null>(null);
  const post = useQuery({ queryKey: publishingKeys.detail(id), queryFn: () => getPost(id), enabled: online, staleTime: Infinity });

  if (!online && !post.data) return <p className="text-muted">{NEEDS_CONNECTION}: posts are kept on the server.</p>;
  if (post.isPending) return <p className="text-muted" role="status">Opening post…</p>;
  if (post.isError) {
    return (
      <div role="alert" className="space-y-3">
        <p>{publishingFailureMessage(post.error)}</p>
        <Link href="/publishing" className="text-sm underline-offset-2 hover:underline">
          Back to the Publishing Manager
        </Link>
      </div>
    );
  }
  /** Shows a post the server returned (after approving, posting or a conflict) from scratch. */
  const replace = (next: Post, message: string | null) => {
    queryClient.setQueryData(publishingKeys.detail(id), next);
    void queryClient.invalidateQueries({ queryKey: publishingKeys.lists() });
    setNotice(message);
    setGeneration((g) => g + 1);
  };
  return (
    <>
      {notice && (
        <p role="status" className="mb-4 rounded-lg border border-border bg-surface p-3 text-sm">
          {notice}
        </p>
      )}
      <PostEditor
        key={`${post.data.id}-${generation}`}
        initial={post.data}
        onReplace={replace}
        onConflict={async () => {
          const latest = await post.refetch();
          if (latest.data) replace(latest.data, "This post was changed in another tab or on another device. This is the latest version.");
        }}
      />
    </>
  );
}

function changesOf(post: Post): PostChanges {
  return {
    designId: post.designId,
    kind: post.kind,
    caption: post.caption,
    hashtags: post.hashtags,
    altText: post.altText,
    slideAltTexts: post.slideAltTexts ?? [],
    scheduledAt: post.scheduledAt,
  };
}

function PostEditor({
  initial,
  onReplace,
  onConflict,
}: {
  initial: Post;
  onReplace: (post: Post, notice: string | null) => void;
  onConflict: () => Promise<void>;
}) {
  const router = useRouter();
  const online = useOnline();
  const studio = useStudio();
  const queryClient = useQueryClient();
  const [draft, setDraft] = useState<PostChanges>(() => changesOf(initial));
  const [status, setStatus] = useState<"saved" | "pending" | "saving" | "error">("saved");
  const [saveError, setSaveError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<unknown>(null);
  const revision = useRef(initial.revision);
  const latest = useRef(draft);
  const dirty = useRef(false);
  const posted = initial.status === "POSTED";
  const statusRef = useRef(initial.status);
  const [shownStatus, setShownStatus] = useState(initial.status);

  const poem = useQuery({
    queryKey: poemKeys.detail(initial.poemId),
    queryFn: () => studio!.getPoem(initial.poemId),
    enabled: Boolean(studio),
  });
  useDocumentTitle(`Post: ${displayTitle(poem.data?.title ?? "")}`);
  const designs = useQuery({ queryKey: designKeys.list(initial.poemId), queryFn: () => listDesigns(initial.poemId), enabled: online });
  const design = useQuery({
    queryKey: designKeys.detail(draft.designId ?? ""),
    queryFn: () => getDesign(draft.designId!),
    enabled: online && Boolean(draft.designId),
  });
  const brand = useQuery({ queryKey: designKeys.brand(), queryFn: getBrand, enabled: online });
  const newDesign = useNewDesign();

  async function save(): Promise<boolean> {
    if (!dirty.current) return true;
    dirty.current = false;
    setStatus("saving");
    try {
      const saved = await updatePost(initial.id, latest.current, revision.current);
      revision.current = saved.revision;
      queryClient.setQueryData(publishingKeys.detail(initial.id), saved);
      void queryClient.invalidateQueries({ queryKey: publishingKeys.lists() });
      setSaveError(null);
      setStatus(dirty.current ? "pending" : "saved");
      // Editing an approved post returns it to Draft: show that without losing what's being typed.
      if (saved.status !== statusRef.current) {
        statusRef.current = saved.status;
        setShownStatus(saved.status);
      }
      return true;
    } catch (error) {
      if (error instanceof ApiError && error.code === "REVISION_CONFLICT") {
        await onConflict();
        return false;
      }
      dirty.current = true;
      setSaveError(publishingFailureMessage(error));
      setStatus("error");
      return false;
    }
  }
  useEffect(() => {
    if (!dirty.current) return;
    const timer = setTimeout(() => void save(), SAVE_DELAY);
    return () => clearTimeout(timer);
    // save reads refs only
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [draft]);
  useEffect(
    () => () => {
      if (dirty.current) void updatePost(initial.id, latest.current, revision.current).catch(() => {});
    },
    [initial.id],
  );

  function change(patch: Partial<PostChanges>) {
    setDraft((current) => {
      const next = { ...current, ...patch };
      latest.current = next;
      return next;
    });
    dirty.current = true;
    setStatus("pending");
  }

  /** Saves pending edits, then runs a status change and shows its result. */
  const transition = useMutation({
    mutationFn: async ({ run }: { run: () => Promise<Post>; notice: string | null }) => {
      if (!(await save())) throw new Error("Couldn't save the latest changes.");
      return run();
    },
    onSuccess: (next, { notice }) => onReplace(next, notice),
    onError: setActionError,
  });
  const remove = useMutation({
    mutationFn: () => deletePost(initial.id),
    onSuccess: () => {
      dirty.current = false;
      void queryClient.invalidateQueries({ queryKey: publishingKeys.lists() });
      router.push("/publishing");
    },
    onError: setActionError,
  });

  const content = design.data && poem.data ? designContent(design.data, poem.data, brand.data) : null;
  const slideSet = useDesignSlides(content);
  const slides = slideSet && slideSet.slides.length > 1 ? slideSet.slides : null;
  const title = poem.data?.title.trim() || null;
  const text = postText(draft.caption, draft.hashtags);
  const length = textLength(text);
  const problem = design.data ? formatProblem(draft.kind, design.data.format, Boolean(design.data.carousel)) : null;
  const approveBlocker = !draft.caption.trim() ? "Write a caption first." : !draft.designId ? "Choose an image first." : null;
  const statusText = { saved: "Saved", pending: "Unsaved changes", saving: "Saving…", error: saveError ?? "Couldn't save." }[status];

  return (
    <div className="grid gap-8 lg:grid-cols-[minmax(0,1fr)_24rem]">
      <div className="min-w-0">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-3 text-sm">
          <Link href="/publishing" className="text-muted hover:underline">
            ← Publishing Manager
          </Link>
          <span role="status" aria-live="polite" className={status === "error" ? "text-danger" : "text-muted"}>
            {statusText}
          </span>
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <h1 className="font-serif text-2xl" dir="auto">
            {poem.data ? displayTitle(poem.data.title) : "…"}
          </h1>
          <StatusBadge status={shownStatus} />
        </div>
        <p className="mt-1 text-sm text-muted">
          {KINDS[draft.kind]}
          {draft.scheduledAt && ` · ${formatWhen(draft.scheduledAt)}`}
          {posted && initial.postedAt && ` · posted ${formatWhen(initial.postedAt)}`}
          {posted && initial.postUrl && (
            <>
              {" · "}
              <a href={initial.postUrl} target="_blank" rel="noopener noreferrer" className="underline-offset-2 hover:underline">
                See it on Instagram
              </a>
            </>
          )}
          {" · "}
          <Link href={`/write/${initial.poemId}`} className="underline-offset-2 hover:underline">
            Open the poem
          </Link>
        </p>

        <div className="mt-6 max-w-md">
          {content ? (
            <DesignSlides content={content} label={`The post's image: ${content.lines.join(" / ")}`} scale={0.5} />
          ) : (
            <div className="flex aspect-[4/5] items-center justify-center rounded-md border border-dashed border-border p-6 text-center text-sm text-muted">
              {draft.designId ? "Opening the image…" : "No image yet. Choose one of the poem's designs, or make one."}
            </div>
          )}
          {problem && (
            <p role="alert" className="mt-2 text-sm text-warning">
              {problem}
            </p>
          )}
        </div>

        {posted && <EngagementForm post={initial} onSaved={(next) => onReplace(next, "Engagement saved.")} />}
        {!posted && content && design.data && (
          <PostNow
            postId={initial.id}
            caption={text}
            content={content}
            designName={design.data.name}
            disabled={length > MAX_CAPTION}
            onPosted={(next) => onReplace(next, "Marked as posted.")}
            beforePosted={save}
          />
        )}
        {actionError !== null && (
          <p role="alert" className="mt-3 text-sm text-danger">
            {actionError instanceof Error && !(actionError instanceof ApiError) ? actionError.message : publishingFailureMessage(actionError)}
          </p>
        )}
      </div>

      <form className="space-y-6 text-sm" onSubmit={(e) => e.preventDefault()} aria-label="Post details">
        <fieldset disabled={posted || !online} className="space-y-6 disabled:opacity-70">
          <Field label="Image">
            <select
              aria-label="Image"
              value={draft.designId ?? ""}
              onChange={(e) => change({ designId: e.target.value || null })}
              className="w-full rounded-md border border-border bg-background px-2 py-1.5"
            >
              <option value="">No image yet</option>
              {designs.data?.map((d) => (
                <option key={d.id} value={d.id}>
                  {d.name} ({FORMATS[d.format].label})
                </option>
              ))}
            </select>
            <div className="flex flex-wrap gap-3">
              <button
                type="button"
                disabled={newDesign.isPending || !studio}
                onClick={() => studio && newDesign.mutate({ studio, poemId: initial.poemId })}
                className="underline-offset-2 hover:underline disabled:opacity-50"
              >
                Make a new design
              </button>
              {draft.designId && (
                <Link href={`/design/${draft.designId}`} className="underline-offset-2 hover:underline">
                  Edit this design
                </Link>
              )}
            </div>
          </Field>

          <Field label="Kind">
            <div role="radiogroup" aria-label="Kind" className="grid grid-cols-2 gap-2">
              {(Object.keys(KINDS) as PostKind[]).map((k) => (
                <button
                  key={k}
                  type="button"
                  role="radio"
                  aria-checked={draft.kind === k}
                  onClick={() => change({ kind: k })}
                  className="rounded-md border border-border px-2 py-1.5 aria-checked:border-accent aria-checked:bg-accent/10"
                >
                  {KINDS[k]}
                </button>
              ))}
            </div>
          </Field>

          <Field label="Caption">
            <textarea
              aria-label="Caption"
              dir="auto"
              rows={7}
              value={draft.caption}
              onChange={(e) => change({ caption: e.target.value })}
              placeholder="What you'd like to say with the image."
              className="w-full rounded-md border border-border bg-background px-2 py-1.5 leading-6"
            />
            <HashtagInput hashtags={draft.hashtags} onChange={(hashtags) => change({ hashtags })} />
            <p className={length > MAX_CAPTION ? "text-danger" : "text-muted"} aria-live="polite">
              {length.toLocaleString()} / {MAX_CAPTION.toLocaleString()} characters with hashtags
              {length > MAX_CAPTION && ": too long for Instagram"}
            </p>
            {poem.data && (
              <CaptionSuggester
                poemId={initial.poemId}
                designId={draft.designId}
                kind={draft.kind}
                aiExcluded={Boolean(poem.data.aiExcluded)}
                onUse={(s) => change({ caption: s.caption, hashtags: s.hashtags.slice(0, MAX_HASHTAGS) })}
              />
            )}
          </Field>

          <Field label="Alt text">
            {slides ? (
              <SlideAltTexts
                count={slides.length}
                first={draft.altText}
                rest={draft.slideAltTexts}
                onChange={(first, rest) => change({ altText: first, slideAltTexts: rest })}
                onFill={() =>
                  change({
                    altText: slideAltText(title, slides[0].lines, 0, slides.length),
                    slideAltTexts: slides.slice(1).map((s, i) => slideAltText(title, s.lines, i + 1, slides.length)),
                  })
                }
              />
            ) : (
              <>
                <textarea
                  aria-label="Alt text"
                  dir="auto"
                  rows={3}
                  maxLength={1000}
                  value={draft.altText}
                  onChange={(e) => change({ altText: e.target.value })}
                  placeholder="Describes the image for people using screen readers."
                  className="w-full rounded-md border border-border bg-background px-2 py-1.5"
                />
                {content && (
                  <button
                    type="button"
                    onClick={() => change({ altText: defaultAltText(title, content.lines) })}
                    className="underline-offset-2 hover:underline"
                  >
                    Fill in from the image
                  </button>
                )}
              </>
            )}
          </Field>

          <Field label="When">
            <div className="flex flex-wrap items-center gap-2">
              <input
                type="datetime-local"
                aria-label="Date and time"
                value={toLocalInput(draft.scheduledAt)}
                onChange={(e) => change({ scheduledAt: fromLocalInput(e.target.value) })}
                className="rounded-md border border-border bg-background px-2 py-1.5"
              />
              {draft.scheduledAt && (
                <button type="button" onClick={() => change({ scheduledAt: null })} className="text-muted underline-offset-2 hover:underline">
                  No date
                </button>
              )}
            </div>
          </Field>
        </fieldset>

        <div className="flex flex-wrap items-center gap-3 border-t border-border pt-4">
          {shownStatus === "DRAFT" && (
            <button
              type="button"
              disabled={Boolean(approveBlocker) || transition.isPending || !online || length > MAX_CAPTION}
              title={approveBlocker ?? undefined}
              onClick={() => transition.mutate({ run: () => approvePost(initial.id), notice: "Approved. It stays approved until you change what it says or shows." })}
              className="rounded-md bg-accent px-4 py-2 font-medium text-accent-foreground disabled:opacity-50"
            >
              Approve
            </button>
          )}
          {shownStatus === "DRAFT" && approveBlocker && <span className="text-muted">{approveBlocker}</span>}
          {posted && (
            <button
              type="button"
              disabled={transition.isPending || !online}
              onClick={() => transition.mutate({ run: () => reopenPost(initial.id), notice: "Reopened as a draft." })}
              className="rounded-md border border-border px-3 py-1.5 hover:bg-border/40 disabled:opacity-50"
            >
              Reopen
            </button>
          )}
          <button
            type="button"
            disabled={remove.isPending || !online}
            onClick={() => window.confirm("Delete this post? The poem and its designs aren't affected.") && remove.mutate()}
            className="rounded-md px-3 py-1.5 text-danger hover:underline disabled:opacity-50"
          >
            Delete post
          </button>
        </div>
      </form>
    </div>
  );
}

const NUMBERS = [
  ["likes", "Likes"],
  ["comments", "Comments"],
  ["saves", "Saves"],
  ["reach", "Accounts reached"],
] as const;

/** Engagement (INS-01): the post's numbers, copied from Instagram's insights. */
function EngagementForm({ post, onSaved }: { post: Post; onSaved: (post: Post) => void }) {
  const [values, setValues] = useState(() =>
    Object.fromEntries(NUMBERS.map(([key]) => [key, post.engagement?.[key]?.toString() ?? ""])) as Record<(typeof NUMBERS)[number][0], string>,
  );
  const save = useMutation({
    mutationFn: () =>
      recordEngagement(
        post.id,
        Object.fromEntries(NUMBERS.map(([key]) => [key, values[key].trim() === "" ? null : Number(values[key])])) as Omit<Engagement, "updatedAt">,
      ),
    onSuccess: onSaved,
  });
  const invalid = NUMBERS.some(([key]) => values[key].trim() !== "" && !/^\d{1,10}$/.test(values[key].trim()));
  return (
    <form
      aria-labelledby="engagement-heading"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate();
      }}
      className="mt-6 max-w-md rounded-lg border border-border bg-surface p-4 text-sm"
    >
      <h2 id="engagement-heading" className="font-medium">
        Engagement
      </h2>
      <p className="mt-1 text-muted">
        Copy the numbers from the post&apos;s insights on Instagram; Creative Insights uses them to show what reached people.
        {post.engagement && ` Last updated ${formatWhen(post.engagement.updatedAt)}.`}
      </p>
      <div className="mt-3 grid grid-cols-2 gap-3">
        {NUMBERS.map(([key, label]) => (
          <label key={key} className="block">
            <span className="text-muted">{label}</span>
            <input
              inputMode="numeric"
              value={values[key]}
              onChange={(e) => setValues({ ...values, [key]: e.target.value })}
              className="mt-1 w-full rounded-md border border-border bg-background px-2 py-1.5"
            />
          </label>
        ))}
      </div>
      {invalid && <p className="mt-2 text-danger">Use whole numbers, or leave a box empty.</p>}
      <button
        type="submit"
        disabled={invalid || save.isPending}
        className="mt-3 rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground disabled:opacity-50"
      >
        Save engagement
      </button>
      {save.isError && <p role="alert" className="mt-2 text-danger">{publishingFailureMessage(save.error)}</p>}
    </form>
  );
}

function Field({ label, children }: { label: string; children: ReactNode }) {
  return (
    <fieldset className="space-y-2">
      <legend className="mb-2 text-xs font-semibold uppercase tracking-wide text-muted">{label}</legend>
      {children}
    </fieldset>
  );
}

function HashtagInput({ hashtags, onChange }: { hashtags: string[]; onChange: (tags: string[]) => void }) {
  const [text, setText] = useState("");
  const [invalid, setInvalid] = useState<string[]>([]);
  function add(input: string) {
    const { added, invalid: bad } = parseHashtags(input, hashtags);
    setInvalid(bad);
    if (added.length) onChange([...hashtags, ...added]);
    setText("");
  }
  return (
    <div>
      <ul className="flex flex-wrap gap-1.5" aria-label="Hashtags">
        {hashtags.map((t) => (
          <li key={t} className="flex items-center gap-1 rounded-full border border-border bg-surface py-0.5 pl-2 pr-1.5" dir="auto">
            #{t}
            <button type="button" aria-label={`Remove #${t}`} onClick={() => onChange(hashtags.filter((x) => x !== t))} className="text-muted hover:text-foreground">
              ×
            </button>
          </li>
        ))}
      </ul>
      <input
        aria-label="Add hashtags"
        dir="auto"
        value={text}
        placeholder={hashtags.length >= MAX_HASHTAGS ? "30 hashtags is Instagram's limit" : "Add hashtags: #poetry #monsoon"}
        disabled={hashtags.length >= MAX_HASHTAGS}
        onChange={(e) => {
          const value = e.target.value;
          if (/[\s,]$/.test(value)) add(value);
          else setText(value);
        }}
        onKeyDown={(e) => {
          if (e.key === "Enter") {
            e.preventDefault();
            add(text);
          }
        }}
        onBlur={() => text && add(text)}
        className="mt-2 w-full rounded-md border border-border bg-background px-2 py-1.5"
      />
      <p className="mt-1 text-muted">
        {hashtags.length} / {MAX_HASHTAGS} hashtags
        {invalid.length > 0 && <span className="text-danger"> · Left out (letters, numbers and _ only): {invalid.join(", ")}</span>}
      </p>
    </div>
  );
}

/** Suggest a caption (PUB-04): shown first, used only when the writer says so. */
function CaptionSuggester({
  poemId,
  designId,
  kind,
  aiExcluded,
  onUse,
}: {
  poemId: string;
  designId: string | null;
  kind: PostKind;
  aiExcluded: boolean;
  onUse: (s: CaptionSuggestion) => void;
}) {
  const companion = useCompanionStatus();
  const suggest = useMutation({ mutationFn: () => suggestCaption({ poemId, designId, kind }) });
  const reason = aiExcluded ? "This poem is kept away from the companion" : companion.ready ? undefined : companion.reason;
  return (
    <div className="space-y-2">
      <button
        type="button"
        disabled={Boolean(reason) || suggest.isPending}
        title={reason}
        onClick={() => suggest.mutate()}
        className="rounded-md border border-border px-3 py-1.5 hover:bg-border/40 disabled:opacity-50"
      >
        {suggest.isPending ? "Writing…" : suggest.data ? "Suggest another" : "Suggest a caption"}
      </button>
      {suggest.isError && <p role="alert" className="text-danger">{publishingFailureMessage(suggest.error)}</p>}
      {suggest.data && (
        <div className="rounded-md border border-accent/40 bg-accent/5 p-3" aria-label="Suggested caption">
          <p className="whitespace-pre-wrap" dir="auto">
            {suggest.data.caption}
          </p>
          <p className="mt-2 text-muted" dir="auto">
            {suggest.data.hashtags.map((t) => `#${t}`).join(" ")}
          </p>
          <div className="mt-3 flex gap-3">
            <button
              type="button"
              onClick={() => {
                onUse(suggest.data);
                suggest.reset();
              }}
              className="rounded-md bg-accent px-3 py-1 font-medium text-accent-foreground"
            >
              Use this
            </button>
            <button type="button" onClick={() => suggest.reset()} className="text-muted hover:underline">
              Dismiss
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
