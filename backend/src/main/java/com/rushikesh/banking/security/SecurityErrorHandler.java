package com.rushikesh.banking.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rushikesh.banking.api.dto.ErrorResponse;
import com.rushikesh.banking.logging.LogContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class SecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    private static final Logger log = LoggerFactory.getLogger(SecurityErrorHandler.class);

    private final ObjectMapper objectMapper;

    public SecurityErrorHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException exception) throws IOException {
        try (LogContext ignored = LogContext.empty().authz()) {
            log.warn("Unauthenticated request to {}", request.getRequestURI());
        }
        write(response, 401, new ErrorResponse("UNAUTHENTICATED", null));
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException exception) throws IOException {
        try (LogContext ignored = LogContext.empty().authz()) {
            log.warn("Access denied to {}", request.getRequestURI());
        }
        write(response, 403, new ErrorResponse("FORBIDDEN", "Not allowed to access this resource"));
    }

    private void write(HttpServletResponse response, int status, ErrorResponse body) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
