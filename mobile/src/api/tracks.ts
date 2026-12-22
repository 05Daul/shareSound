import { api, ApiError } from "./client";
import type { TrackPage } from "./types";

export const PAGE_SIZE = 20;

/** 공개 트랙 목록(완료된 것만, 최신순)의 첫 쪽. 실패하면 ApiError, 연결하지 못하면 fetch의 오류를 던진다. */
export async function listTracks(): Promise<TrackPage> {
  const { data, response } = await api.GET("/api/tracks", { params: { query: { size: PAGE_SIZE } } });
  if (data === undefined) throw new ApiError(response.status, `트랙 목록 요청이 실패했습니다 (${response.status})`);
  return data;
}
