package com.example.booking.service;

import com.example.booking.common.error.ApiErrorCode;
import com.example.booking.common.error.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ResourceService {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final Set<String> EDITABLE = Set.of("name", "location", "description", "approvalRequired",
            "capacity", "amenities", "category", "modelName", "managementNumber");

    public enum Type { ROOM, EQUIPMENT }
    public enum Status { AVAILABLE, MAINTENANCE, UNAVAILABLE }

    public record Input(@NotBlank(message = "자원 이름을 입력하세요.") @Size(max = 100, message = "자원 이름은 100자까지 입력하세요.") String name,
                        @NotNull(message = "자원 유형을 선택하세요.") Type type,
                        @NotBlank(message = "위치를 입력하세요.") @Size(max = 150, message = "위치는 150자까지 입력하세요.") String location,
                        String description, @NotNull(message = "승인 여부를 선택하세요.") Boolean approvalRequired,
                        @Positive(message = "수용 인원은 1명 이상이어야 합니다.") Integer capacity, String amenities, String category, String modelName, String managementNumber) {}
    public record Resource(long id, String name, Type type, String location, String description, Status status,
                           boolean active, boolean approvalRequired, Integer capacity, String amenities,
                           String category, String modelName, String managementNumber) {
        Input input() {
            return new Input(name, type, location, description, approvalRequired, capacity,
                    amenities, category, modelName, managementNumber);
        }
    }
    public record Page(List<Resource> content, int page, int size, long totalElements, long totalPages) {}
    public record StatusChange(@NotNull(message = "자원 상태를 선택하세요.") Status status, OffsetDateTime startAt, OffsetDateTime endAt, String reason) {}

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public ResourceService(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    // 활성 자원 목록 조회
    @Transactional(readOnly = true)
    public Page list(Type type, Status status, Integer minCapacity, String keyword, int page, int size) {
        if (page < 0 || size < 1 || minCapacity != null && minCapacity < 1) {
            throw invalid("페이지, 페이지 크기, 최소 수용 인원을 확인하세요.");
        }
        StringBuilder where = new StringBuilder(" FROM resources WHERE active = TRUE");
        List<Object> args = new ArrayList<>();
        if (type != null) {
            where.append(" AND type = ?");
            args.add(type.name());
        }
        if (status != null) {
            where.append(" AND status = ?");
            args.add(status.name());
        }
        if (minCapacity != null) {
            where.append(" AND capacity >= ?");
            args.add(minCapacity);
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (LOCATE(?, name) > 0 OR LOCATE(?, location) > 0)");
            args.add(keyword.strip());
            args.add(keyword.strip());
        }
        long count = jdbc.queryForObject("SELECT COUNT(*)" + where, Long.class, args.toArray());
        args.add(size);
        args.add((long) page * size);
        List<Resource> content = jdbc.query("SELECT *" + where + " ORDER BY id DESC LIMIT ? OFFSET ?",
                this::map, args.toArray());
        return new Page(content, page, size, count, count / size + (count % size == 0 ? 0 : 1));
    }

    public Resource get(long id) {
        return find(id, false);
    }


    public record TimeSlot(OffsetDateTime startAt, OffsetDateTime endAt) {}
    record BusyPeriod(LocalDateTime start, LocalDateTime end) {}

    // 날짜별 예약 가능 시간 조회
    @Transactional(readOnly = true)
    public List<TimeSlot> availableTimes(long id, LocalDate date) {
        LocalDateTime now = LocalDateTime.now(KST);
        if (date == null || date.isBefore(now.toLocalDate()) || date.getYear() > 9999) {
            throw invalid("오늘 이후의 조회 날짜를 입력하세요.");
        }
        Resource resource = get(id);
        if (resource.status() != Status.AVAILABLE) return List.of();

        LocalDateTime cursor = date.atStartOfDay();
        LocalDateTime limit = cursor.plusDays(1);
        if (now.isAfter(cursor)) cursor = now;
        List<BusyPeriod> busy = jdbc.query("""
                SELECT start_at, end_at FROM reservations
                WHERE resource_id = ? AND status IN ('PENDING', 'CONFIRMED')
                    AND start_at < ? AND end_at > ?
                UNION ALL
                SELECT start_at, end_at FROM resource_restrictions
                WHERE resource_id = ? AND start_at < ? AND (end_at IS NULL OR end_at > ?)
                ORDER BY start_at
                """, (row, index) -> new BusyPeriod(row.getObject(1, LocalDateTime.class),
                row.getObject(2, LocalDateTime.class)), id, limit, cursor, id, limit, cursor);

        return freeTimes(cursor, limit, busy);
    }

    // 겹치는 예약과 제한 기간을 제외한 빈 시간 계산
    static List<TimeSlot> freeTimes(LocalDateTime cursor, LocalDateTime limit, List<BusyPeriod> busy) {
        List<TimeSlot> slots = new ArrayList<>();
        for (BusyPeriod period : busy) {
            addSlot(slots, cursor, period.start());
            if (period.end() == null || !period.end().isBefore(limit)) return slots;
            if (period.end().isAfter(cursor)) cursor = period.end();
        }
        addSlot(slots, cursor, limit);
        return slots;
    }

    // 분 단위로 선택 가능한 구간 추가
    private static void addSlot(List<TimeSlot> slots, LocalDateTime start, LocalDateTime end) {
        LocalDateTime first = start.truncatedTo(ChronoUnit.MINUTES);
        if (first.isBefore(start)) first = first.plusMinutes(1);
        LocalDateTime last = end.truncatedTo(ChronoUnit.MINUTES);
        if (first.isBefore(last)) {
            slots.add(new TimeSlot(first.atZone(KST).toOffsetDateTime(), last.atZone(KST).toOffsetDateTime()));
        }
    }

    // 자원 등록
    @Transactional
    public Resource create(Input input) {
        validate(input);
        try {
            jdbc.update("""
                    INSERT INTO resources (name, type, location, description, approval_required, capacity,
                                           amenities, category, model_name, management_number)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, input.name(), input.type().name(), input.location(), input.description(), input.approvalRequired(),
                    input.capacity(), input.amenities(), input.category(), input.modelName(), input.managementNumber());
        } catch (DuplicateKeyException ex) {
            throw duplicateNumber();
        }
        return get(lastId());
    }

    // 자원 정보 수정
    @Transactional
    public Resource edit(long id, ObjectNode patch) {
        ObjectNode merged = mapper.valueToTree(find(id, true).input());
        patch.fields().forEachRemaining(field -> {
            if (!EDITABLE.contains(field.getKey())) {
                throw invalid("수정할 수 없는 자원 항목입니다.");
            }
            merged.set(field.getKey(), field.getValue());
        });
        Input input;
        try {
            input = mapper.convertValue(merged, Input.class);
        } catch (IllegalArgumentException ex) {
            throw invalid("자원 입력 형식을 확인하세요.");
        }
        validate(input);
        try {
            jdbc.update("""
                    UPDATE resources SET name=?, location=?, description=?, approval_required=?, capacity=?,
                                         amenities=?, category=?, model_name=?, management_number=?
                    WHERE id=?
                    """, input.name(), input.location(), input.description(), input.approvalRequired(), input.capacity(),
                    input.amenities(), input.category(), input.modelName(), input.managementNumber(), id);
        } catch (DuplicateKeyException ex) {
            throw duplicateNumber();
        }
        return get(id);
    }

    // 자원 비활성화
    @Transactional
    public void deactivate(long id) {
        int rows = jdbc.update("UPDATE resources SET active = FALSE WHERE id = ? AND active = TRUE", id);
        if (rows == 0 && jdbc.queryForObject("SELECT COUNT(*) FROM resources WHERE id = ?", Long.class, id) == 0) {
            throw missing();
        }
    }

    // 자원 상태 변경과 이용 제한 처리
    @Transactional
    public Resource changeStatus(long id, StatusChange change, long adminId) {
        find(id, true);
        if (change.status() == null) {
            throw invalid("변경할 상태를 입력하세요.");
        }
        if (change.status() == Status.AVAILABLE) {
            if (change.startAt() != null || change.endAt() != null || change.reason() != null) {
                throw invalid("사용가능으로 변경할 때는 상태만 입력하세요.");
            }
        } else {
            registerRestriction(id, change, adminId);
        }
        jdbc.update("UPDATE resources SET status = ? WHERE id = ?", change.status().name(), id);
        return get(id);
    }

    private void registerRestriction(long id, StatusChange change, long adminId) {
        if (change.startAt() == null || !validText(change.reason(), 16000)) {
            throw invalid("제한 시작 시각과 사유를 입력하세요.");
        }
        LocalDateTime now = LocalDateTime.now(KST).withNano(0);
        LocalDateTime start = local(change.startAt());
        LocalDateTime end = change.endAt() == null ? null : local(change.endAt());
        if (end != null && !end.isAfter(start)) {
            throw invalid("제한 종료 시각은 시작 시각보다 늦어야 합니다.");
        }
        jdbc.update("""
                INSERT INTO resource_restrictions (resource_id, type, start_at, end_at, reason, created_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, change.status().name(), start, end, change.reason(), adminId);
        long restrictionId = lastId();
        jdbc.update("""
                UPDATE reservations
                SET status = CASE status WHEN 'PENDING' THEN 'REJECTED' ELSE 'CANCELLED' END,
                    status_reason = ?, restriction_id = ?
                WHERE resource_id = ? AND start_at > ? AND usage_confirmed_at IS NULL
                  AND status IN ('PENDING', 'CONFIRMED') AND end_at > ?
                  AND (? IS NULL OR start_at < ?)
                """, change.reason(), restrictionId, id, now, start, end, end);
    }

    private LocalDateTime local(OffsetDateTime value) {
        return value.atZoneSameInstant(KST).toLocalDateTime().withNano(0);
    }

    private long lastId() {
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private Resource find(long id, boolean lock) {
        String sql = "SELECT * FROM resources WHERE id = ? AND active = TRUE" + (lock ? " FOR UPDATE" : "");
        return jdbc.query(sql, this::map, id).stream().findFirst().orElseThrow(this::missing);
    }

    private Resource map(ResultSet row, int index) throws SQLException {
        return new Resource(row.getLong("id"), row.getString("name"), Type.valueOf(row.getString("type")),
                row.getString("location"), row.getString("description"), Status.valueOf(row.getString("status")),
                row.getBoolean("active"), row.getBoolean("approval_required"), row.getObject("capacity", Integer.class),
                row.getString("amenities"), row.getString("category"), row.getString("model_name"),
                row.getString("management_number"));
    }

    private void validate(Input input) {
        if (!validText(input.name(), 100) || !validText(input.location(), 150) || input.type() == null
                || input.approvalRequired() == null || tooLong(input.description()) || tooLong(input.amenities())) {
            throw invalid("자원 이름, 유형, 위치, 승인 설정과 설명을 확인하세요.");
        }
        if (input.type() == Type.ROOM) {
            if (input.capacity() == null || input.capacity() < 1 || input.category() != null
                    || input.modelName() != null || input.managementNumber() != null) {
                throw invalid("회의실의 수용 인원과 유형별 입력값을 확인하세요.");
            }
        } else if (input.capacity() != null || input.amenities() != null || !validText(input.category(), 50)
                || !validText(input.modelName(), 100) || !validText(input.managementNumber(), 100)) {
            throw invalid("장비 분류, 모델명과 관리 번호를 확인하세요.");
        }
    }

    private boolean tooLong(String value) {
        return value != null && value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 65535;
    }

    private boolean validText(String value, int max) {
        return value != null && !value.isBlank() && value.length() <= max;
    }

    private ApiException invalid(String message) {
        return new ApiException(ApiErrorCode.INVALID_INPUT, message);
    }

    private ApiException missing() {
        return new ApiException(ApiErrorCode.NOT_FOUND, "자원을 찾을 수 없습니다.");
    }

    private ApiException duplicateNumber() {
        return new ApiException(ApiErrorCode.DUPLICATE_MANAGEMENT_NUMBER, "이미 사용 중인 장비 관리 번호입니다.");
    }
}
