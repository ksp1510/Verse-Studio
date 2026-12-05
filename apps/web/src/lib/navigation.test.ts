import { describe, expect, it } from "vitest";
import { findNavItem, isActive, navigation } from "./navigation";

describe("navigation", () => {
  it("has unique routes", () => {
    const hrefs = navigation.flatMap((g) => g.items.map((i) => i.href));
    expect(new Set(hrefs).size).toBe(hrefs.length);
  });

  it("matches the TDD navigation groups", () => {
    expect(navigation.map((g) => g.label)).toEqual(["Companion", "Create", "Publish", "Discover", "Settings"]);
  });

  it("treats nested routes as active but not the root for everything", () => {
    expect(isActive("/library", "/library/123")).toBe(true);
    expect(isActive("/", "/library")).toBe(false);
    expect(isActive("/write", "/writer")).toBe(false);
  });

  it("highlights only the most specific item", () => {
    expect(isActive("/settings", "/settings")).toBe(true);
    expect(isActive("/settings/memory", "/settings/memory")).toBe(true);
    expect(isActive("/settings", "/settings/memory")).toBe(false);
  });

  it("finds items by href", () => {
    expect(findNavItem("/collections")?.phase).toBe(2);
  });
});
