import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { MobileBar } from "./mobile-bar";

function bar() {
  return render(
    <MobileBar status={<span>All changes synced</span>}>
      <nav aria-label="Main">
        <a href="#library">Poetry Library</a>
      </nav>
    </MobileBar>,
  );
}

describe("The phone top bar", () => {
  it("opens the navigation, and closes it when a page is chosen", async () => {
    bar();
    const menu = screen.getByRole("button", { name: "Menu" });
    expect(menu).toHaveAttribute("aria-expanded", "false");
    expect(screen.queryByRole("navigation", { name: "Main" })).not.toBeInTheDocument();
    expect(screen.getByText("All changes synced")).toBeInTheDocument();

    await userEvent.click(menu);
    expect(screen.getByRole("button", { name: "Close" })).toHaveAttribute("aria-expanded", "true");
    expect(document.body.style.overflow).toBe("hidden");

    await userEvent.click(screen.getByRole("link", { name: "Poetry Library" }));
    expect(screen.queryByRole("navigation", { name: "Main" })).not.toBeInTheDocument();
    expect(document.body.style.overflow).toBe("");
  });

  it("closes on Escape and gives focus back to the Menu button", async () => {
    bar();
    await userEvent.click(screen.getByRole("button", { name: "Menu" }));
    await userEvent.keyboard("{Escape}");
    expect(screen.queryByRole("navigation", { name: "Main" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Menu" })).toHaveFocus();
  });
});
