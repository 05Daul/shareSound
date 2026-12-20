import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { AccountMenu } from "./AccountMenu";
import { AuthProvider } from "./AuthProvider";

const user = { id: 3, name: "다울", avatarUrl: null };

function stubFetch(refresh: () => Response) {
  const fetch = vi.fn(async (url: string) => (url === "/auth/refresh" ? refresh() : new Response(null, { status: 204 })));
  vi.stubGlobal("fetch", fetch);
  return fetch;
}

function renderMenu(hasSession: boolean) {
  return render(
    <AuthProvider hasSession={hasSession}>
      <AccountMenu />
    </AuthProvider>,
  );
}

afterEach(() => vi.unstubAllGlobals());

describe("AccountMenu와 AuthProvider", () => {
  it("쿠키가 없으면 바로 로그인 링크를 보이고 갱신을 부르지 않는다", () => {
    const fetch = stubFetch(() => Response.json({ accessToken: "a", user }));
    renderMenu(false);
    expect(screen.getByRole("link", { name: "로그인" })).toHaveAttribute("href", "/login");
    expect(screen.queryByRole("link", { name: "올리기" })).toBeNull();
    expect(fetch).not.toHaveBeenCalled();
  });

  it("쿠키가 있으면 로그인 링크를 보이지 않고, 한 번 갱신해 사용자 사진과 로그아웃을 보인다", async () => {
    const fetch = stubFetch(() => Response.json({ accessToken: "a", user }));
    renderMenu(true);
    expect(screen.queryByRole("link", { name: "로그인" })).toBeNull();

    expect(await screen.findByRole("link", { name: "다울 프로필" })).toHaveAttribute("href", "/users/3");
    expect(screen.getByRole("button", { name: "로그아웃" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "올리기" })).toHaveAttribute("href", "/upload");
    expect(fetch.mock.calls.filter(([url]) => url === "/auth/refresh")).toHaveLength(1);
  });

  it("갱신이 거절되면 로그인 링크로 바뀐다", async () => {
    stubFetch(() => Response.json({ message: "x" }, { status: 401 }));
    renderMenu(true);
    expect(await screen.findByRole("link", { name: "로그인" })).toBeInTheDocument();
  });

  it("로그아웃을 누르면 /auth/logout을 부르고 로그인 링크로 바뀐다", async () => {
    const fetch = stubFetch(() => Response.json({ accessToken: "a", user }));
    renderMenu(true);
    const button = await screen.findByRole("button", { name: "로그아웃" });
    await act(async () => fireEvent.click(button));

    await waitFor(() => expect(screen.getByRole("link", { name: "로그인" })).toBeInTheDocument());
    expect(fetch.mock.calls.some(([url]) => url === "/auth/logout")).toBe(true);
  });
});
