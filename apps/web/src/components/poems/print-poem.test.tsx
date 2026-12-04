import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { PrintPoem } from "./print-poem";

vi.mock("next/navigation", () => ({
  useParams: () => ({ id: "p1" }),
  useRouter: () => ({ replace: vi.fn() }),
}));

const getPoem = vi.hoisted(() => vi.fn());
vi.mock("@/lib/poems/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/poems/api")>()),
  getPoem: (...args: unknown[]) => getPoem(...args),
}));

describe("PrintPoem", () => {
  it("lays out the poem with its language and date", async () => {
    getPoem.mockResolvedValue({
      id: "p1",
      title: "ખ઼ુદ",
      body: "line one\nline two",
      language: "gu",
      writtenAt: "2023-07-25T12:00:00Z",
    });
    render(
      <QueryClientProvider client={new QueryClient()}>
        <PrintPoem />
      </QueryClientProvider>,
    );

    const heading = await screen.findByRole("heading", { name: "ખ઼ુદ" });
    expect(heading.closest("article")).toHaveAttribute("lang", "gu");
    expect(screen.getByText(/line one/)).toHaveTextContent("line one line two");
    expect(screen.getByText("Jul 25, 2023")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Print or save as PDF" })).toBeInTheDocument();
    expect(document.title).toBe("ખ઼ુદ");
  });
});
