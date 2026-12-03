package com.ec.app.microservices.common;

import com.ec.app.microservices.config.Response;
import com.ec.app.microservices.entry.SourceUnavailableException;
import com.ec.app.microservices.entry.UnexpectedContentException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Central error handling: every error is answered with the {@link Response} envelope
 * ({@code data = null}, {@code message}, {@code code}). Stack traces and exception messages of
 * domain or unexpected exceptions are never sent to the client.
 * <p>
 * Extends {@link ResponseEntityExceptionHandler} so Spring MVC errors (404, 405, 415, 400,
 * {@code ResponseStatusException}, ...) keep their own status and use the same envelope.
 *
 * @author arobayo
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(SourceUnavailableException.class)
    public ResponseEntity<Response<Void>> handleSourceUnavailable(SourceUnavailableException ex) {
        return envelope(HttpStatus.BAD_GATEWAY, "Source unavailable");
    }

    @ExceptionHandler(UnexpectedContentException.class)
    public ResponseEntity<Response<Void>> handleUnexpectedContent(UnexpectedContentException ex) {
        return envelope(HttpStatus.BAD_GATEWAY, "Source returned unexpected content");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Response<Void>> handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        return envelope(HttpStatus.INTERNAL_SERVER_ERROR, "Generic error");
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                              HttpStatusCode statusCode, WebRequest request) {
        String message = null;
        if (body instanceof ProblemDetail problemDetail) {
            message = problemDetail.getDetail();
        }
        if (message == null) {
            HttpStatus status = HttpStatus.resolve(statusCode.value());
            message = status != null ? status.getReasonPhrase() : "Error";
        }
        return ResponseEntity.status(statusCode).headers(headers).body(build(statusCode.value(), message));
    }

    private static ResponseEntity<Response<Void>> envelope(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(build(status.value(), message));
    }

    private static Response<Void> build(int code, String message) {
        return Response.<Void>builder().data(null).message(message).code(code).build();
    }
}
