import { describe, expect, it } from "vitest";
import { createSseParser, type SseEvent } from "./sse";

function parse(chunks: string[]) {
  const events: SseEvent[] = [];
  const parser = createSseParser((e) => events.push(e));
  chunks.forEach((c) => parser.feed(c));
  parser.end();
  return events;
}

describe("createSseParser", () => {
  it("reads named events in Spring's format", () => {
    expect(parse(['event:delta\ndata:{"text":"Hi"}\n\nevent:done\ndata:{}\n\n'])).toEqual([
      { event: "delta", data: '{"text":"Hi"}' },
      { event: "done", data: "{}" },
    ]);
  });

  it("waits for an event split across chunks", () => {
    expect(parse(["event:del", 'ta\ndata:{"te', 'xt":"a"}\n', "\nevent:tool\r\ndata: {}\r\n\r\n"])).toEqual([
      { event: "delta", data: '{"text":"a"}' },
      { event: "tool", data: "{}" },
    ]);
  });

  it("joins multi-line data, skips comments, and keeps a final event without its blank line", () => {
    expect(parse([": keep-alive\n\ndata:a\ndata:b\n\nevent:done\ndata:x"])).toEqual([
      { event: "message", data: "a\nb" },
      { event: "done", data: "x" },
    ]);
  });
});
