import type { Format } from "@/lib/design/model";

/** Mirrors the API's posts (ADR 0009 §1). */

export type PostKind = "FEED" | "STORY";
export type PostStatus = "DRAFT" | "APPROVED" | "POSTED";

/** Numbers typed in from Instagram (ADR 0010 §1). */
export interface Engagement {
  likes: number | null;
  comments: number | null;
  saves: number | null;
  reach: number | null;
  updatedAt: string;
}

export interface Post {
  id: string;
  poemId: string;
  designId: string | null;
  kind: PostKind;
  caption: string;
  hashtags: string[];
  altText: string;
  /** A carousel's alt text for slides 2 onward (altText is the first slide's). */
  slideAltTexts?: string[];
  status: PostStatus;
  scheduledAt: string | null;
  postedAt: string | null;
  postUrl: string | null;
  engagement?: Engagement | null;
  revision: number;
  createdAt: string;
  updatedAt: string;
}

export const MAX_CAPTION = 2200;
export const MAX_HASHTAGS = 30;
export const KINDS: Record<PostKind, string> = { FEED: "Feed post", STORY: "Story" };
export const STATUSES: Record<PostStatus, string> = { DRAFT: "Draft", APPROVED: "Approved", POSTED: "Posted" };

const VALID_TAG = /^[\p{L}\p{M}\p{N}_]{1,100}$/u;

/** Characters as Instagram counts them (code points, so a Gujarati letter is one). */
export function textLength(text: string): number {
  return [...text].length;
}

/** What Instagram shows: the caption, a blank line, then the hashtags. */
export function postText(caption: string, hashtags: string[]): string {
  const text = caption.trim();
  if (hashtags.length === 0) return text;
  const line = hashtags.map((t) => `#${t}`).join(" ");
  return text ? `${text}\n\n${line}` : line;
}

export function isValidHashtag(tag: string): boolean {
  return VALID_TAG.test(tag);
}

/** Hashtags typed or pasted ("#rain #poetry, monsoon"): split, without '#', duplicates (ignoring case) dropped. */
export function parseHashtags(input: string, existing: string[] = []): { added: string[]; invalid: string[] } {
  const seen = new Set(existing.map((t) => t.toLowerCase()));
  const added: string[] = [];
  const invalid: string[] = [];
  for (const raw of input.split(/[\s,]+/)) {
    const tag = raw.replace(/^#+/, "");
    if (!tag) continue;
    if (!isValidHashtag(tag)) {
      invalid.push(tag);
      continue;
    }
    if (seen.has(tag.toLowerCase())) continue;
    seen.add(tag.toLowerCase());
    added.push(tag);
  }
  return { added, invalid };
}

/** Whether a design's format suits the kind of post (PUB-05); null when it does. */
export function formatProblem(kind: PostKind, format: Format, carousel = false): string | null {
  if (kind === "STORY" && carousel) {
    return "A story shows one image at a time: post the slides as separate stories, or make this a feed post.";
  }
  if (kind === "STORY" && format !== "STORY") return "A story should use the Story format (1080 × 1920).";
  if (carousel && format === "LANDSCAPE") return "Carousel slides look best Square or Portrait; Instagram crops them to the first slide's shape.";
  if (kind === "FEED" && format === "STORY") return "A feed post can't be this tall: use Square, Portrait or Landscape.";
  return null;
}

/** Alt text for one slide of a carousel; the first slide's is {@link defaultAltText}. */
export function slideAltText(title: string | null, lines: string[], index: number, total: number): string {
  if (index === 0) return defaultAltText(title, lines);
  const words = lines.filter((l) => l.trim()).join(" / ");
  const of = title ? ` of “${title}”` : "";
  return `Slide ${index + 1} of ${total}${of}, text: ${words}`.slice(0, 1000);
}

/** Alt text describing the image: its title and lines. */
export function defaultAltText(title: string | null, lines: string[]): string {
  const words = lines.filter((l) => l.trim()).join(" / ");
  return `${title ? `“${title}”, a poem` : "A poem"}, as an image of text: ${words}`.slice(0, 1000);
}

export type PostGroup = "due" | "drafts" | "scheduled" | "approved" | "posted";

export const GROUPS: { id: PostGroup; label: string; empty: string }[] = [
  { id: "due", label: "Due", empty: "" },
  { id: "drafts", label: "Drafts", empty: "No drafts." },
  { id: "scheduled", label: "Scheduled", empty: "Nothing approved and scheduled." },
  { id: "approved", label: "Approved, not scheduled", empty: "" },
  { id: "posted", label: "Posted", empty: "Nothing posted yet." },
];

/** The Publishing Manager's groups (PUB-07). */
export function groupOf(post: Post, now: Date): PostGroup {
  if (post.status === "POSTED") return "posted";
  if (post.scheduledAt && new Date(post.scheduledAt) <= now) return "due";
  if (post.status === "DRAFT") return "drafts";
  return post.scheduledAt ? "scheduled" : "approved";
}

export function groupPosts(posts: Post[], now: Date): Record<PostGroup, Post[]> {
  const groups: Record<PostGroup, Post[]> = { due: [], drafts: [], scheduled: [], approved: [], posted: [] };
  for (const post of posts) groups[groupOf(post, now)].push(post);
  const at = (p: Post) => (p.scheduledAt ? Date.parse(p.scheduledAt) : Infinity);
  groups.due.sort((a, b) => at(a) - at(b));
  groups.scheduled.sort((a, b) => at(a) - at(b));
  groups.drafts.sort((a, b) => at(a) - at(b) || b.updatedAt.localeCompare(a.updatedAt));
  groups.posted.sort((a, b) => (b.postedAt ?? "").localeCompare(a.postedAt ?? ""));
  return groups;
}

/** An ISO instant as a datetime-local value in this browser's time zone, and back. */
export function toLocalInput(iso: string | null): string {
  if (!iso) return "";
  const d = new Date(iso);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function fromLocalInput(value: string): string | null {
  if (!value) return null;
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}

export function formatWhen(iso: string, now = new Date()): string {
  const d = new Date(iso);
  return d.toLocaleString(undefined, {
    weekday: "short",
    day: "numeric",
    month: "short",
    ...(d.getFullYear() === now.getFullYear() ? {} : { year: "numeric" }),
    hour: "numeric",
    minute: "2-digit",
  });
}
