package com.example.booking_service.idempotency;

import com.example.booking_service.dto.ErrorResponse;
import com.example.booking_service.exception.IdempotencyConflictException;
import com.example.booking_service.exception.IdempotencyWaitTimeoutException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;

@Component
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    private static final int MAX_KEY_LENGTH = 128;
    private static final int SERVER_ERROR_THRESHOLD = 500;
    private static final List<String> EXCLUDED_PREFIXES = List.of("/actuator", "/swagger-ui", "/v3/api-docs");

    private final IdempotencyService idempotencyService;
    private final RequestHashCalculator hashCalculator;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public IdempotencyFilter(
            IdempotencyService idempotencyService,
            RequestHashCalculator hashCalculator,
            JsonMapper jsonMapper,
            Clock clock
    ) {
        this.idempotencyService = idempotencyService;
        this.hashCalculator = hashCalculator;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        return EXCLUDED_PREFIXES.stream().anyMatch(path::startsWith);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String idempotencyKey = request.getHeader(IDEMPOTENCY_KEY_HEADER);
        if (!isValidKey(idempotencyKey)) {
            writeError(response, HttpStatus.BAD_REQUEST, "Header 'Idempotency-Key' is required (1..128 characters)");
            return;
        }
        CachedBodyHttpServletRequest cachedRequest = new CachedBodyHttpServletRequest(request);
        String requestHash = hashCalculator.calculate(
                cachedRequest.getMethod(),
                cachedRequest.getRequestURI(),
                cachedRequest.getCachedBody()
        );
        IdempotencyContext context = new IdempotencyContext(idempotencyKey.trim(), requestHash);
        HttpExchange exchange = new HttpExchange(cachedRequest, response, filterChain);
        handleIdempotentRequest(context, exchange);
    }

    private boolean isValidKey(String key) {
        return key != null && !key.isBlank() && key.trim().length() <= MAX_KEY_LENGTH;
    }

    private void handleIdempotentRequest(IdempotencyContext context, HttpExchange exchange)
            throws ServletException, IOException {
        IdempotencyOutcome outcome;
        try {
            outcome = idempotencyService.acquireOrWait(context.key(), context.requestHash());
        } catch (IdempotencyConflictException exception) {
            writeError(exchange.response(), HttpStatus.CONFLICT, exception.getMessage());
            return;
        } catch (IdempotencyWaitTimeoutException exception) {
            writeError(exchange.response(), HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
            return;
        }

        if (!outcome.acquired()) {
            writeReplayedResponse(exchange.response(), outcome);
            return;
        }
        executeAndRecord(context.key(), exchange);
    }

    private void executeAndRecord(String key, HttpExchange exchange) throws ServletException, IOException {
        ContentCachingResponseWrapper wrappedResponse = new ContentCachingResponseWrapper(exchange.response());
        try {
            exchange.filterChain().doFilter(exchange.request(), wrappedResponse);
            finalizeResponse(key, wrappedResponse);
            wrappedResponse.copyBodyToResponse();
        } catch (Exception exception) {
            idempotencyService.release(key);
            throw exception;
        }
    }

    private void finalizeResponse(String key, ContentCachingResponseWrapper wrappedResponse) {
        int status = wrappedResponse.getStatus();
        if (status >= SERVER_ERROR_THRESHOLD) {
            idempotencyService.release(key);
            return;
        }
        String responseBody = new String(wrappedResponse.getContentAsByteArray(), StandardCharsets.UTF_8);
        idempotencyService.complete(key, status, responseBody);
    }

    private void writeReplayedResponse(HttpServletResponse response, IdempotencyOutcome outcome) throws IOException {
        response.setStatus(outcome.responseStatus());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        if (outcome.responseBody() != null && !outcome.responseBody().isEmpty()) {
            response.getWriter().write(outcome.responseBody());
        }
    }

    private void writeError(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        ErrorResponse body = new ErrorResponse(status.value(), status.getReasonPhrase(), message, clock.instant());
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(jsonMapper.writeValueAsString(body));
    }

    private record IdempotencyContext(String key, String requestHash) {
    }

    private record HttpExchange(
            CachedBodyHttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) {
    }
}
