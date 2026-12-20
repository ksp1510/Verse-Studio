import { describe, expect, it } from "vitest";
import {
  defaultAltText,
  slideAltText,
  formatProblem,
  fromLocalInput,
  groupPosts,
  parseHashtags,
  type Post,
  postText,
  textLength,
  toLocalInput,
} from "./model";

const post = (extra: Partial<Post>): Post => ({
  id: "p",
  poemId: "poem",
  designId: null,
  kind: "FEED",
  caption: "",
  hashtags: [],
  altText: "",
  status: "DRAFT",
  scheduledAt: null,
  postedAt: null,
  postUrl: null,
  revision: 0,
  createdAt: "2026-12-01T00:00:00Z",
  updatedAt: "2026-12-01T00:00:00Z",
  ...extra,
});

describe("captions and hashtags", () => {
  it("joins the caption and hashtags as Instagram shows them, counting code points", () => {
    expect(postText("  Rain. ", ["poetry", "કવિતા"])).toBe("Rain.\n\n#poetry #કવિતા");
    expect(postText("", ["a"])).toBe("#a");
    expect(postText("Rain.", [])).toBe("Rain.");
    expect(textLength("કવિતા")).toBe(5);
    expect(textLength("🌧️")).toBe(2);
  });

  it("parses typed or pasted hashtags in any script, leaving out invalid ones and duplicates", () => {
    expect(parseHashtags("#Rain #poetry, monsoon ##ગુજરાતીકવિતા #hindi-kavita rain", ["Poetry"])).toEqual({
      added: ["Rain", "monsoon", "ગુજરાતીકવિતા"],
      invalid: ["hindi-kavita"],
    });
  });
});

describe("posts", () => {
  it("flags a design whose format doesn't suit the kind", () => {
    expect(formatProblem("STORY", "PORTRAIT")).toMatch(/Story format/);
    expect(formatProblem("FEED", "STORY")).toMatch(/can't be this tall/);
    expect(formatProblem("FEED", "LANDSCAPE")).toBeNull();
    expect(formatProblem("STORY", "STORY")).toBeNull();
    expect(formatProblem("STORY", "STORY", true)).toMatch(/one image at a time/);
    expect(formatProblem("FEED", "PORTRAIT", true)).toBeNull();
  });

  it("describes the image from its title and lines", () => {
    expect(defaultAltText("Monsoon", ["The rain writes", "", "no one answers."])).toBe(
      "“Monsoon”, a poem, as an image of text: The rain writes / no one answers.",
    );
  });

  it("groups posts for the Publishing Manager", () => {
    const now = new Date("2026-12-10T12:00:00Z");
    const groups = groupPosts(
      [
        post({ id: "due-draft", scheduledAt: "2026-12-10T09:00:00Z" }),
        post({ id: "due-approved", status: "APPROVED", scheduledAt: "2026-12-09T09:00:00Z" }),
        post({ id: "draft" }),
        post({ id: "later", status: "APPROVED", scheduledAt: "2026-12-20T09:00:00Z" }),
        post({ id: "sooner", status: "APPROVED", scheduledAt: "2026-12-12T09:00:00Z" }),
        post({ id: "ready", status: "APPROVED" }),
        post({ id: "posted", status: "POSTED", scheduledAt: "2026-12-01T09:00:00Z", postedAt: "2026-12-01T09:05:00Z" }),
      ],
      now,
    );
    expect(groups.due.map((p) => p.id)).toEqual(["due-approved", "due-draft"]);
    expect(groups.drafts.map((p) => p.id)).toEqual(["draft"]);
    expect(groups.scheduled.map((p) => p.id)).toEqual(["sooner", "later"]);
    expect(groups.approved.map((p) => p.id)).toEqual(["ready"]);
    expect(groups.posted.map((p) => p.id)).toEqual(["posted"]);
  });

  it("round-trips a date through a datetime-local value", () => {
    const iso = "2026-12-12T13:30:00.000Z";
    expect(fromLocalInput(toLocalInput(iso))).toBe(iso);
    expect(fromLocalInput("")).toBeNull();
    expect(toLocalInput(null)).toBe("");
  });
});

describe("alt text for carousel slides", () => {
  it("names each slide after the first, which reads like a single image's", () => {
    expect(slideAltText("Monsoon", ["The rain writes"], 0, 3)).toBe(defaultAltText("Monsoon", ["The rain writes"]));
    expect(slideAltText("Monsoon", ["and no one", "", "answers."], 1, 3)).toBe(
      "Slide 2 of 3 of “Monsoon”, text: and no one / answers.",
    );
    expect(slideAltText(null, ["x"], 2, 3)).toBe("Slide 3 of 3, text: x");
  });
});
