import { cache } from "react";
import { api, ApiError } from "./client";
import type { ClipResponse, Page, ProfileResponse, TrackResponse } from "./types";

type Result<T> = { data?: T; response: Response };

/** 없으면(404) null, 그 밖의 실패는 오류로 던진다. 페이지가 notFound()와 오류 화면을 나눠 쓴다. */
function orNull<T>({ data, response }: Result<T>): T | null {
  if (response.status === 404) return null;
  if (data === undefined) throw new ApiError(response.status, `요청에 실패했습니다 (${response.status})`);
  return data;
}

function required<T>({ data, response }: Result<T>): T {
  if (data === undefined) throw new ApiError(response.status, `요청에 실패했습니다 (${response.status})`);
  return data;
}

export const PAGE_SIZE = 20;

export type ListQuery = { page?: number; size?: number; userId?: number };

export async function listTracks(query: ListQuery = {}): Promise<Page<TrackResponse>> {
  return required(await api.GET("/api/tracks", { params: { query: { size: PAGE_SIZE, ...query } } }));
}

export async function listClips(query: ListQuery & { trackId?: number } = {}): Promise<Page<ClipResponse>> {
  return required(await api.GET("/api/clips", { params: { query: { size: PAGE_SIZE, ...query } } }));
}

// 같은 요청 안에서 generateMetadata와 페이지가 함께 부르므로 한 번만 가져오게 cache로 감싼다.
export const getTrack = cache(async (id: number): Promise<TrackResponse | null> =>
  orNull(await api.GET("/api/tracks/{id}", { params: { path: { id } } })),
);

// 같은 요청 안에서 generateMetadata와 페이지가 함께 부르므로 한 번만 가져오게 cache로 감싼다.
export const getClip = cache(async (id: number): Promise<ClipResponse | null> =>
  orNull(await api.GET("/api/clips/{id}", { params: { path: { id } } })),
);

// 같은 요청 안에서 generateMetadata와 페이지가 함께 부르므로 한 번만 가져오게 cache로 감싼다.
export const getProfile = cache(async (id: number): Promise<ProfileResponse | null> =>
  orNull(await api.GET("/api/users/{id}", { params: { path: { id } } })),
);
