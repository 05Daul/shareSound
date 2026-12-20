import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { AuthProvider } from "./AuthProvider";
import { LoginPanel, type LoginOptions } from "./LoginPanel";

vi.mock("next/navigation", () => ({ useRouter: () => ({ replace: vi.fn() }) }));

function renderPanel(options: LoginOptions) {
  return render(
    <AuthProvider hasSession={false}>
      <LoginPanel options={options} />
    </AuthProvider>,
  );
}

describe("LoginPanel", () => {
  it("DEV_LOGIN이 꺼져 있으면 개발용 로그인을 그리지 않는다", () => {
    renderPanel({ devLogin: false, google: false, kakao: false });
    expect(screen.queryByRole("button", { name: /개발용 로그인/ })).toBeNull();
    expect(screen.queryByLabelText("개발용 로그인 이름")).toBeNull();
  });

  it("켜져 있으면 이름 입력과 개발용 로그인 버튼을 그린다", () => {
    renderPanel({ devLogin: true, google: false, kakao: false });
    expect(screen.getByLabelText("개발용 로그인 이름")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "개발용 로그인" })).toBeDisabled(); // 이름을 넣기 전
  });

  it("Google과 카카오 버튼은 설정이 없으면 비활성이고 그렇다고 알린다", () => {
    renderPanel({ devLogin: false, google: false, kakao: false });
    const google = screen.getByRole("button", { name: /Google/ });
    expect(google).toBeDisabled();
    expect(google).toHaveTextContent("설정 없음");
    expect(screen.getByRole("button", { name: /카카오/ })).toBeDisabled();
  });
});
