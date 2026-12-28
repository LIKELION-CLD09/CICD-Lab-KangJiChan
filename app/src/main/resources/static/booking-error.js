const pages = {
  "401": ["로그인이 필요합니다", "로그인한 뒤 이용하려던 화면에 다시 접근해 주세요.", "로그인 화면으로 이동"],
  "403": ["접근 권한이 없습니다", "현재 계정으로 이 메뉴를 이용할 수 없습니다. 홈에서 이용 가능한 메뉴를 확인해 주세요.", "홈으로 돌아가기"],
  "404": ["페이지를 찾을 수 없습니다", "주소가 바뀌었거나 요청한 페이지가 삭제됐을 수 있습니다.", "홈으로 돌아가기"]
};
const code = window.location.pathname.split("/").at(-1);
// 오류 코드별 안내와 이동 버튼 표시
if (Object.hasOwn(pages, code)) {
  const [title, message, action] = pages[code];
  const badge = document.getElementById("error-code");
  badge.textContent = code;
  badge.hidden = false;
  document.getElementById("error-title").textContent = title;
  document.getElementById("error-message").textContent = message;
  document.getElementById("error-action").textContent = action;
  document.title = title + " | 공유 자원 예약";
}
