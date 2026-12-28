package com.example.booking.controller;

import com.example.booking.repository.UserRepository;
import com.example.booking.service.ReservationService;
import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.*;

@RestController

public class ReservationController {
    private final ReservationService reservations;
    private final UserRepository users;

    public ReservationController(ReservationService reservations, UserRepository users) {
        this.reservations = reservations;
        this.users = users;
    }

    // 예약 신청
    @PostMapping("/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationService.Reservation create(@Valid @RequestBody ReservationService.Request request,
                                                  Principal principal) {
        long userId = users.findByUsername(principal.getName())
                .orElseThrow(() -> new BadCredentialsException("회원 정보를 찾을 수 없습니다.")).getId();
        return reservations.create(userId, request);
    }

    // 본인 및 관리자 예약 목록 조회
    @GetMapping({"/reservations", "/admin/reservations"})
    public ReservationService.Page list(@RequestParam(required = false) String status,
            @RequestParam(required = false) Long resourceId, @RequestParam(required = false) java.time.OffsetDateTime from,
            @RequestParam(required = false) java.time.OffsetDateTime to, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, Principal principal, jakarta.servlet.http.HttpServletRequest request) {
        Long owner = request.getServletPath().startsWith("/admin/") ? null : userId(principal);
        return reservations.list(owner, status, resourceId, from, to, page, size);
    }

    // 예약 상세 조회
    @GetMapping("/reservations/{id}")
    public ReservationService.Detail detail(@PathVariable long id, Principal principal,
                                             jakarta.servlet.http.HttpServletRequest request) {
        return reservations.detail(id, request.isUserInRole("ADMIN") ? null : userId(principal));
    }

    // 본인 예약 취소
    @PostMapping("/reservations/{id}/cancel")
    public ReservationService.Reservation cancel(@PathVariable long id, Principal principal) {
        return reservations.change(id, userId(principal), ReservationService.Action.CANCEL, null);
    }

    public record Reason(@jakarta.validation.constraints.NotBlank(message = "처리 사유를 입력하세요.") String reason) {}

    // 관리자 예약 승인
    @PostMapping("/admin/reservations/{id}/approve")
    public ReservationService.Reservation approve(@PathVariable long id) {
        return reservations.change(id, null, ReservationService.Action.APPROVE, null);
    }

    // 실제 이용 확인
    @PostMapping("/admin/reservations/{id}/confirm-use")
    public ReservationService.Reservation confirmUse(@PathVariable long id) {
        return reservations.change(id, null, ReservationService.Action.CONFIRM_USE, null);
    }

    // 이용 완료 및 반납 처리
    @PostMapping("/admin/reservations/{id}/complete")
    public ReservationService.Reservation complete(@PathVariable long id) {
        return reservations.change(id, null, ReservationService.Action.COMPLETE, null);
    }

    // 노쇼 처리
    @PostMapping("/admin/reservations/{id}/no-show")
    public ReservationService.Reservation noShow(@PathVariable long id) {
        return reservations.change(id, null, ReservationService.Action.NO_SHOW, null);
    }

    // 예약 반려
    @PostMapping("/admin/reservations/{id}/reject")
    public ReservationService.Reservation reject(@PathVariable long id, @Valid @RequestBody Reason input) {
        return reservations.change(id, null, ReservationService.Action.REJECT, input.reason());
    }

    // 관리자 예외 취소
    @PostMapping("/admin/reservations/{id}/cancel")
    public ReservationService.Reservation adminCancel(@PathVariable long id, @Valid @RequestBody Reason input) {
        return reservations.change(id, null, ReservationService.Action.CANCEL, input.reason());
    }


    private long userId(Principal principal) {
        return users.findByUsername(principal.getName())
                .orElseThrow(() -> new BadCredentialsException("회원 정보를 찾을 수 없습니다.")).getId();
    }
}
