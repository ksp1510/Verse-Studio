"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { companionKeys, getCompanionSettings } from "@/lib/companion/api";
import { useCompanionStatus } from "@/lib/companion/use-companion-status";
import {
  designFailureMessage,
  generateBackground,
  removeBackground,
  setScrim,
  uploadBackgroundPhoto,
} from "@/lib/design/api";
import {
  BACKGROUND_STYLES,
  type BackgroundImage,
  type BackgroundStyle,
  type Design,
  MAX_SCRIM,
} from "@/lib/design/model";
import { useOnline } from "@/lib/offline/provider";

const SCRIM_DELAY = 500;

/**
 * A background picture: painted by Gemini from the piece's mood (the companion writes the
 * prompt; only the prompt goes to Google), or the writer's own photo, which needs no AI.
 * `prepare` saves the editor first; `onChanged` takes the design the server returns
 * (new revision, picture and readable text colours).
 */
export function BackgroundPicture({
  designId,
  image,
  aiExcluded,
  prepare,
  onChanged,
}: {
  designId: string;
  image: BackgroundImage | null;
  aiExcluded: boolean;
  prepare: () => Promise<void>;
  onChanged: (design: Design) => void;
}) {
  const online = useOnline();
  const companion = useCompanionStatus();
  const settings = useQuery({
    queryKey: companionKeys.settings(),
    queryFn: getCompanionSettings,
    enabled: online,
    staleTime: 60_000,
  });
  const [idea, setIdea] = useState(image?.idea ?? "");
  const [look, setLook] = useState<BackgroundStyle | null>(image?.style ?? null);
  const [scrim, setScrimValue] = useState(image?.scrimOpacity ?? 0);
  const scrimTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);
  // A new picture (or the server's saved shade) resets the slider.
  const shown = `${image?.imageId ?? ""}:${image?.scrimOpacity ?? 0}`;
  const [lastShown, setLastShown] = useState(shown);
  if (shown !== lastShown) {
    setLastShown(shown);
    setScrimValue(image?.scrimOpacity ?? 0);
  }
  useEffect(() => () => {
    if (scrimTimer.current) clearTimeout(scrimTimer.current);
  }, []);

  const generate = useMutation({
    mutationFn: async () => {
      await prepare();
      return generateBackground(designId, idea, look);
    },
    onSuccess: onChanged,
  });
  const upload = useMutation({
    mutationFn: async (file: File) => {
      await prepare();
      return uploadBackgroundPhoto(designId, file);
    },
    onSuccess: onChanged,
  });
  const remove = useMutation({
    mutationFn: async () => {
      await prepare();
      return removeBackground(designId);
    },
    onSuccess: onChanged,
  });
  const saveScrim = useMutation({
    mutationFn: async (value: number) => {
      await prepare();
      return setScrim(designId, value);
    },
    onSuccess: onChanged,
  });

  function changeScrim(value: number) {
    setScrimValue(value);
    if (scrimTimer.current) clearTimeout(scrimTimer.current);
    scrimTimer.current = setTimeout(() => saveScrim.mutate(value), SCRIM_DELAY);
  }

  const unavailable = settings.data && settings.data.available && settings.data.imagesAvailable === false;
  const reason = aiExcluded
    ? "This piece is kept away from the companion"
    : !companion.ready
      ? companion.reason
      : unavailable
        ? "Background pictures aren't set up on this server yet (they need a Gemini key)."
        : undefined;
  const busy = generate.isPending || remove.isPending || upload.isPending;
  const error = generate.error ?? upload.error ?? remove.error ?? saveScrim.error;

  return (
    <div className="space-y-2">
      <label className="block">
        <span className="text-muted">Idea (optional)</span>
        <textarea
          aria-label="Background idea"
          value={idea}
          maxLength={300}
          rows={2}
          placeholder="e.g. paper boats in a gutter, in watercolour"
          onChange={(e) => setIdea(e.target.value)}
          className="mt-1 w-full rounded-md border border-border bg-background px-2 py-1.5"
        />
      </label>
      <div role="group" aria-label="Style" className="flex flex-wrap gap-1.5">
        {(Object.keys(BACKGROUND_STYLES) as BackgroundStyle[]).map((s) => (
          <button
            key={s}
            type="button"
            aria-pressed={look === s}
            onClick={() => setLook(look === s ? null : s)}
            className="rounded-full border border-border px-2.5 py-0.5 text-xs hover:bg-border/40 aria-pressed:border-accent aria-pressed:bg-accent/10 aria-pressed:text-accent"
          >
            {BACKGROUND_STYLES[s]}
          </button>
        ))}
      </div>
      <div className="flex flex-wrap gap-2">
        <button
          type="button"
          disabled={Boolean(reason) || busy}
          title={reason}
          onClick={() => generate.mutate()}
          className="rounded-md border border-border px-3 py-1.5 hover:bg-border/40 disabled:opacity-50"
        >
          {generate.isPending ? "Painting… (up to half a minute)" : image ? "Paint another" : "Paint a background"}
        </button>
        <button
          type="button"
          disabled={busy || !online}
          title={online ? undefined : "This needs a connection."}
          onClick={() => fileInput.current?.click()}
          className="rounded-md border border-border px-3 py-1.5 hover:bg-border/40 disabled:opacity-50"
        >
          {upload.isPending ? "Uploading…" : "Use your photo"}
        </button>
        <input
          ref={fileInput}
          type="file"
          accept="image/*"
          hidden
          aria-label="Your photo"
          onChange={(e) => {
            const file = e.target.files?.[0];
            e.target.value = ""; // choosing the same file again still uploads it
            if (file) upload.mutate(file);
          }}
        />
        {image && (
          <button
            type="button"
            disabled={busy || !online}
            onClick={() => remove.mutate()}
            className="rounded-md px-3 py-1.5 text-muted hover:bg-border/40 disabled:opacity-50"
          >
            Remove picture
          </button>
        )}
      </div>
      {reason && !image && <p className="text-xs text-muted">Painting: {reason.replace(/\.$/, "")}. Your own photo still works.</p>}
      {image && (
        <>
          {image.photo && <p className="text-muted">Your photo.</p>}
          {image.reason && (
            <p role="status" className="text-muted" dir="auto">
              {image.reason}
            </p>
          )}
          <label className="flex items-center gap-2">
            <span className="w-20 text-muted">Shade</span>
            <input
              type="range"
              aria-label="Shade over the picture"
              min={0}
              max={MAX_SCRIM}
              step={0.05}
              value={scrim}
              disabled={!online}
              onChange={(e) => changeScrim(Number(e.target.value))}
              className="flex-1"
            />
            <span className="w-10 text-right tabular-nums">{Math.round(scrim * 100)}%</span>
          </label>
        </>
      )}
      {error !== null && (
        <p role="alert" className="text-danger">
          {designFailureMessage(error)}
        </p>
      )}
      <p className="text-xs text-muted">
        Painted pictures are made by Google Gemini from a description the companion writes (your words aren&apos;t sent
        to Google), about US$0.03 each from the companion&apos;s monthly budget. Your photo is shrunk and stripped of its
        camera and location details before it&apos;s uploaded, and is kept only with this design.
      </p>
    </div>
  );
}
