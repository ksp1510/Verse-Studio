import { Fragment, type ReactNode } from "react";

/**
 * The companion's reply as a small, safe Markdown subset (ADR 0005 §9): paragraphs,
 * lists, quotes, **bold**, *italics* and `code`. Everything is text in React
 * elements, so a reply can never inject HTML. Line breaks are kept: quoted poems
 * keep their lines.
 */
export function CompanionText({ text }: { text: string }) {
  return <div className="space-y-3 leading-relaxed">{blocks(text)}</div>;
}

type Block =
  | { kind: "p"; lines: string[] }
  | { kind: "quote"; lines: string[] }
  | { kind: "ul" | "ol"; items: string[] };

function parse(text: string): Block[] {
  const result: Block[] = [];
  let current: Block | null = null;
  const push = () => {
    if (current) result.push(current);
    current = null;
  };
  for (const raw of text.replace(/\r\n?/g, "\n").split("\n")) {
    const line = raw.trimEnd();
    if (!line.trim()) {
      push();
      continue;
    }
    const quote = /^\s*>\s?(.*)$/.exec(line);
    const bullet = /^\s*[-*•]\s+(.*)$/.exec(line);
    const numbered = /^\s*\d+[.)]\s+(.*)$/.exec(line);
    const kind = quote ? "quote" : bullet ? "ul" : numbered ? "ol" : "p";
    const content = (quote ?? bullet ?? numbered)?.[1] ?? line;
    const block = current as Block | null;
    if (!block || block.kind !== kind) {
      push();
      current = kind === "ul" || kind === "ol" ? { kind, items: [content] } : { kind, lines: [content] };
    } else if ("items" in block) {
      block.items.push(content);
    } else {
      block.lines.push(content);
    }
  }
  push();
  return result;
}

function blocks(text: string): ReactNode[] {
  return parse(text).map((block, i) => {
    switch (block.kind) {
      case "p":
        return <p key={i}>{lines(block.lines)}</p>;
      case "quote":
        return (
          <blockquote key={i} className="border-l-2 border-accent/60 pl-3 font-serif italic">
            {lines(block.lines)}
          </blockquote>
        );
      case "ul":
        return (
          <ul key={i} className="list-disc space-y-1 pl-5">
            {block.items.map((item, j) => <li key={j}>{inline(item)}</li>)}
          </ul>
        );
      case "ol":
        return (
          <ol key={i} className="list-decimal space-y-1 pl-5">
            {block.items.map((item, j) => <li key={j}>{inline(item)}</li>)}
          </ol>
        );
    }
  });
}

function lines(all: string[]): ReactNode {
  return all.map((line, i) => (
    <Fragment key={i}>
      {i > 0 && <br />}
      {inline(line)}
    </Fragment>
  ));
}

/** **bold**, *italic* / _italic_, `code`; anything unmatched stays as typed. */
export function inline(text: string): ReactNode[] {
  const out: ReactNode[] = [];
  const pattern = /\*\*(.+?)\*\*|`([^`]+)`|\*(?!\s)(.+?)\*|(?<![\p{L}\p{N}])_(?!\s)(.+?)_(?![\p{L}\p{N}])/gu;
  let last = 0;
  let key = 0;
  for (const match of text.matchAll(pattern)) {
    if (match.index > last) out.push(text.slice(last, match.index));
    if (match[1] !== undefined) out.push(<strong key={key++}>{match[1]}</strong>);
    else if (match[2] !== undefined) out.push(<code key={key++} className="rounded bg-border/60 px-1 text-[0.9em]">{match[2]}</code>);
    else out.push(<em key={key++}>{match[3] ?? match[4]}</em>);
    last = match.index + match[0].length;
  }
  if (last < text.length) out.push(text.slice(last));
  return out;
}
