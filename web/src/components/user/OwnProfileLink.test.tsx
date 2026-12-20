import { render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "@/components/auth/AuthProvider";
import { OwnProfileLink } from "./OwnProfileLink";

afterEach(() => vi.unstubAllGlobals());

function renderFor(viewedId: number, signedInAs: number | null) {
  vi.stubGlobal(
    "fetch",
    vi.fn(async () =>
      signedInAs === null
        ? Response.json({ message: "x" }, { status: 401 })
        : Response.json({ accessToken: "a", user: { id: signedInAs, name: "다울", avatarUrl: null } }),
    ),
  );
  render(
    <AuthProvider hasSession={signedInAs !== null}>
      <OwnProfileLink userId={viewedId} />
    </AuthProvider>,
  );
}

describe("OwnProfileLink", () => {
  it("로그인한 본인의 프로필이면 프로필 수정 링크를 보인다", async () => {
    renderFor(3, 3);
    expect(await screen.findByRole("link", { name: "프로필 수정" })).toHaveAttribute("href", "/me/profile");
  });

  it("다른 사람의 프로필이거나 로그아웃 상태면 보이지 않는다", async () => {
    renderFor(4, 3);
    await new Promise((r) => setTimeout(r, 20));
    expect(screen.queryByRole("link", { name: "프로필 수정" })).toBeNull();
  });

  it("로그아웃 상태면 보이지 않는다", () => {
    renderFor(3, null);
    expect(screen.queryByRole("link", { name: "프로필 수정" })).toBeNull();
  });
});
