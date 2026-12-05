"use client";

import { useMemo } from "react";
import { ApiError } from "@/lib/api/client";
import { deleteCollection } from "@/lib/collections/api";
import { applyProposal as applyProposalOnServer, type Proposal } from "@/lib/literary/api";
import {
  deletePoemForever,
  getPoem as getPoemFromServer,
  restoreVersion as restoreVersionOnServer,
  type Poem,
  type PoemDraft,
  type PoemListParams,
} from "@/lib/poems/api";
import { isLocalId, type LocalPoem } from "./db";
import { collectionsContaining, collectionSummaries, collectionView, queryPoems, tagsOf } from "./library";
import { useOfflineSync } from "./provider";
import type { CollectionBody } from "./sync-api";
import type { SyncEngine } from "./sync-engine";

/**
 * What the screens use to read and change the writer's work (ADR 0004).
 * Reads and most writes go through the local copy, so they work offline;
 * a few actions need the server and say so when it can't be reached.
 */
export type Studio = ReturnType<typeof makeStudio>;

/** `null` until the local copy is open (a moment after the page loads). */
export function useStudio(): Studio | null {
  const sync = useOfflineSync();
  const engine = sync?.engine;
  return useMemo(() => (engine ? makeStudio(engine) : null), [engine]);
}

/** A message for a failed action: the reason when it's useful, otherwise "try again". */
export function failureMessage(error: unknown): string {
  if (error instanceof ApiError && (error.code === "NEEDS_CONNECTION" || error.isNetworkError)) {
    return "This needs a connection. Try again when you're online.";
  }
  return "That didn't work. Try again.";
}

export const needsConnection = () =>
  new ApiError(0, "NEEDS_CONNECTION", "This needs a connection. Try again when you're online.");

const notFound = (what: string) => new ApiError(404, "NOT_FOUND", `${what} not found`);

export function makeStudio(engine: SyncEngine) {
  /** Sends everything waiting first; fails if this item still has unsent changes (offline). */
  async function syncedFirst(id: string) {
    await engine.sync();
    if (await engine.hasPendingChanges(await engine.resolveId(id))) throw needsConnection();
  }

  return {
    resolveId: (id: string) => engine.resolveId(id),

    /** Before something the server makes from the whole library (Export all): send everything waiting. */
    async allOnServer(): Promise<void> {
      await engine.sync();
      if (engine.currentStatus.pending > 0) throw needsConnection();
    },

    /**
     * The server id of an item whose latest changes have reached the server,
     * for things the server does (exports, print, versions). Needs a connection.
     */
    async onServer(id: string): Promise<string> {
      await syncedFirst(id);
      const resolved = await engine.resolveId(id);
      if (isLocalId(resolved)) throw needsConnection();
      return resolved;
    },

    // ---- poems ----

    async getPoem(id: string): Promise<LocalPoem> {
      const local = (await engine.getPoem(id)) ?? (await engine.ensureDownloaded(), await engine.getPoem(id));
      if (local) {
        void engine.refreshPoem(id); // shows the local copy now; a newer one follows if there is one
        return local;
      }
      // Newer than the last sync (made on another device moments ago): ask the server.
      try {
        return await engine.fetchPoem(id);
      } catch (error) {
        if (error instanceof ApiError && error.isNetworkError) {
          throw new ApiError(404, "NOT_AVAILABLE_OFFLINE", "This poem isn't on this device yet.");
        }
        throw error;
      }
    },

    async listPoems(params: PoemListParams) {
      await engine.ensureDownloaded();
      return queryPoems(await engine.allPoems(), params);
    },

    async listTags() {
      await engine.ensureDownloaded();
      return tagsOf(await engine.allPoems());
    },

    createPoem: (draft?: Partial<PoemDraft>) => engine.createPoem(draft),
    /** `basedOn`: the text the editor last loaded or saved (see SyncEngine.updatePoem). */
    savePoem: (id: string, draft: PoemDraft, basedOn: PoemDraft) => engine.updatePoem(id, draft, basedOn),
    trashPoem: (id: string) => engine.trashPoem(id),
    restorePoem: (id: string) => engine.restorePoem(id),

    async deletePoemForever(id: string) {
      // Made offline and never sent: nothing to delete on the server.
      if (isLocalId(await engine.resolveId(id))) return engine.forgetPoem(id);
      await syncedFirst(id);
      await deletePoemForever(await engine.resolveId(id));
      await engine.forgetPoem(id);
    },

    /** Restoring a version happens on the server (versions live there). */
    async restoreVersion(id: string, versionId: string): Promise<Poem> {
      await syncedFirst(id);
      const local = await engine.getPoem(id);
      if (!local) throw notFound("Poem");
      const poem = await restoreVersionOnServer(local.id, versionId, local.revision);
      await engine.remember({ ...poem, clientId: local.clientId });
      return poem;
    },

    /**
     * Applies something the companion proposed (ADR 0007 §4), on the server. A revision is
     * applied to the poem as this browser last sent it, then the new text is kept locally;
     * a new poem arrives with the next sync. Returns the id of the poem changed or created.
     */
    async applyProposal(proposal: Proposal): Promise<string> {
      if (proposal.kind === "REVISION" && proposal.poemId) {
        await syncedFirst(proposal.poemId);
        const local = await engine.getPoem(proposal.poemId);
        if (!local) throw notFound("Poem");
        await applyProposalOnServer(proposal.id, local.revision);
        const poem = await getPoemFromServer(local.id);
        await engine.remember({ ...poem, clientId: local.clientId });
        return local.id;
      }
      const applied = await applyProposalOnServer(proposal.id);
      await engine.sync();
      return applied.resultPoemId ?? "";
    },

    // ---- collections ----

    async listCollections() {
      await engine.ensureDownloaded();
      return collectionSummaries(await engine.allCollections());
    },

    async getCollection(id: string) {
      await engine.ensureDownloaded();
      const collection = await engine.getCollection(id);
      if (!collection) throw notFound("Collection");
      void engine.refreshCollection(id);
      const poems = new Map((await engine.allPoems()).map((poem) => [poem.id, poem]));
      return collectionView(collection, poems);
    },

    createCollection: (title = "", description = "") => engine.createCollection(title, description),

    /** `basedOn`: the structure the editor last loaded or saved. */
    saveCollection: (id: string, body: CollectionBody, basedOn: CollectionBody) =>
      engine.updateCollection(id, body, basedOn),

    async deleteCollection(id: string) {
      if (isLocalId(await engine.resolveId(id))) return engine.forgetCollection(id);
      await syncedFirst(id);
      await deleteCollection(await engine.resolveId(id));
      await engine.forgetCollection(id);
    },

    addPoemToCollection: (id: string, poemId: string) => engine.addPoemToCollection(id, poemId),
    removePoemFromCollection: (id: string, poemId: string) => engine.removePoemFromCollection(id, poemId),

    async collectionsContaining(poemId: string) {
      await engine.ensureDownloaded();
      return collectionsContaining(await engine.allCollections(), await engine.resolveId(poemId));
    },
  };
}
