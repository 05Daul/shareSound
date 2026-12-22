import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { File as NodeFile } from "node:buffer";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AccountMenu } from "@/components/auth/AccountMenu";
import { AuthProvider } from "@/components/auth/AuthProvider";
import { ProfileEditor } from "./ProfileEditor";

// 테스트 환경의 Request는 상대 주소를 받지 않는다. AuthProvider의 api(baseUrl "")에 절대 주소의 기준만 넣는다.
vi.mock("openapi-fetch", async (importOriginal) => {
  const actual = await importOriginal<typeof import("openapi-fetch")>();
  return { default: (options: Parameters<typeof actual.default>[0]) => actual.default({ ...options, baseUrl: "http://localhost" }) };
});

const refresh = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ refresh, replace: vi.fn(), push: vi.fn() }) }));

const reloadTo = vi.fn();
vi.mock("@/lib/navigation", () => ({ reloadTo: (path: string) => reloadTo(path) }));

const me = { id: 3, name: "다울", avatarUrl: "/api/users/3/avatar?v=old" as string | null };
const profile = (over: Partial<typeof me>) => ({ ...me, ...over, createdAt: "2026-01-01T00:00:00Z", trackCount: 0, clipCount: 0 });

type Sent = { method: string; path: string; auth: string | null; body: Request };
let sent: Sent[];
let relayed: string[];
let reply: (req: Request) => Response;

// jsdom의 FormData와 File은 Node의 Request 본문이 되지 못한다. 파일 본문이 실제로 실리는지 보려고 Node의 것으로 바꾼다.
const NodeFormData = (await new Request("http://x", { method: "POST", body: new URLSearchParams("a=b") }).formData()).constructor as typeof FormData;

beforeEach(() => {
  refresh.mockReset();
  reloadTo.mockReset();
  relayed = [];
  vi.stubGlobal("FormData", NodeFormData);
  sent = [];
  reply = () => new Response(null, { status: 404 });
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL) => {
      if (input === "/auth/refresh") return Response.json({ accessToken: "tok", user: me });
      if (typeof input === "string") {
        relayed.push(input);
        return new Response(null, { status: 204 });
      }
      const req = input as Request;
      sent.push({ method: req.method, path: new URL(req.url).pathname, auth: req.headers.get("authorization"), body: req });
      return reply(req);
    }),
  );
  let n = 0;
  vi.stubGlobal("URL", Object.assign(URL, { createObjectURL: vi.fn(() => `blob:preview-${++n}`), revokeObjectURL: vi.fn() }));
});
afterEach(() => vi.unstubAllGlobals());

async function renderEditor() {
  render(
    <AuthProvider hasSession>
      <AccountMenu />
      <ProfileEditor />
    </AuthProvider>,
  );
  await screen.findByLabelText("이름");
}

function photo(name: string, size = 10): File {
  const f = new NodeFile(["x"], name, { type: "image/png" }) as unknown as File;
  Object.defineProperty(f, "size", { value: size });
  return f;
}

const headerAvatar = () => screen.getByRole("link", { name: /프로필$/ });

describe("ProfileEditor", () => {
  it("이름을 바꾸면 앞뒤 공백을 뺀 이름을 같은 출처 /api/me로 보내고, 헤더와 서버 화면을 바로 갱신한다", async () => {
    reply = () => Response.json(profile({ name: "새 이름" }));
    await renderEditor();
    fireEvent.change(screen.getByLabelText("이름"), { target: { value: "  새 이름 " } });
    await act(async () => fireEvent.click(screen.getByRole("button", { name: "이름 저장" })));

    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent[0]).toMatchObject({ method: "PATCH", path: "/api/me", auth: "Bearer tok" });
    expect(await sent[0]!.body.json()).toEqual({ name: "새 이름" });
    expect(await screen.findByRole("status")).toHaveTextContent("이름을 바꿨습니다.");
    expect(headerAvatar()).toHaveAccessibleName("새 이름 프로필");
    expect(refresh).toHaveBeenCalled();
  });

  it("공백만 있는 이름은 보내지 않고 알린다", async () => {
    await renderEditor();
    fireEvent.change(screen.getByLabelText("이름"), { target: { value: "   " } });
    await act(async () => fireEvent.click(screen.getByRole("button", { name: "이름 저장" })));
    expect(screen.getByRole("alert")).toHaveTextContent("이름을 입력해 주세요.");
    expect(sent).toHaveLength(0);
  });

  it("서버가 거절하면 서버의 문구를 그대로 보이고 헤더는 그대로다", async () => {
    reply = () => Response.json({ message: "이름은 1~50자여야 합니다." }, { status: 400 });
    await renderEditor();
    fireEvent.change(screen.getByLabelText("이름"), { target: { value: "다른 이름" } });
    await act(async () => fireEvent.click(screen.getByRole("button", { name: "이름 저장" })));
    expect(await screen.findByRole("alert")).toHaveTextContent("이름은 1~50자여야 합니다.");
    expect(headerAvatar()).toHaveAccessibleName("다울 프로필");
    expect(refresh).not.toHaveBeenCalled();
  });

  it("사진을 고르면 미리보기를 보이고, 저장하면 multipart avatar로 보내 헤더 사진을 새 주소로 바꾼다", async () => {
    reply = () => Response.json(profile({ avatarUrl: "/api/users/3/avatar?v=new" }));
    await renderEditor();
    const chosen = photo("me.png");
    fireEvent.change(screen.getByLabelText("새 사진"), { target: { files: [chosen] } });
    expect(screen.getByText("미리보기입니다. 저장하면 바뀝니다.")).toBeInTheDocument();
    expect(document.querySelector('img[src="blob:preview-1"]')).not.toBeNull();

    await act(async () => fireEvent.click(screen.getByRole("button", { name: "사진 저장" })));

    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent[0]).toMatchObject({ method: "PUT", path: "/api/me/avatar", auth: "Bearer tok" });
    expect(sent[0]!.body.headers.get("content-type")).toMatch(/^multipart\/form-data; boundary=/);
    expect(await sent[0]!.body.text()).toContain('name="avatar"; filename="me.png"');
    expect(await screen.findByRole("status")).toHaveTextContent("사진을 바꿨습니다.");
    expect(headerAvatar().querySelector("img")).toHaveAttribute("src", "/api/users/3/avatar?v=new");
    expect(URL.revokeObjectURL).toHaveBeenCalledWith("blob:preview-1");
    expect(refresh).toHaveBeenCalled();
  });

  it("5MB를 넘거나 받지 않는 형식이면 고르자마자 알리고 보낼 수 없다", async () => {
    await renderEditor();
    fireEvent.change(screen.getByLabelText("새 사진"), { target: { files: [photo("big.png", 5 * 1024 * 1024 + 1)] } });
    expect(screen.getByRole("alert")).toHaveTextContent("사진 파일은 5MB를 넘을 수 없습니다.");
    expect(screen.getByRole("button", { name: "사진 저장" })).toBeDisabled();
    fireEvent.change(screen.getByLabelText("새 사진"), { target: { files: [photo("IMG_1.heic")] } });
    expect(screen.getByRole("alert")).toHaveTextContent("HEIC 사진은 받지 않습니다.");
    expect(screen.getByRole("button", { name: "사진 저장" })).toBeDisabled();
    expect(sent).toHaveLength(0);
  });

  it("사진 지우기는 한 번 확인한 뒤에만 보내고, 지우면 헤더가 첫 글자로 돌아간다", async () => {
    reply = () => new Response(null, { status: 204 });
    await renderEditor();
    fireEvent.click(screen.getByRole("button", { name: "사진 지우기" }));
    expect(sent).toHaveLength(0);
    fireEvent.click(screen.getByRole("button", { name: "취소" }));
    expect(screen.queryByRole("group", { name: "사진 지우기 확인" })).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "사진 지우기" }));
    await act(async () => fireEvent.click(screen.getByRole("button", { name: "지우기" })));

    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent.map((s) => `${s.method} ${s.path}`)).toEqual(["DELETE /api/me/avatar"]);
    await waitFor(() => expect(headerAvatar().querySelector("img")).toBeNull());
    expect(headerAvatar()).toHaveTextContent("다");
    expect(screen.queryByRole("button", { name: "사진 지우기" })).toBeNull();
  });

  describe("계정 삭제", () => {
    it("무엇이 지워지는지 알리고, 이름을 그대로 입력해야 버튼이 켜진다", async () => {
      await renderEditor();
      const section = screen.getByRole("region", { name: "계정 삭제" });
      expect(section).toHaveTextContent("되돌릴 수 없습니다");
      expect(section).toHaveTextContent("트랙");
      expect(section).toHaveTextContent("클립");
      expect(section).toHaveTextContent("프로필");

      fireEvent.click(screen.getByRole("button", { name: "계정 삭제…" }));
      const confirm = screen.getByRole("button", { name: "계정 삭제" });
      expect(confirm).toBeDisabled();
      fireEvent.change(screen.getByLabelText(/확인을 위해 이름\(다울\)을 입력하세요/), { target: { value: "다" } });
      expect(confirm).toBeDisabled();
      fireEvent.change(screen.getByLabelText(/확인을 위해 이름/), { target: { value: "다울" } });
      expect(confirm).toBeEnabled();

      fireEvent.click(screen.getByRole("button", { name: "취소" }));
      expect(screen.queryByRole("button", { name: "계정 삭제" })).toBeNull();
      expect(sent).toHaveLength(0);
    });

    it("지우면 DELETE /api/me를 보내고, 리프레시 쿠키를 지운 뒤 로그아웃 상태로 홈을 새로 연다", async () => {
      reply = () => new Response(null, { status: 204 });
      await renderEditor();
      fireEvent.click(screen.getByRole("button", { name: "계정 삭제…" }));
      fireEvent.change(screen.getByLabelText(/확인을 위해 이름/), { target: { value: "다울" } });
      await act(async () => fireEvent.click(screen.getByRole("button", { name: "계정 삭제" })));

      await waitFor(() => expect(reloadTo).toHaveBeenCalledWith("/"));
      expect(sent.map((s) => `${s.method} ${s.path} ${s.auth}`)).toEqual(["DELETE /api/me Bearer tok"]);
      expect(relayed).toEqual(["/auth/logout"]);
    });

    it("서버가 거절하면 문구를 보이고 로그인 상태와 쿠키를 그대로 둔다", async () => {
      reply = () => Response.json({ message: "서버 오류입니다." }, { status: 500 });
      await renderEditor();
      fireEvent.click(screen.getByRole("button", { name: "계정 삭제…" }));
      fireEvent.change(screen.getByLabelText(/확인을 위해 이름/), { target: { value: "다울" } });
      await act(async () => fireEvent.click(screen.getByRole("button", { name: "계정 삭제" })));

      expect(await screen.findByRole("alert")).toHaveTextContent("서버 오류입니다.");
      expect(relayed).toEqual([]);
      expect(reloadTo).not.toHaveBeenCalled();
    });
  });
});
