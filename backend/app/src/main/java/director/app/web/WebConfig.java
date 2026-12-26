package director.app.web;

import director.app.ApiException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

public final class WebConfig {
    private WebConfig() {}

    /** The API has no login because it only listens on this computer; this stops other websites from posting to it. */
    @Component
    static class LocalOnly extends OncePerRequestFilter {
        @Override protected void doFilterInternal(HttpServletRequest q, HttpServletResponse s, FilterChain chain) throws ServletException, IOException {
            String origin = q.getHeader("Origin");
            if (origin != null && !q.getMethod().equals("GET") && !origin.matches("https?://(localhost|127\\.0\\.0\\.1)(:\\d+)?")) { s.sendError(403, "Requests from other sites are not allowed"); return; }
            chain.doFilter(q, s);
        }
    }

    @RestControllerAdvice
    static class Errors {
        private static final Logger log = LoggerFactory.getLogger(Errors.class);

        @ExceptionHandler ProblemDetail api(ApiException e) { return ProblemDetail.forStatusAndDetail(e.status, e.getMessage()); }

        @ExceptionHandler ProblemDetail invalid(MethodArgumentNotValidException e) {
            var f = e.getBindingResult().getFieldErrors().stream().findFirst();
            return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, f.map(x -> x.getField() + " " + x.getDefaultMessage()).orElse("Some details are missing"));
        }

        @ExceptionHandler ProblemDetail unreadable(HttpMessageNotReadableException e) { return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "The request could not be understood"); }

        @ExceptionHandler ProblemDetail argument(IllegalArgumentException e) { return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage()); }

        @ExceptionHandler ProblemDetail state(IllegalStateException e) {
            log.error("Operation failed", e);
            return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
        }
    }
}
