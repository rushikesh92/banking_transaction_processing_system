package com.rushikesh.banking.api;

import com.rushikesh.banking.api.dto.ErrorResponse;
import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.exception.BankingException;
import com.rushikesh.banking.exception.ForbiddenException;
import com.rushikesh.banking.logging.LogContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BankingException.class)
    ResponseEntity<ErrorResponse> handleBanking(BankingException e) {
        ReasonCode code = e.getReasonCode();
        try (LogContext ignored = LogContext.empty().reason(code)) {
            log.warn("Request refused: {}", e.getMessage());
        }
        return ResponseEntity.status(code.httpStatus()).body(new ErrorResponse(code.name(), e.getMessage()));
    }

    @ExceptionHandler(ForbiddenException.class)
    ResponseEntity<ErrorResponse> handleForbidden(ForbiddenException e) {
        return ResponseEntity.status(403).body(new ErrorResponse("FORBIDDEN", e.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> handleUnreadableBody(HttpMessageNotReadableException e) {
        return invalidRequest("Malformed request body");
    }

    @ExceptionHandler(ServletRequestBindingException.class)
    ResponseEntity<ErrorResponse> handleBinding(ServletRequestBindingException e) {
        return invalidRequest(e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return invalidRequest(message);
    }

    @ExceptionHandler(TimeoutException.class)
    ResponseEntity<ErrorResponse> handleTimeout(TimeoutException e) {
        ReasonCode code = ReasonCode.TIMEOUT;
        try (LogContext ignored = LogContext.empty().reason(code)) {
            log.warn("Request timed out waiting for the transaction outcome");
        }
        return ResponseEntity.status(code.httpStatus()).body(new ErrorResponse(code.name(),
                "No outcome yet; repeat the request with the same transaction ID"));
    }

    @ExceptionHandler(RejectedExecutionException.class)
    ResponseEntity<ErrorResponse> handleRejectedExecution(RejectedExecutionException e) {
        log.warn("Transaction processor is not accepting work");
        return ResponseEntity.status(503).body(new ErrorResponse("UNAVAILABLE", "Service is shutting down"));
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ErrorResponse> handleDataAccess(DataAccessException e) {
        try (LogContext ignored = LogContext.empty().reason(ReasonCode.DB_ERROR)
                .put(LogContext.EXCEPTION, e.getClass().getSimpleName())) {
            log.error("Database error outside a transaction");
        }
        return ResponseEntity.status(ReasonCode.DB_ERROR.httpStatus())
                .body(new ErrorResponse(ReasonCode.DB_ERROR.name(), "Technical error"));
    }

    private ResponseEntity<ErrorResponse> invalidRequest(String message) {
        try (LogContext ignored = LogContext.empty().reason(ReasonCode.INVALID_REQUEST)) {
            log.warn("Request refused: {}", message);
        }
        return ResponseEntity.status(ReasonCode.INVALID_REQUEST.httpStatus())
                .body(new ErrorResponse(ReasonCode.INVALID_REQUEST.name(), message));
    }
}
