package com.example.booking.controller;

import com.example.booking.repository.UserRepository;
import com.example.booking.service.ResourceService;
import com.example.booking.service.ResourceService.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.*;

@RestController
public class ResourceController {
    private final ResourceService resources;
    private final UserRepository users;

    public ResourceController(ResourceService resources, UserRepository users) {
        this.resources = resources;
        this.users = users;
    }

    // 활성 자원 목록 조회
    @GetMapping("/resources")
    public Page list(@RequestParam(required = false) Type type, @RequestParam(required = false) Status status,
                     @RequestParam(required = false) Integer minCapacity, @RequestParam(required = false) String keyword,
                     @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return resources.list(type, status, minCapacity, keyword, page, size);
    }

    // 자원 상세 조회
    @GetMapping("/resources/{id}")
    public Resource get(@PathVariable long id) {
        return resources.get(id);
    }

    // 날짜별 예약 가능 시간 조회
    @GetMapping("/resources/{id}/availability")
    public java.util.List<TimeSlot> availableTimes(@PathVariable long id,
            @RequestParam(required = false) java.time.LocalDate date) {
        return resources.availableTimes(id, date);
    }

    // 자원 등록
    @PostMapping("/admin/resources")
    @ResponseStatus(HttpStatus.CREATED)
    public Resource create(@Valid @RequestBody Input input) {
        return resources.create(input);
    }

    // 자원 정보 수정
    @PatchMapping("/admin/resources/{id}")
    public Resource edit(@PathVariable long id, @RequestBody ObjectNode patch) {
        return resources.edit(id, patch);
    }

    // 자원 상태 변경
    @PatchMapping("/admin/resources/{id}/status")
    public Resource status(@PathVariable long id, @Valid @RequestBody StatusChange change, Principal principal) {
        long adminId = users.findByUsername(principal.getName()).orElseThrow(
                () -> new BadCredentialsException("회원 정보를 찾을 수 없습니다.")).getId();
        return resources.changeStatus(id, change, adminId);
    }

    // 자원 비활성화
    @DeleteMapping("/admin/resources/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable long id) {
        resources.deactivate(id);
    }
}
