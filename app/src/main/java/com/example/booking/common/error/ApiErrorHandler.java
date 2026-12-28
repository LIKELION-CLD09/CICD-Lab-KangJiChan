package com.example.booking.common.error;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiErrorHandler {
    public static void writeSecurityError(ObjectMapper mapper, HttpServletRequest request,
                                          HttpServletResponse response, ApiErrorCode code) throws IOException {
        ApiErrorCode.ErrorBody body = code.body();
        String accept = request.getHeader("Accept");
        if ("GET".equals(request.getMethod()) && accept != null && accept.contains("text/html")) {
            response.sendRedirect("/error/" + body.status());
            return;
        }
        response.setStatus(body.status());
        response.setContentType("application/json;charset=UTF-8");
        mapper.writeValue(response.getOutputStream(), body);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ApiErrorCode.ErrorBody> loginFailed() {
        return ApiErrorCode.UNAUTHENTICATED.response("로그인에 실패했습니다.");
    }

    public record InputError(int status, String code, String message, String field) {}

    // 잘못된 입력 항목 안내
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<InputError> invalidField(MethodArgumentNotValidException error) {
        var field = error.getBindingResult().getFieldError();
        var base = ApiErrorCode.INVALID_INPUT.body();
        return ResponseEntity.badRequest().body(new InputError(base.status(), base.code(),
                field == null ? base.message() : field.getDefaultMessage(),
                field == null ? null : field.getField()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiErrorCode.ErrorBody> invalidInput() {
        return ApiErrorCode.INVALID_INPUT.response();
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiErrorCode.ErrorBody> apiFailure(ApiException error) {
        return error.code().response(error.getMessage());
    }
}
