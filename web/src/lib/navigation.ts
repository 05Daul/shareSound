/**
 * 주소를 새로 연다. 브라우저의 상태(메모리의 로그인, 서버가 그린 헤더)를 모두 버리고 처음부터 그린다.
 * 계정을 지운 뒤처럼 화면 전체가 로그아웃 상태로 바뀌어야 할 때 쓴다. 시험에서 바꿔 끼울 수 있게 한 곳에 둔다.
 */
export function reloadTo(path: string): void {
  window.location.replace(path);
}
