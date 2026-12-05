/** One Server-Sent Event: its name and its data lines joined. */
export interface SseEvent {
  event: string;
  data: string;
}

/**
 * Splits a text/event-stream into events as chunks arrive. Chunks can end
 * anywhere (mid-line, mid-event); events are emitted only when complete.
 */
export function createSseParser(onEvent: (event: SseEvent) => void) {
  let buffer = "";
  function flush(block: string) {
    let event = "message";
    const data: string[] = [];
    for (const line of block.split("\n")) {
      if (line.startsWith(":")) continue; // comment / keep-alive
      const colon = line.indexOf(":");
      const field = colon === -1 ? line : line.slice(0, colon);
      let value = colon === -1 ? "" : line.slice(colon + 1);
      if (value.startsWith(" ")) value = value.slice(1);
      if (field === "event") event = value;
      else if (field === "data") data.push(value);
    }
    if (data.length > 0) onEvent({ event, data: data.join("\n") });
  }
  return {
    feed(chunk: string) {
      buffer += chunk.replace(/\r\n?/g, "\n");
      let end: number;
      while ((end = buffer.indexOf("\n\n")) !== -1) {
        flush(buffer.slice(0, end));
        buffer = buffer.slice(end + 2);
      }
    },
    /** The stream ended: a last event without its blank line still counts. */
    end() {
      if (buffer.trim()) flush(buffer);
      buffer = "";
    },
  };
}
