import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api/client";
import { LoginForm } from "./login-form";

const replace = vi.fn();
let searchParams = new URLSearchParams();
vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace }),
  useSearchParams: () => searchParams,
}));

const login = vi.fn();
vi.mock("@/lib/auth/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/auth/api")>()),
  login: (...args: unknown[]) => login(...args),
}));

function renderForm() {
  const client = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <LoginForm />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  replace.mockReset();
  login.mockReset();
  searchParams = new URLSearchParams();
});

describe("LoginForm", () => {
  it("signs in and continues to the requested page", async () => {
    searchParams = new URLSearchParams("next=/library");
    login.mockResolvedValue({ id: "1", email: "me@example.com", displayName: "Me" });
    renderForm();

    await userEvent.type(screen.getByLabelText("Email"), " me@example.com ");
    await userEvent.type(screen.getByLabelText("Password"), "secret");
    await userEvent.click(screen.getByRole("button", { name: "Sign in" }));

    expect(login).toHaveBeenCalledWith({ email: "me@example.com", password: "secret" }, expect.anything());
    await vi.waitFor(() => expect(replace).toHaveBeenCalledWith("/library"));
  });

  it("ignores an off-site next parameter", async () => {
    searchParams = new URLSearchParams("next=https://evil.example");
    login.mockResolvedValue({ id: "1", email: "me@example.com", displayName: "Me" });
    renderForm();

    await userEvent.type(screen.getByLabelText("Email"), "me@example.com");
    await userEvent.type(screen.getByLabelText("Password"), "secret");
    await userEvent.click(screen.getByRole("button", { name: "Sign in" }));

    await vi.waitFor(() => expect(replace).toHaveBeenCalledWith("/"));
  });

  it("shows a clear message for wrong credentials", async () => {
    login.mockRejectedValue(new ApiError(401, "INVALID_CREDENTIALS", "Invalid credentials"));
    renderForm();

    await userEvent.type(screen.getByLabelText("Email"), "me@example.com");
    await userEvent.type(screen.getByLabelText("Password"), "wrong");
    await userEvent.click(screen.getByRole("button", { name: "Sign in" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("That email and password don't match.");
    expect(replace).not.toHaveBeenCalled();
  });

  it("explains rate limiting", async () => {
    login.mockRejectedValue(new ApiError(429, "TOO_MANY_ATTEMPTS", "Too many"));
    renderForm();

    await userEvent.type(screen.getByLabelText("Email"), "me@example.com");
    await userEvent.type(screen.getByLabelText("Password"), "x");
    await userEvent.click(screen.getByRole("button", { name: "Sign in" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(/Too many attempts/);
  });
});
