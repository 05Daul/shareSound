"use client";

import { useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";
import { Notice } from "@/components/ui/Notice";
import { loginUrl } from "@/lib/site";
import { useAuth } from "./AuthProvider";

/** 로그인한 사용자에게만 children을 그린다. 로그아웃 상태면 로그인 화면으로 보내고, 로그인하면 이 주소로 돌아온다. */
export function RequireAuth({ children }: { children: ReactNode }) {
  const { state } = useAuth();
  const router = useRouter();
  const signedOut = state.status === "signedOut";

  useEffect(() => {
    if (signedOut) router.replace(loginUrl(`${window.location.pathname}${window.location.search}`));
  }, [signedOut, router]);

  if (state.status !== "signedIn") return <Notice role="status">로그인을 확인하는 중입니다.</Notice>;
  return children;
}
