package director.app.web;

import director.app.ApiException;
import director.app.world.*;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.InetAddress;
import java.util.*;
import java.util.regex.*;

public final class WebConfig {
    private WebConfig() {}

    /**
     * At the computer the game runs on there is no login. Friends on the same network prove who they are with the key they got when they joined,
     * and reach only the career they belong to. Other websites cannot post to the game from anyone's browser.
     */
    @Component
    static class Doorkeeper extends OncePerRequestFilter {
        private static final Pattern CAREER = Pattern.compile("/api/careers/(\\d+)(/.*)?"), SEASON = Pattern.compile("/api/seasons/(\\d+)/.*"), MATCH = Pattern.compile("/api/matches/(\\d+)(/.*)?");
        private final JdbcTemplate db;
        private final ArrayDeque<Long> attempts = new ArrayDeque<>();

        private final Seen seen;

        Doorkeeper(JdbcTemplate db, Seen seen) { this.db = db; this.seen = seen; }

        /** The career a request reads from, if it is one. */
        private Long career(String path, HttpServletRequest q) {
            Matcher m = CAREER.matcher(path);
            if (m.matches()) return Long.parseLong(m.group(1));
            String asked = q.getParameter("careerId"), season = q.getParameter("seasonId");
            if (asked != null && asked.matches("\\d{1,18}")) return Long.parseLong(asked);
            m = SEASON.matcher(path);
            if (m.matches()) season = m.group(1);
            if (season != null && season.matches("\\d{1,18}")) return db.queryForList("select career_id from competition_season where id = ?", Long.class, Long.parseLong(season)).stream().findFirst().orElse(null);
            m = MATCH.matcher(path);
            return m.matches() ? db.queryForList("select s.career_id from fixture f join competition_season s on s.id = f.season_id where f.id = ?", Long.class, Long.parseLong(m.group(1))).stream().findFirst().orElse(null) : null;
        }

        private static boolean here(HttpServletRequest q) throws IOException {
            return InetAddress.getByName(q.getRemoteAddr()).isLoopbackAddress() && Set.of("localhost", "127.0.0.1").contains(q.getServerName());
        }

        /** Few wrong codes a minute, so nobody can try them all. */
        private synchronized boolean tooMany() {
            long now = System.currentTimeMillis();
            while (!attempts.isEmpty() && attempts.peekFirst() < now - 60_000) attempts.pollFirst();
            attempts.addLast(now);
            return attempts.size() > 12;
        }

        @Override protected void doFilterInternal(HttpServletRequest q, HttpServletResponse s, FilterChain chain) throws ServletException, IOException {
            String path = q.getRequestURI(), origin = q.getHeader("Origin");
            boolean read = q.getMethod().equals("GET") || q.getMethod().equals("HEAD"), here = here(q);
            if (origin != null && !read && !origin.equals("http://" + q.getHeader("Host")) && !(here && origin.matches("https?://(localhost|127\\.0\\.0\\.1)(:\\d+)?"))) { s.sendError(403, "Requests from other sites are not allowed"); return; }
            String key = q.getCookies() == null ? null : Arrays.stream(q.getCookies()).filter(c -> c.getName().equals(FriendsController.COOKIE)).map(Cookie::getValue).findFirst().orElse(null);
            record Pass(long seat, long career) {}
            Pass pass = key == null ? null : db.query("select id, career_id from seat where key_hash = ?", (rs, i) -> new Pass(rs.getLong(1), rs.getLong(2)), CareerService.hash(key)).stream().findFirst().orElse(null);
            // Both need the code, so both count as attempts to guess it.
            boolean joining = path.equals("/api/friends/join") && q.getMethod().equals("POST") || path.equals("/api/friends/clubs") && q.getMethod().equals("GET");
            if (joining && !here && tooMany()) { s.sendError(429, "Too many attempts. Wait a minute"); return; }
            if (!here && path.startsWith("/api/") && !joining && !(read && Set.of("/api/meta", "/api/clubs", "/api/media", "/api/media/credits").contains(path)) && (pass == null || !allowed(path, read, q, pass.career))) { s.sendError(pass == null ? 401 : 403, "Join the career first"); return; }
            if (!here && !read && !path.startsWith("/api/")) { s.sendError(403, "Not available"); return; }
            Matcher m = CAREER.matcher(path);
            // On the host's computer the key only counts for the career it belongs to.
            boolean use = pass != null && (!here || m.matches() && Long.parseLong(m.group(1)) == pass.career);
            Seats.asking(use ? pass.seat : null);
            // Friends and the date of the career are the same for everybody; what happened on later days is not shown.
            try { if (read && path.startsWith("/api/")) seen.through(career(path, q), () -> chain.doFilter(q, s)); else chain.doFilter(q, s); } finally { Seats.asking(null); }
        }

        private boolean allowed(String path, boolean read, HttpServletRequest q, long career) {
            Matcher m = CAREER.matcher(path);
            // Only the host deletes a career.
            if (m.matches()) return Long.parseLong(m.group(1)) == career && !(m.group(2) == null && !read);
            if (!read) return false;
            if (path.equals("/api/careers")) return true;
            m = SEASON.matcher(path);
            if (m.matches()) return db.queryForObject("select count(*) from competition_season where id = ? and career_id = ?", Integer.class, Long.parseLong(m.group(1)), career) > 0;
            m = MATCH.matcher(path);
            if (m.matches()) return db.queryForObject("select count(*) from fixture f join competition_season s on s.id = f.season_id where f.id = ? and s.career_id = ?", Integer.class, Long.parseLong(m.group(1)), career) > 0;
            String asked = q.getParameter("careerId"), season = q.getParameter("seasonId");
            if (path.startsWith("/api/clubs/") && season != null) return season.matches("\\d{1,18}") && db.queryForObject("select count(*) from competition_season where id = ? and career_id = ?", Integer.class, Long.parseLong(season), career) > 0;
            return (path.startsWith("/api/competitions") || path.startsWith("/api/clubs/")) && String.valueOf(career).equals(asked);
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
