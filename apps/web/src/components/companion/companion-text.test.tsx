import { render } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { CompanionText } from "./companion-text";

const html = (text: string) => render(<CompanionText text={text} />).container.innerHTML;

describe("CompanionText", () => {
  it("renders paragraphs, lists and quoted lines with their breaks", () => {
    const out = html("Two poems:\n\n- **Monsoon**\n- *Dry Season*\n\n> The rain writes\n> letters no one sends.");
    expect(out).toContain("<p>Two poems:</p>");
    expect(out).toContain("<li><strong>Monsoon</strong></li>");
    expect(out).toContain("<li><em>Dry Season</em></li>");
    expect(out).toMatch(/<blockquote[^>]*>The rain writes<br>letters no one sends\.<\/blockquote>/);
  });

  it("numbers ordered lists and keeps Gujarati and Hindi text intact", () => {
    const out = html("1. વરસાદ\n2. बारिश");
    expect(out).toContain("<ol");
    expect(out).toContain("<li>વરસાદ</li><li>बारिश</li>");
  });

  it("never turns a reply into HTML", () => {
    const out = html('<img src=x onerror="alert(1)"> **<b>hi</b>**');
    expect(out).not.toContain("<img");
    expect(out).toContain("&lt;img");
    expect(out).toContain("<strong>&lt;b&gt;hi&lt;/b&gt;</strong>");
  });

  it("leaves stray markers and snake_case alone", () => {
    const out = html("a * b and file_name_here");
    expect(out).toContain("a * b and file_name_here");
  });
});
