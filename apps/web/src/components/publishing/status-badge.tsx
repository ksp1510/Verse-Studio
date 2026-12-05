import { STATUSES, type PostStatus } from "@/lib/publishing/model";

const tone: Record<PostStatus, string> = {
  DRAFT: "border-border text-muted",
  APPROVED: "border-accent/50 text-accent",
  POSTED: "border-success/50 text-success",
};

export function StatusBadge({ status }: { status: PostStatus }) {
  return <span className={`rounded-full border px-2 py-0.5 text-xs ${tone[status]}`}>{STATUSES[status]}</span>;
}
