package com.example.booking.common.error;

import org.springframework.http.ResponseEntity;

public enum ApiErrorCode {
    INVALID_INPUT(400, "입력값을 확인하세요."),
    UNAUTHENTICATED(401, "로그인이 필요합니다."),
    ACCESS_DENIED(403, "접근 권한 또는 요청 인증 정보를 확인하세요."),
    NOT_FOUND(404, "요청한 대상을 찾을 수 없습니다."),
    DUPLICATE_USERNAME(409, "이미 사용 중인 아이디입니다."),
    DUPLICATE_MANAGEMENT_NUMBER(409, "이미 사용 중인 장비 관리 번호입니다."),
    RESERVATION_OVERLAP(409, "이 시간에 이미 예약된 자원입니다."),
    RESOURCE_UNAVAILABLE(409, "현재 예약할 수 없는 자원입니다."),
    INVALID_TRANSITION(409, "현재 상태에서는 요청을 처리할 수 없습니다.");

    private final int status;
    private final String message;

    ApiErrorCode(int status, String message) {
        this.status = status;
        this.message = message;
    }

    ErrorBody body() {
        return new ErrorBody(status, name(), message);
    }

    public ResponseEntity<ErrorBody> response() {
        return ResponseEntity.status(status).body(body());
    }

    public ResponseEntity<ErrorBody> response(String detail) {
        return ResponseEntity.status(status).body(new ErrorBody(status, name(), detail));
    }

    public record ErrorBody(int status, String code, String message) {}
}
