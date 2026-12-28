const $ = id => document.getElementById(id);

// 안내 메시지 표시
function notice(message = "", error = false) {
  $("notice").textContent = message;
  $("notice").classList.toggle("error", error);
}

// 공통 API 요청
async function api(path, options = {}) {
  const response = await fetch(path, { credentials: "same-origin", cache: "no-store", ...options });
  if (response.status === 204) return null;
  const data = await response.json().catch(() => null);
  if (!response.ok) {
    const error = new Error(data?.message ?? `요청 처리에 실패했습니다. (${response.status})`);
    error.status = response.status;
    error.code = data?.code;
    error.field = data?.field;
    throw error;
  }
  return data;
}

// 잘못된 입력칸 표시
function focusInvalidField(container, error) {
  if (!container || !error.field) return;
  const input = Array.from(container.querySelectorAll("input, select, textarea"))
    .find(element => element.name === error.field && !element.disabled);
  if (input) {
    input.setAttribute("aria-invalid", "true");
    input.focus();
    input.addEventListener("input", () => input.removeAttribute("aria-invalid"), { once: true });
  }
}

// 로그인, 회원가입 폼 전환
function showForm(login) {
  $("login").hidden = !login;
  $("signup").hidden = login;
  $("show-login").setAttribute("aria-pressed", login);
  $("show-signup").setAttribute("aria-pressed", !login);
  $("form-title").textContent = login ? "계정 로그인" : "직원 회원가입";
  notice();
}

// 공통 오류 페이지 이동
function showError(error) {
  const status = [401, 403, 404].includes(error.status) ? error.status : 500;
  window.location.assign("/error/" + status);
}

// 업무 메뉴 전환
let selectionVersion = 0;
function selectWork(resources) {
  selectionVersion++;
  $("resource-dialog").close();
  $("resource-view").hidden = !resources;
  $("reservation-view").hidden = resources;
  $("resource-tab").setAttribute("aria-pressed", resources);
  $("reservation-tab").setAttribute("aria-pressed", !resources);
  $("detail-prompt").textContent = resources ? "자원을 선택하면 상세 정보가 표시됩니다." : "예약을 선택하면 처리 내역이 표시됩니다.";
  document.querySelectorAll(".resource-row[aria-current]").forEach(row => row.removeAttribute("aria-current"));
}

function selectRow(button) {
  document.querySelectorAll(".resource-row[aria-current]").forEach(row => row.removeAttribute("aria-current"));
  button.setAttribute("aria-current", "true");
}

$("resource-tab").onclick = () => selectWork(true);
$("reservation-tab").onclick = () => selectWork(false);

// 로그인 상태에 따른 홈 표시
function showMember(member) {
  $("auth").hidden = Boolean(member);
  $("workspace").hidden = !member;
  $("logout").hidden = !member;
  $("worknav").hidden = !member;
  $("account").hidden = !member;
  showResourceWorkspace(member);
  showReservationWorkspace(member);
  if (!member) {
    $("resource-dialog").close();
    showForm(true);
    return;
  }
  const admin = member.role === "ADMIN";
  $("account").textContent = member.name + " / " + (admin ? "관리자" : "직원");
  $("account").title = member.username + " / " + member.role;
  $("resource-tab").textContent = admin ? "자원 관리" : "자원 예약";
  $("reservation-tab").textContent = admin ? "예약 처리" : "내 예약";
  $("resource-title").textContent = $("resource-tab").textContent;
  $("reservation-title").textContent = $("reservation-tab").textContent;
  selectWork(!admin);
  notice();
}

$("show-login").onclick = () => showForm(true);
$("show-signup").onclick = () => showForm(false);

// 로그인, 회원가입 처리
for (const action of ["login", "signup"]) {
  $(action).addEventListener("submit", async event => {
    event.preventDefault();
    const form = event.currentTarget;
    const button = form.querySelector("button");
    const payload = Object.fromEntries(new FormData(form));
    button.disabled = true;
    notice();
    try {
      const member = await api("/auth/" + action, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload)
      });
      form.reset();
      if (action === "login") {
        showMember(member);
      } else {
        showForm(true);
        $("login-id").value = member.username;
        $("login-password").focus();
        notice("가입이 완료됐습니다. 새 계정으로 로그인하세요.");
      }
    } catch (error) {
      focusInvalidField(form, error);
      notice(error.status ? error.message : "서버 연결을 확인한 뒤 다시 시도해 주세요.", true);
    } finally {
      button.disabled = false;
    }
  });
}

// 세션 로그아웃
$("logout").onclick = async () => {
  $("logout").disabled = true;
  try {
    const csrf = await api("/auth/csrf");
    await api("/auth/logout", { method: "POST", headers: { [csrf.headerName]: csrf.token } });
    showMember(null);
    notice("로그아웃했습니다.");
  } catch (error) {
    showError(error);
  } finally {
    $("logout").disabled = false;
  }
};

// 페이지 로딩 시 로그인 상태 확인
document.addEventListener("DOMContentLoaded", () => {
  api("/auth/me").then(showMember).catch(error => {
    if (error.status === 401) {
      showMember(null);
    } else {
      showError(error);
    }
  });
});

// 현재 페이지 주변의 번호 표시
function renderPageNumbers(container, page, totalPages, loadPage) {
  const hadFocus = container.contains(document.activeElement);
  const first = Math.max(0, Math.min(page - 2, totalPages - 5));
  const end = Math.min(first + 5, totalPages);
  container.replaceChildren();
  for (let index = first; index < end; index++) {
    const button = document.createElement("button");
    button.type = "button";
    button.textContent = String(index + 1);
    button.setAttribute("aria-label", (index + 1) + "페이지");
    if (index === page) button.setAttribute("aria-current", "page");
    button.onclick = () => { if (index !== page) loadPage(index); };
    container.append(button);
  }
  if (hadFocus) container.querySelector('[aria-current="page"]')?.focus();
}
