package com.example.booking.controller;

import com.example.booking.common.error.ApiErrorCode;
import com.example.booking.domain.BookingUser;
import com.example.booking.repository.UserRepository;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.security.authentication.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
public class AuthController {
    private final UserRepository users;
    private final BCryptPasswordEncoder passwords;
    private final AuthenticationManager authentication;
    private final HttpSessionSecurityContextRepository sessions;

    public AuthController(UserRepository users, BCryptPasswordEncoder passwords,
                          AuthenticationManager authentication, HttpSessionSecurityContextRepository sessions) {
        this.users = users;
        this.passwords = passwords;
        this.authentication = authentication;
        this.sessions = sessions;
    }

    public record Signup(@NotBlank(message = "아이디를 입력하세요.") @Size(max = 50, message = "아이디는 50자까지 입력하세요.") String username, @NotBlank(message = "이름을 입력하세요.") @Size(max = 50, message = "이름은 50자까지 입력하세요.") String name,
                         @NotBlank(message = "비밀번호를 입력하세요.") String password) {}
    public record Login(@NotBlank(message = "아이디를 입력하세요.") String username, @NotBlank(message = "비밀번호를 입력하세요.") String password) {}
    public record Member(Long id, String username, String name, String role) {
        static Member from(BookingUser user) {
            return new Member(user.getId(), user.getUsername(), user.getName(), user.getRole());
        }
    }

    // 직원 회원가입
    @PostMapping(value = "/signup", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> signup(@Valid @RequestBody Signup input) {
        if (input.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            return ApiErrorCode.INVALID_INPUT.response("비밀번호는 72바이트까지 입력하세요.");
        }
        var user = new BookingUser(input.username(), input.name(), passwords.encode(input.password()));
        try {
            return ResponseEntity.status(201).body(Member.from(users.saveAndFlush(user)));
        } catch (DataIntegrityViolationException ex) {
            if (users.findByUsername(input.username()).isEmpty()) {
                throw ex;
            }
            return ApiErrorCode.DUPLICATE_USERNAME.response();
        }
    }

    // 세션 로그인
    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Member login(@Valid @RequestBody Login input, HttpServletRequest request, HttpServletResponse response) {
        if (input.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadCredentialsException("로그인에 실패했습니다.");
        }
        var result = authentication.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(input.username(), input.password()));
        var member = users.findByUsername(result.getName()).orElseThrow();
        if (request.getSession(false) != null) {
            request.getSession().invalidate();
        }
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(result);
        SecurityContextHolder.setContext(context);
        sessions.saveContext(context, request, response);
        return Member.from(member);
    }

    // 로그인한 회원 조회
    @GetMapping("/me")
    public Member me(java.security.Principal principal) {
        return users.findByUsername(principal.getName()).map(Member::from)
                .orElseThrow(() -> new BadCredentialsException("회원 정보를 찾을 수 없습니다."));
    }

    // 세션 요청 보호 토큰 조회
    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }

    // 로그아웃
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        new SecurityContextLogoutHandler().logout(request, response,
                SecurityContextHolder.getContext().getAuthentication());
    }
}
