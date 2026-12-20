import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";
import { SlideAltTexts } from "./slide-alt-texts";

function Harness({ count, initialRest = [], onFill = vi.fn() }: { count: number; initialRest?: string[]; onFill?: () => void }) {
  const [first, setFirst] = useState("One");
  const [rest, setRest] = useState(initialRest);
  return (
    <>
      <SlideAltTexts
        count={count}
        first={first}
        rest={rest}
        onChange={(f, r) => {
          setFirst(f);
          setRest(r);
        }}
        onFill={onFill}
      />
      <output data-testid="saved">{JSON.stringify([first, rest])}</output>
    </>
  );
}

describe("Alt text for each slide", () => {
  it("edits each slide's text, the first being the post's own", async () => {
    render(<Harness count={3} />);
    expect(screen.getByRole("textbox", { name: "Alt text for slide 1" })).toHaveValue("One");
    await userEvent.type(screen.getByRole("textbox", { name: "Alt text for slide 3" }), "Three");
    expect(screen.getByTestId("saved")).toHaveTextContent('["One",["","Three"]]');
    expect(screen.getByRole("button", { name: "Copy slide 2's alt text" })).toBeDisabled();
  });

  it("copies a slide's text and fills them all from the slides", async () => {
    const onFill = vi.fn();
    const user = userEvent.setup();
    render(<Harness count={2} onFill={onFill} />);
    await user.click(screen.getByRole("button", { name: "Copy slide 1's alt text" }));
    expect(await navigator.clipboard.readText()).toBe("One");
    expect(screen.getByRole("button", { name: "Copy slide 1's alt text" })).toHaveTextContent("Copied");
    await user.click(screen.getByRole("button", { name: "Fill in from the slides" }));
    expect(onFill).toHaveBeenCalled();
  });

  it("says when text was written for slides the design no longer has", () => {
    render(<Harness count={2} initialRest={["Two", "Three"]} />);
    expect(screen.getByText(/alt text for 1 more slide is kept but won't be used/)).toBeInTheDocument();
  });
});
