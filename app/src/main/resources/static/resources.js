const resourceNames = { ROOM: "회의실", EQUIPMENT: "장비", AVAILABLE: "사용가능", MAINTENANCE: "점검중", UNAVAILABLE: "사용불가" };
let resourcePage = 0;
let resourceAdmin = false;
let resourceRequest = 0;

// 자원 요청 오류 표시
function resourceFeedback(error, target, form = false) {
  if (error.status === 401 || (!form && [403, 404].includes(error.status))) {
    showError(error);
    return;
  }
  if (form) focusInvalidField($("resource-dialog"), error);
  $(target).textContent = error.status ? error.message : "서버 연결을 확인해 주세요.";
}

// 자원 목록 검색과 페이지 조회
async function loadResources(page = 0) {
  const request = ++resourceRequest;
  const query = new URLSearchParams({ page });
  for (const [key, value] of new FormData($("resource-search"))) {
    if (value.trim()) query.set(key, value.trim());
  }
  $("resource-notice").textContent = "자원을 불러오는 중입니다.";
  try {
    const result = await api("/resources?" + query);
    if (request !== resourceRequest) return;
    resourcePage = result.page;
    $("resource-list").replaceChildren(...result.content.map(item => {
      const row = document.createElement("li");
      const button = document.createElement("button");
      button.type = "button";
      button.className = "resource-row";
      const title = document.createElement("strong");
      title.textContent = item.name;
      const status = document.createElement("span");
      status.className = "resource-status";
      status.dataset.status = item.status;
      status.textContent = resourceNames[item.status];
      const info = document.createElement("span");
      title.textContent = item.name + " (" + resourceNames[item.type] + ")";
      info.textContent = item.location;
      const approval = document.createElement("span");
      approval.textContent = item.approvalRequired ? "승인 필요" : "즉시 확정";
      button.append(title, info, status, approval);
      button.onclick = () => { selectRow(button); openResource(item.id); };
      row.append(button);
      return row;
    }));
    $("resource-notice").textContent = result.totalElements ? `총 ${result.totalElements}개 (${result.page + 1}/${result.totalPages}페이지)` : "조회된 자원이 없습니다.";
    renderPageNumbers($("resource-pages"), result.page, result.totalPages, loadResources);
    $("resource-prev").disabled = result.page === 0;
    $("resource-next").disabled = result.page + 1 >= result.totalPages;
  } catch (error) {
    if (request === resourceRequest) resourceFeedback(error, "resource-notice");
  }
}

// CSRF 토큰을 포함한 변경 요청
async function resourceWrite(path, method, body) {
  const csrf = await api("/auth/csrf");
  return api(path, {
    method,
    headers: { "Content-Type": "application/json", [csrf.headerName]: csrf.token },
    body: body === undefined ? undefined : JSON.stringify(body)
  });
}

// 자원 대화상자 열기
function resourceDialog(title) {
  $("resource-dialog-title").textContent = title;
  $("resource-dialog-message").textContent = "";
  $("resource-dialog-body").replaceChildren();
  if (!$("resource-dialog").open) $("resource-dialog").show();
  return $("resource-dialog-body");
}

// 자원 작업 버튼 생성
function resourceButton(label, action, primary = false) {
  const button = document.createElement("button");
  button.type = "button";
  button.className = primary ? "primary" : "secondary";
  button.textContent = label;
  button.onclick = action;
  return button;
}

// 자원 상세 조회
async function openResource(id) {
  try {
    const version = ++selectionVersion;
    const item = await api("/resources/" + id);
    if (version === selectionVersion) showResource(item);
  } catch (error) {
    resourceFeedback(error, "resource-notice");
  }
}

// 자원 상세 정보 표시
function showResource(item) {
  const panel = resourceDialog(item.name);
  const details = document.createElement("dl");
  const fields = [
    ["유형", resourceNames[item.type]], ["위치", item.location], ["상태", resourceNames[item.status]],
    ["승인", item.approvalRequired ? "관리자 승인 필요" : "즉시 확정"], ["설명", item.description]
  ];
  if (item.type === "ROOM") fields.push(["수용 인원", item.capacity + "명"], ["비품", item.amenities]);
  else fields.push(["장비 분류", item.category], ["모델", item.modelName], ["관리 번호", item.managementNumber]);
  for (const [label, value] of fields) {
    const term = document.createElement("dt");
    const detail = document.createElement("dd");
    term.textContent = label;
    detail.textContent = value ?? "—";
    details.append(term, detail);
  }
  panel.append(details);
  if (item.active && item.status === "AVAILABLE") {
    const bookingActions = document.createElement("div");
    bookingActions.className = "resource-actions";
    bookingActions.append(resourceButton("예약 신청", () => reservationForm(item), true),
      resourceButton("예약 가능 시간", () => showAvailableTimes(item)));
    panel.append(bookingActions);
  }
  if (!resourceAdmin) return;
  const actions = document.createElement("div");
  actions.className = "resource-actions";
  actions.append(
    resourceButton("수정", () => resourceEditor(item)),
    resourceButton("상태 변경", () => resourceStatus(item)),
    // 자원 비활성화
    resourceButton("비활성화", async event => {
      if (!window.confirm("이 자원을 비활성화할까요?")) return;
      event.currentTarget.disabled = true;
      try {
        await resourceWrite("/admin/resources/" + item.id, "DELETE");
        $("resource-dialog").close();
        await loadResources();
      } catch (error) {
        resourceFeedback(error, "resource-dialog-message", true);
        actions.lastElementChild.disabled = false;
      }
    })
  );
  panel.append(actions);
}

// 날짜별 예약 가능 시간 선택
function showAvailableTimes(item) {
  const panel = resourceDialog("예약 가능 시간");
  const form = document.createElement("form");
  form.className = "resource-editor";
  const today = new Date(Date.now() + 9 * 3600000).toISOString().slice(0, 10);
  const date = resourceField(form, "조회 날짜 (한국 시간)", "date", today, { type: "date", min: today, required: true });
  const result = document.createElement("div");
  result.className = "resource-actions";
  const notice = document.createElement("p");
  notice.setAttribute("role", "status");
  panel.append(item.name, form, notice, result, resourceButton("상세로 돌아가기", () => showResource(item)));
  let version = 0;

  // 선택 날짜의 빈 시간 조회
  async function refresh() {
    const current = ++version;
    result.replaceChildren();
    if (!date.validity.valid) {
      notice.textContent = "오늘 이후의 날짜를 선택하세요.";
      return;
    }
    notice.textContent = "예약 가능 시간을 조회하고 있습니다.";
    try {
      const slots = await api("/resources/" + item.id + "/availability?date=" + date.value);
      if (current !== version || !form.isConnected) return;
      notice.textContent = slots.length ? "시간대를 선택한 뒤 시작과 종료 시각을 조정하세요." : "예약 가능한 시간이 없습니다.";
      for (const slot of slots) {
        const start = slot.startAt.slice(11, 16);
        const end = slot.endAt.startsWith(date.value) ? slot.endAt.slice(11, 16) : "다음 날 00:00";
        result.append(resourceButton(start + " ~ " + end, () => reservationForm(item, slot)));
      }
    } catch (error) {
      if (current !== version || !form.isConnected) return;
      if (error.status === 401) showError(error);
      else notice.textContent = error.message;
    }
  }
  date.onchange = refresh;
  form.onsubmit = event => { event.preventDefault(); refresh(); };
  refresh();
}

// 예약 신청 화면
function reservationForm(item, slot) {
  const panel = resourceDialog("예약 신청");
  const back = () => showResource(item);
  const summary = document.createElement("p");
  summary.textContent = item.name + " / " + (item.approvalRequired ? "관리자 승인 필요" : "즉시 확정");
  const form = document.createElement("form");
  form.className = "resource-editor";
  const start = resourceField(form, "시작 일시 (한국 시간)", "startAt", slot?.startAt.slice(0, 16) ?? "", { type: "datetime-local", required: true });
  const end = resourceField(form, "종료 일시 (한국 시간)", "endAt", slot?.endAt.slice(0, 16) ?? "", { type: "datetime-local", required: true });
  const purpose = resourceField(form, "사용 목적", "purpose", "", { required: true });
  const submit = document.createElement("button");
  submit.className = "primary";
  submit.textContent = "예약 신청";
  const actions = document.createElement("div");
  actions.className = "resource-actions";
  actions.append(resourceButton("상세로 돌아가기", back), submit);
  form.append(actions);
  panel.append(summary, form);

  // 예약 신청 처리
  form.onsubmit = async event => {
    event.preventDefault();
    const message = $("resource-dialog-message");
    const reason = purpose.value.trim();
    if (!reason || end.value <= start.value) {
      message.textContent = !reason ? "사용 목적을 입력하세요." : "종료 일시는 시작 일시보다 늦어야 합니다.";
      return;
    }
    submit.disabled = true;
    message.textContent = "예약을 신청하는 중입니다.";
    try {
      const reservation = await resourceWrite("/reservations", "POST", {
        resourceId: item.id,
        startAt: start.value + ":00+09:00",
        endAt: end.value + ":00+09:00",
        purpose: reason
      });
      if (!$("resource-dialog").open || !form.isConnected) return;
      form.replaceWith(resourceButton("상세로 돌아가기", back));
      const status = reservation.status === "PENDING" ? "승인 대기" : "예약 확정";
      message.textContent = status + " 상태로 접수됐습니다. 예약 번호 " + reservation.id;
      loadReservations();
    } catch (error) {
      if ($("resource-dialog").open && form.isConnected) {
        resourceFeedback(error, "resource-dialog-message", true);
      }
    } finally {
      submit.disabled = false;
    }
  };
}

// 자원 변경 폼 제출 처리
function resourceForm(panel, label, submit) {
  const form = document.createElement("form");
  form.className = "resource-editor";
  const button = document.createElement("button");
  button.className = "primary";
  button.textContent = label;
  form.addEventListener("submit", async event => {
    event.preventDefault();
    button.disabled = true;
    $("resource-dialog-message").textContent = "";
    try {
      const saved = await submit(Object.fromEntries(new FormData(form)));
      showResource(saved);
      $("resource-dialog-message").textContent = "저장했어요.";
      await loadResources(resourcePage);
    } catch (error) {
      resourceFeedback(error, "resource-dialog-message", true);
    } finally {
      button.disabled = false;
    }
  });
  panel.append(form);
  return { form, button };
}

// 자원 입력 항목 생성
function resourceField(form, label, name, value, options = {}) {
  const wrapper = document.createElement("label");
  wrapper.textContent = label;
  const input = document.createElement(options.choices ? "select" : "input");
  if (options.choices) {
    for (const [key, text] of Object.entries(options.choices)) input.add(new Option(text, key));
  } else {
    input.type = options.type ?? "text";
    if (options.min !== undefined) input.min = options.min;
    if (options.maxLength) input.maxLength = options.maxLength;
  }
  input.name = name;
  input.required = Boolean(options.required);
  input.value = value ?? "";
  wrapper.append(input);
  form.append(wrapper);
  return input;
}

// 자원 등록, 수정 화면
function resourceEditor(item) {
  const panel = resourceDialog(item ? "자원 수정" : "자원 등록");
  const { form, button } = resourceForm(panel, "저장", data => {
    const type = item?.type ?? data.type;
    const body = {
      name: data.name.trim(), location: data.location.trim(), description: data.description.trim() || null,
      approvalRequired: data.approvalRequired === "true",
      ...(type === "ROOM" ? { capacity: Number(data.capacity), amenities: data.amenities.trim() || null }
        : { category: data.category.trim(), modelName: data.modelName.trim(), managementNumber: data.managementNumber.trim() })
    };
    if (!item) body.type = type;
    return resourceWrite("/admin/resources" + (item ? "/" + item.id : ""), item ? "PATCH" : "POST", body);
  });
  const type = resourceField(form, "유형", "type", item?.type ?? "ROOM", { choices: { ROOM: "회의실", EQUIPMENT: "장비" } });
  type.disabled = Boolean(item);
  resourceField(form, "이름", "name", item?.name, { required: true, maxLength: 100 });
  resourceField(form, "위치", "location", item?.location, { required: true, maxLength: 150 });
  resourceField(form, "설명", "description", item?.description);
  resourceField(form, "관리자 승인", "approvalRequired", String(item?.approvalRequired ?? false), { choices: { false: "즉시 확정", true: "승인 필요" } });
  const specific = document.createElement("div");
  specific.className = "resource-editor";
  form.append(specific, button);
  // 자원 유형별 입력 항목 표시
  function renderFields() {
    specific.replaceChildren();
    if (type.value === "ROOM") {
      resourceField(specific, "수용 인원", "capacity", item?.capacity, { type: "number", min: 1, required: true });
      resourceField(specific, "비품", "amenities", item?.amenities);
    } else {
      resourceField(specific, "장비 분류", "category", item?.category, { required: true, maxLength: 50 });
      resourceField(specific, "모델명", "modelName", item?.modelName, { required: true, maxLength: 100 });
      resourceField(specific, "관리 번호", "managementNumber", item?.managementNumber, { required: true, maxLength: 100 });
    }
  }
  type.onchange = renderFields;
  renderFields();
}

// 자원 상태 변경
function resourceStatus(item) {
  const panel = resourceDialog("자원 상태 변경");
  const { form, button } = resourceForm(panel, "상태 저장", data => {
    const body = { status: data.status };
    if (data.status !== "AVAILABLE") {
      body.startAt = data.startAt + ":00+09:00";
      body.endAt = data.endAt ? data.endAt + ":00+09:00" : null;
      body.reason = data.reason.trim();
    }
    return resourceWrite("/admin/resources/" + item.id + "/status", "PATCH", body);
  });
  const status = resourceField(form, "상태", "status", item.status, { choices: {
    AVAILABLE: "사용가능", MAINTENANCE: "점검중", UNAVAILABLE: "사용불가"
  } });
  const dates = document.createElement("fieldset");
  dates.className = "resource-editor";
  const start = resourceField(dates, "제한 시작 (한국 시간)", "startAt", "", { type: "datetime-local", required: true });
  resourceField(dates, "제한 종료 (선택)", "endAt", "", { type: "datetime-local" });
  resourceField(dates, "제한 사유", "reason", "", { required: true });
  form.append(dates, button);
  // 이용 제한 기간 입력 설정
  function syncPeriod() {
    dates.hidden = status.value === "AVAILABLE";
    dates.disabled = dates.hidden;
    if (!dates.hidden && !start.value) {
      start.value = new Date(Date.now() + 9 * 3600000).toISOString().slice(0, 16);
    }
  }
  status.onchange = syncPeriod;
  syncPeriod();
}

// 역할별 자원 화면 초기화
function showResourceWorkspace(member) {
  resourceAdmin = member?.role === "ADMIN";
  $("resource-add").hidden = !resourceAdmin;
  if (!member) {
    ++resourceRequest;
    $("resource-list").replaceChildren();
    return;
  }
  loadResources();
}

$("resource-search").onsubmit = event => { event.preventDefault(); loadResources(); };
$("resource-add").onclick = () => resourceEditor(null);
$("resource-close").onclick = () => $("resource-dialog").close();
$("resource-prev").onclick = () => loadResources(resourcePage - 1);
$("resource-next").onclick = () => loadResources(resourcePage + 1);
$("resource-size").onchange = event => event.target.form.requestSubmit();
