/**
 * A first message typed on Companion Home, handed to the conversation page that
 * the home screen opens for it (kept in memory across the client-side navigation).
 */
export interface PendingMessage {
  message: string;
  thinkHarder: boolean;
}

const pending = new Map<string, PendingMessage>();

export function setPendingMessage(conversationId: string, message: PendingMessage) {
  pending.set(conversationId, message);
}

/** Returns it once; later calls get undefined. */
export function takePendingMessage(conversationId: string): PendingMessage | undefined {
  const found = pending.get(conversationId);
  pending.delete(conversationId);
  return found;
}
