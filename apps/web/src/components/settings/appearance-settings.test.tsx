import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it } from "vitest";
import { THEME_STORAGE_KEY } from "@/lib/theme";
import { AppearanceSettings } from "./appearance-settings";

afterEach(() => {
  localStorage.clear();
  delete document.documentElement.dataset.theme;
});

describe("AppearanceSettings", () => {
  it("offers every theme and starts on matching the device", () => {
    render(<AppearanceSettings />);
    const options = screen.getAllByRole("radio");
    expect(options).toHaveLength(7);
    expect(screen.getByRole("radio", { name: /Match my device/ })).toBeChecked();
  });

  it("switches theme when one is picked", async () => {
    render(<AppearanceSettings />);
    await userEvent.click(screen.getByRole("radio", { name: /Linen/ }));
    expect(screen.getByRole("radio", { name: /Linen/ })).toBeChecked();
    expect(document.documentElement.dataset.theme).toBe("linen");
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe("linen");
  });

  it("shows the saved theme", () => {
    localStorage.setItem(THEME_STORAGE_KEY, "midnight");
    render(<AppearanceSettings />);
    expect(screen.getByRole("radio", { name: /Midnight/ })).toBeChecked();
  });
});
