"use client";

import { useMutation } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { type DesignContent, designPngs } from "@/components/design/design-canvas";
import { pngName } from "@/lib/design/content";
import { PictureUnavailableError } from "@/lib/design/model";
import { markPosted, publishingFailureMessage } from "@/lib/publishing/api";
import type { Post } from "@/lib/publishing/model";

/** A failure whose message is written for the writer. */
class ShowableError extends Error {}

/** Can this device share an image file with apps (most phones)? */
function useCanShareFiles(): boolean {
  const [can, setCan] = useState(false);
  useEffect(() => {
    try {
      const probe = new File([new Uint8Array(1)], "probe.png", { type: "image/png" });
      // Checked after mounting: the server render doesn't know the device.
      // eslint-disable-next-line react-hooks/set-state-in-effect
      setCan(typeof navigator.canShare === "function" && navigator.canShare({ files: [probe] }));
    } catch {
      setCan(false);
    }
  }, []);
  return can;
}

/**
 * Post now (PRD PUB-05, PUB-06): everything needed to post by hand, then mark it posted.
 * Instagram ignores text shared with an image, so sharing copies the caption first.
 */
export function PostNow({
  postId,
  caption,
  content,
  designName,
  disabled,
  beforePosted,
  onPosted,
}: {
  postId: string;
  /** The caption with its hashtags, as Instagram shows it. */
  caption: string;
  content: DesignContent;
  designName: string;
  disabled: boolean;
  beforePosted: () => Promise<boolean>;
  onPosted: (post: Post) => void;
}) {
  const canShare = useCanShareFiles();
  const [done, setDone] = useState<string | null>(null);
  const [link, setLink] = useState("");
  const fileName = pngName(designName);

  async function copy() {
    await navigator.clipboard.writeText(caption);
  }
  const copyCaption = useMutation({ mutationFn: copy, onSuccess: () => setDone("Caption copied. Paste it into Instagram.") });
  const download = useMutation({
    mutationFn: async () => {
      const blobs = await designPngs(content);
      blobs.forEach((blob, i) => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement("a");
        a.href = url;
        a.download = blobs.length > 1 ? pngName(designName, i) : fileName;
        document.body.append(a);
        a.click();
        a.remove();
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
      });
      return blobs.length;
    },
    onSuccess: (count) => setDone(count > 1 ? `${count} slides downloaded, in order.` : "Image downloaded."),
  });
  const share = useMutation({
    mutationFn: async () => {
      await copy();
      const blobs = await designPngs(content);
      const files = blobs.map((blob, i) => new File([blob], blobs.length > 1 ? pngName(designName, i) : fileName, { type: "image/png" }));
      if (!navigator.canShare({ files })) {
        throw new ShowableError("This device can't share that many images at once. Use Download slides instead.");
      }
      await navigator.share({ files });
    },
    onSuccess: () => setDone("Caption copied: paste it into Instagram after choosing the image."),
    onError: (error) => {
      // Closing the share sheet isn't a failure.
      if (error instanceof DOMException && error.name === "AbortError") share.reset();
    },
  });
  const posted = useMutation({
    mutationFn: async () => {
      if (!(await beforePosted())) throw new Error("Couldn't save the latest changes.");
      return markPosted(postId, link.trim() || null);
    },
    onSuccess: onPosted,
  });
  const failure = [copyCaption, download, share, posted].find((m) => m.isError)?.error;

  return (
    <section aria-labelledby="post-now-heading" className="mt-6 max-w-md rounded-lg border border-border bg-surface p-4 text-sm">
      <h2 id="post-now-heading" className="font-medium">
        Post now
      </h2>
      <p className="mt-1 text-muted">
        {canShare
          ? "Share the image to Instagram; the caption is copied for you to paste."
          : "Download the image and copy the caption, then post them on Instagram."}
      </p>
      <div className="mt-3 flex flex-wrap gap-2">
        {canShare && (
          <button
            type="button"
            disabled={disabled || share.isPending}
            onClick={() => share.mutate()}
            className="rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground disabled:opacity-50"
          >
            Share…
          </button>
        )}
        <button
          type="button"
          disabled={disabled || copyCaption.isPending}
          onClick={() => copyCaption.mutate()}
          className="rounded-md border border-border px-3 py-1.5 hover:bg-border/40 disabled:opacity-50"
        >
          Copy caption
        </button>
        <button
          type="button"
          disabled={download.isPending}
          onClick={() => download.mutate()}
          className="rounded-md border border-border px-3 py-1.5 hover:bg-border/40 disabled:opacity-50"
        >
          {download.isPending ? "Preparing…" : content.carousel ? "Download slides" : "Download image"}
        </button>
        <a
          href="https://www.instagram.com/"
          target="_blank"
          rel="noopener noreferrer"
          className="rounded-md px-3 py-1.5 underline-offset-2 hover:underline"
        >
          Open Instagram
        </a>
      </div>
      {done && (
        <p role="status" className="mt-2 text-success">
          {done}
        </p>
      )}
      <div className="mt-4 border-t border-border pt-3">
        <label className="block">
          <span className="text-muted">Link to the post (optional)</span>
          <input
            type="url"
            value={link}
            onChange={(e) => setLink(e.target.value)}
            placeholder="https://www.instagram.com/p/…"
            className="mt-1 w-full rounded-md border border-border bg-background px-2 py-1.5"
          />
        </label>
        <button
          type="button"
          disabled={posted.isPending}
          onClick={() => posted.mutate()}
          className="mt-2 rounded-md border border-success/60 px-3 py-1.5 text-success hover:bg-success/10 disabled:opacity-50"
        >
          Mark as posted
        </button>
      </div>
      {failure != null && (
        <p role="alert" className="mt-2 text-danger">
          {failure instanceof Error && failure.name === "NotAllowedError"
            ? "The browser didn't allow that. Try again."
            : failure instanceof ShowableError || failure instanceof PictureUnavailableError
              ? failure.message
              : publishingFailureMessage(failure)}
        </p>
      )}
    </section>
  );
}
