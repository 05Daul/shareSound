import { render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "./AuthProvider";
import { RequireAuth } from "./RequireAuth";

const replace = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ replace }) }));

const user = { id: 3, name: "다울", avatarUrl: null };

beforeEach(() => {
  replace.mockReset();
  window.history.replaceState(null, "", "/upload?tab=clips&trackId=7");
});
afterEach(() => vi.unstubAllGlobals());

describe("RequireAuth", () => {
  it("로그아웃 상태면 지금 주소를 next에 담아 로그인 화면으로 보낸다", () => {
    render(
      <AuthProvider hasSession={false}>
        <RequireAuth>비밀</RequireAuth>
      </AuthProvider>,
    );
    expect(screen.queryByText("비밀")).toBeNull();
    expect(replace).toHaveBeenCalledWith("/login?next=%2Fupload%3Ftab%3Dclips%26trackId%3D7");
  });

  it("로그인 상태가 되살아나면 내용을 보이고 보내지 않는다", async () => {
    vi.stubGlobal("fetch", vi.fn(async () => Response.json({ accessToken: "a", user })));
    render(
      <AuthProvider hasSession>
        <RequireAuth>비밀</RequireAuth>
      </AuthProvider>,
    );
    expect(await screen.findByText("비밀")).toBeInTheDocument();
    expect(replace).not.toHaveBeenCalled();
  });
});
