package com.example.booking.service;

import com.example.booking.common.error.ApiErrorCode;
import com.example.booking.common.error.ApiException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationService {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private final JdbcTemplate jdbc;

    public ReservationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Request(@Positive(message = "자원 번호는 양수여야 합니다.") long resourceId, @NotNull(message = "시작 일시를 입력하세요.") OffsetDateTime startAt,
                          @NotNull(message = "종료 일시를 입력하세요.") OffsetDateTime endAt, @NotBlank(message = "사용 목적을 입력하세요.") String purpose) {}

    public record Reservation(long id, long userId, long resourceId, OffsetDateTime startAt, OffsetDateTime endAt,
                              String purpose, String status, String statusReason, Long restrictionId,
                              OffsetDateTime usageConfirmedAt, OffsetDateTime completedAt, OffsetDateTime createdAt) {}

    private record Availability(boolean active, String status, boolean approvalRequired) {}

    // 예약 신청과 중복 검사
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Reservation create(long userId, Request request) {
        LocalDateTime start = local(request.startAt());
        LocalDateTime end = local(request.endAt());
        if (!end.isAfter(start) || request.purpose().getBytes(StandardCharsets.UTF_8).length > 65535) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT, "예약 시간과 사용 목적을 확인하세요.");
        }

        // 같은 자원의 예약과 운영 변경을 직렬화
        Availability resource = jdbc.query("""
                SELECT active, status, approval_required FROM resources WHERE id = ? FOR UPDATE
                """, (row, index) -> new Availability(row.getBoolean("active"),
                row.getString("status"), row.getBoolean("approval_required")), request.resourceId())
                .stream().findFirst().orElseThrow(
                        () -> new ApiException(ApiErrorCode.NOT_FOUND, "자원을 찾을 수 없습니다."));

        LocalDateTime now = LocalDateTime.now(KST);
        if (start.isBefore(now)) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT, "예약 시작은 현재 시각 이후여야 합니다.");
        }
        if (!resource.active() || !"AVAILABLE".equals(resource.status())) {
            throw new ApiException(ApiErrorCode.RESOURCE_UNAVAILABLE, "현재 예약할 수 없는 자원입니다.");
        }

        boolean restricted = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM resource_restrictions WHERE resource_id = ?
                    AND start_at < ? AND (end_at IS NULL OR end_at > ?))
                """, Boolean.class, request.resourceId(), end, start);
        if (restricted) {
            throw new ApiException(ApiErrorCode.RESOURCE_UNAVAILABLE, "요청 시간에 이용 제한이 있습니다.");
        }

        boolean overlap = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM reservations WHERE resource_id = ?
                    AND status IN ('PENDING', 'CONFIRMED') AND start_at < ? AND end_at > ?)
                """, Boolean.class, request.resourceId(), end, start);
        if (overlap) {
            throw new ApiException(ApiErrorCode.RESERVATION_OVERLAP, "이 시간에 이미 예약된 자원입니다.");
        }

        String status = resource.approvalRequired() ? "PENDING" : "CONFIRMED";
        LocalDateTime created = now.withNano(0);
        jdbc.update("""
                INSERT INTO reservations (user_id, resource_id, start_at, end_at, purpose, status, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, userId, request.resourceId(), start, end, request.purpose(), status, created);
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return new Reservation(id, userId, request.resourceId(), offset(start), offset(end), request.purpose(), status,
                null, null, null, null, offset(created));
    }


    private static final String DETAILS = """
            SELECT r.*, s.name AS resource_name, s.type AS resource_type, u.name AS member_name
            FROM reservations r JOIN resources s ON s.id = r.resource_id JOIN users u ON u.id = r.user_id
            """;
    public record Detail(Reservation reservation, String resourceName, String resourceType, String memberName) {}
    public record Page(java.util.List<Detail> content, int page, int size, long totalElements, long totalPages) {}
    public enum Action { APPROVE, REJECT, CANCEL, CONFIRM_USE, COMPLETE, NO_SHOW }

    @Transactional(readOnly = true)
    public Page list(Long owner, String status, Long resourceId, OffsetDateTime from, OffsetDateTime to,
                     int page, int size) {
        if (page < 0 || size < 1 || from != null && to != null && !from.isBefore(to)
                || status != null && !java.util.Set.of("PENDING", "CONFIRMED", "CANCELLED", "REJECTED", "COMPLETED", "NO_SHOW").contains(status)) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT, "조회 조건을 확인하세요.");
        }
        StringBuilder where = new StringBuilder(" WHERE TRUE");
        var args = new java.util.ArrayList<>();
        if (owner != null) { where.append(" AND r.user_id=?"); args.add(owner); }
        if (status != null) { where.append(" AND r.status=?"); args.add(status); }
        if (resourceId != null) { where.append(" AND r.resource_id=?"); args.add(resourceId); }
        if (from != null) { where.append(" AND r.end_at>?"); args.add(local(from)); }
        if (to != null) { where.append(" AND r.start_at<?"); args.add(local(to)); }
        long count = jdbc.queryForObject("SELECT COUNT(*) FROM reservations r" + where, Long.class, args.toArray());
        args.add(size);
        args.add((long) page * size);
        return new Page(jdbc.query(DETAILS + where + " ORDER BY r.id DESC LIMIT ? OFFSET ?", this::map, args.toArray()),
                page, size, count, (count + size - 1) / size);
    }

    public Detail detail(long id, Long owner) {
        Detail detail = jdbc.query(DETAILS + " WHERE r.id=?", this::map, id).stream().findFirst()
                .orElseThrow(() -> new ApiException(ApiErrorCode.NOT_FOUND, "예약을 찾을 수 없습니다."));
        if (owner != null && detail.reservation().userId() != owner) {
            throw new ApiException(ApiErrorCode.ACCESS_DENIED, "본인 예약만 처리할 수 있습니다.");
        }
        return detail;
    }

    // 자원 잠금 이후 최신 예약 상태 확인
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Reservation change(long id, Long owner, Action action, String reason) {
        long resourceId = detail(id, owner).reservation().resourceId();
        Availability resource = jdbc.queryForObject("SELECT active,status,approval_required FROM resources WHERE id=? FOR UPDATE",
                (row, index) -> new Availability(row.getBoolean("active"), row.getString("status"),
                        row.getBoolean("approval_required")), resourceId);
        Detail item = detail(id, owner);
        Reservation r = item.reservation();
        LocalDateTime now = LocalDateTime.now(KST).withNano(0);
        LocalDateTime start = local(r.startAt());
        LocalDateTime end = local(r.endAt());
        boolean pending = r.status().equals("PENDING");
        boolean confirmed = r.status().equals("CONFIRMED");
        boolean started = !now.isBefore(start);
        boolean used = r.usageConfirmedAt() != null;

        if ((action == Action.REJECT || action == Action.CANCEL && owner == null)
                && (reason == null || reason.isBlank() || reason.getBytes(StandardCharsets.UTF_8).length > 65535)) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT, "처리 사유를 입력하세요.");
        }

        String status = switch (action) {
            case APPROVE -> {
                require(pending && now.isBefore(end));
                boolean restricted = jdbc.queryForObject("""
                        SELECT EXISTS(SELECT 1 FROM resource_restrictions
                            WHERE resource_id=? AND start_at<? AND (end_at IS NULL OR end_at>?))
                        """, Boolean.class, resourceId, end, started ? now : start);
                if (!resource.active() || !"AVAILABLE".equals(resource.status()) || restricted) {
                    throw new ApiException(ApiErrorCode.RESOURCE_UNAVAILABLE, "현재 승인할 수 없는 자원입니다.");
                }
                yield "CONFIRMED";
            }
            case REJECT -> { require(pending); yield "REJECTED"; }
            case CANCEL -> { require(owner == null ? confirmed && !used : (pending || confirmed) && !started); yield "CANCELLED"; }
            case CONFIRM_USE -> { require(confirmed && started && !used); yield "CONFIRMED"; }
            case COMPLETE -> { require(confirmed && used); yield "COMPLETED"; }
            case NO_SHOW -> {
                require(confirmed && !used && !now.isBefore(start.plusMinutes(item.resourceType().equals("ROOM") ? 10 : 30)));
                yield "NO_SHOW";
            }
        };

        jdbc.update("""
                UPDATE reservations SET status=?, status_reason=?, usage_confirmed_at=?, completed_at=? WHERE id=?
                """, status, action == Action.REJECT || action == Action.CANCEL && owner == null ? reason : null,
                action == Action.CONFIRM_USE ? now : used ? local(r.usageConfirmedAt()) : null,
                action == Action.COMPLETE ? now : null, id);
        return detail(id, owner).reservation();
    }

    private void require(boolean condition) {
        if (!condition) {
            throw new ApiException(ApiErrorCode.INVALID_TRANSITION, "현재 예약 상태와 시간에서는 이 작업을 처리할 수 없습니다.");
        }
    }

    private Detail map(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        var reservation = new Reservation(row.getLong("id"), row.getLong("user_id"), row.getLong("resource_id"),
                time(row, "start_at"), time(row, "end_at"), row.getString("purpose"), row.getString("status"),
                row.getString("status_reason"), row.getObject("restriction_id", Long.class),
                time(row, "usage_confirmed_at"), time(row, "completed_at"), time(row, "created_at"));
        return new Detail(reservation, row.getString("resource_name"), row.getString("resource_type"), row.getString("member_name"));
    }

    private OffsetDateTime time(java.sql.ResultSet row, String column) throws java.sql.SQLException {
        LocalDateTime value = row.getObject(column, LocalDateTime.class);
        return value == null ? null : offset(value);
    }
    private LocalDateTime local(OffsetDateTime value) {
        LocalDateTime local = value.atZoneSameInstant(KST).toLocalDateTime().withNano(0);
        if (local.getYear() < 1000 || local.getYear() > 9999) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT, "예약 날짜 범위를 확인하세요.");
        }
        return local;
    }

    private OffsetDateTime offset(LocalDateTime value) {
        return value.atZone(KST).toOffsetDateTime();
    }
}
