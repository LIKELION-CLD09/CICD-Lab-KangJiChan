let reservationAdmin = false;
let reservationPage = 0;
let reservationRequests = 0;
const reservationStates = {
  PENDING: "승인 대기", CONFIRMED: "예약 확정", REJECTED: "반려",
  CANCELLED: "취소", COMPLETED: "이용 완료", NO_SHOW: "노쇼"
};
const reservationDate = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul", dateStyle: "long", timeStyle: "short"
});

// 예약 시각을 한국 시간으로 표시
function reservationTime(value) {
  return value ? reservationDate.format(new Date(value)) : "—";
}

// 예약 목록 검색과 페이지 조회
async function loadReservations(page = 0) {
  const request = ++reservationRequests;
  const query = new URLSearchParams({ page });
  for (const [name, value] of new FormData($("reservation-search"))) {
    if (value) query.set(name, ["from", "to"].includes(name) ? value + ":00+09:00" : value);
  }
  $("reservation-notice").textContent = "예약을 불러오는 중입니다.";
  try {
    const result = await api((reservationAdmin ? "/admin" : "") + "/reservations?" + query);
    if (request !== reservationRequests) return;
    reservationPage = result.page;
    $("reservation-list").replaceChildren(...result.content.map(item => {
      const r = item.reservation;
      const row = document.createElement("li");
      const button = resourceButton("", () => { selectRow(button); openReservation(r.id); });
      button.className = "resource-row";
      const status = document.createElement("span");
      status.className = "resource-status";
      status.dataset.status = { CONFIRMED: "AVAILABLE", PENDING: "MAINTENANCE", REJECTED: "UNAVAILABLE", NO_SHOW: "UNAVAILABLE" }[r.status] ?? "";
      status.textContent = reservationStates[r.status];
      const time = document.createElement("span");
      time.textContent = reservationTime(r.startAt) + " ~ " + reservationTime(r.endAt);
      const name = document.createElement("strong");
      name.textContent = item.resourceName;
      const applicant = document.createElement("span");
      applicant.textContent = item.memberName;
      button.append(name, time, status, applicant);
      row.append(button);
      return row;
    }));
    $("reservation-notice").textContent = result.totalElements ? `총 ${result.totalElements}건 (${result.page + 1}/${result.totalPages}페이지)` : "조회된 예약이 없습니다.";
    renderPageNumbers($("reservation-pages"), result.page, result.totalPages, loadReservations);
    $("reservation-prev").disabled = result.page === 0;
    $("reservation-next").disabled = result.page + 1 >= result.totalPages;
  } catch (error) {
    if (request === reservationRequests) resourceFeedback(error, "reservation-notice");
  }
}

// 예약 상세 조회
async function openReservation(id) {
  try {
    const version = ++selectionVersion;
    const item = await api("/reservations/" + id);
    if (version === selectionVersion) renderReservation(item);
  } catch (error) {
    resourceFeedback(error, "reservation-notice");
  }
}

// 예약 상세 정보와 처리 메뉴 표시
function renderReservation(item) {
  const r = item.reservation;
  const panel = resourceDialog("예약 상세 #" + r.id);
  const detail = document.createElement("dl");
  const now = Date.now();
  const start = Date.parse(r.startAt);
  const end = Date.parse(r.endAt);
  const confirmed = r.status === "CONFIRMED";
  const pending = r.status === "PENDING";
  const used = Boolean(r.usageConfirmedAt);
  const room = item.resourceType === "ROOM";
  const noShow = confirmed && !used && now >= start + (room ? 10 : 30) * 60000;
  const fields = [
    ["자원", item.resourceName], ["신청자", item.memberName], ["시작", reservationTime(r.startAt)],
    ["종료", reservationTime(r.endAt)], ["목적", r.purpose], ["상태", reservationStates[r.status]],
    ["처리 사유", r.statusReason], ["이용 확인", reservationTime(r.usageConfirmedAt)],
    ["완료 시각", reservationTime(r.completedAt)]
  ];
  if (reservationAdmin && noShow) fields.push(["확인 필요", "노쇼 여부"]);
  if (reservationAdmin && confirmed && used && !room && now >= end) fields.push(["확인 필요", "장비 미반납"]);
  for (const [label, value] of fields) {
    const dt = document.createElement("dt");
    dt.textContent = label;
    const dd = document.createElement("dd");
    dd.textContent = value ?? "—";
    detail.append(dt, dd);
  }
  panel.append(detail);
  const actions = document.createElement("div");
  actions.className = "resource-actions";
  const reason = document.createElement("input");
  reason.name = "reason";
  reason.placeholder = "처리 사유";
  reason.setAttribute("aria-label", "처리 사유");
  // 예약 상태 변경 처리
  const add = (label, action, needsReason = false) => {
    actions.append(resourceButton(label, async event => {
      const button = event.currentTarget;
      const message = $("resource-dialog-message");
      if (needsReason && !reason.value.trim()) {
        message.textContent = "처리 사유를 입력하세요.";
        reason.focus();
        return;
      }
      if (!window.confirm(label + " 처리할까요?")) return;
      for (const option of actions.children) option.disabled = true;
      try {
        const path = (reservationAdmin ? "/admin" : "") + "/reservations/" + r.id + "/" + action;
        const updated = await resourceWrite(path, "POST", needsReason ? { reason: reason.value.trim() } : undefined);
        if (button.isConnected && $("resource-dialog").open) {
          renderReservation({ ...item, reservation: updated });
          message.textContent = "처리했습니다.";
        }
        await loadReservations(reservationPage);
      } catch (error) {
        if (button.isConnected) resourceFeedback(error, "resource-dialog-message", true);
      } finally {
        for (const option of actions.children) option.disabled = false;
      }
    }));
  };
  if (!reservationAdmin) {
    if ((pending || confirmed) && now < start) add("예약 취소", "cancel");
  } else if (pending) {
    if (now < end) add("승인", "approve");
    add("반려", "reject", true);
  } else if (confirmed) {
    if (!used) add("관리자 취소", "cancel", true);
    if (now >= start && !used) add(room ? "이용 확인" : "수령 확인", "confirm-use");
    if (used) add(room ? "이용 완료" : "반납 완료", "complete");
    if (noShow) add("노쇼 처리", "no-show");
  }
  if (reservationAdmin && (pending || confirmed && !used)) panel.append(reason);
  panel.append(actions);
}

// 내 예약, 전체 예약 화면 초기화
function showReservationWorkspace(member) {
  reservationAdmin = member?.role === "ADMIN";
  $("reservation-title").textContent = reservationAdmin ? "전체 예약" : "내 예약";
  $("reservation-search").reset();
  if (member) {
    loadReservations();
  } else {
    ++reservationRequests;
    $("reservation-list").replaceChildren();
  }
}

$("reservation-search").onsubmit = event => { event.preventDefault(); loadReservations(); };
$("reservation-prev").onclick = () => loadReservations(reservationPage - 1);
$("reservation-next").onclick = () => loadReservations(reservationPage + 1);
$("reservation-size").onchange = event => event.target.form.requestSubmit();
