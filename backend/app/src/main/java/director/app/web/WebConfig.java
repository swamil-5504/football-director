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
     * and reach only the career they belong to. Phones make up their own key, send it with every request, and may also begin careers of their own.
     * Other websites cannot post to the game from anyone's browser.
     */
    @Component
    static class Doorkeeper extends OncePerRequestFilter {
        private static final Pattern CAREER = Pattern.compile("/api/careers/(\\d+)(/.*)?"), SEASON = Pattern.compile("/api/seasons/(\\d+)/.*"), MATCH = Pattern.compile("/api/matches/(\\d+)(/.*)?");
        /** Where the screens inside the Android and the iOS app come from. */
        private static final Set<String> APPS = Set.of("https://localhost", "capacitor://localhost");
        private static final Pattern KEY = Pattern.compile("[0-9a-f]{64}");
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
            boolean read = q.getMethod().equals("GET") || q.getMethod().equals("HEAD"), here = here(q), app = origin != null && APPS.contains(origin);
            if (app) {
                s.setHeader("Access-Control-Allow-Origin", origin);
                s.setHeader("Vary", "Origin");
                if (q.getMethod().equals("OPTIONS")) {
                    s.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE");
                    s.setHeader("Access-Control-Allow-Headers", "Content-Type, X-Device-Key, X-Official-Decision");
                    s.setHeader("Access-Control-Max-Age", "3600");
                    s.setStatus(204);
                    return;
                }
            }
            if (origin != null && !read && !app && !origin.equals("http://" + q.getHeader("Host")) && !origin.equals("https://" + q.getHeader("Host")) && !(here && origin.matches("https?://(localhost|127\\.0\\.0\\.1)(:\\d+)?"))) { s.sendError(403, "Requests from other sites are not allowed"); return; }
            String key = q.getCookies() == null ? null : Arrays.stream(q.getCookies()).filter(c -> c.getName().equals(FriendsController.COOKIE)).map(Cookie::getValue).findFirst().orElse(null);
            String phone = q.getHeader("X-Device-Key"), device = !here && phone != null && KEY.matcher(phone).matches() ? phone : null;
            Matcher m = CAREER.matcher(path);
            boolean career = m.matches();
            List<Pass> passes = key == null && device == null || !path.startsWith("/api/") ? List.of()
                    : db.query("select e.id, e.career_id, e.host from seat e where (e.key_hash = ? or " + Seats.SEALED + ") and (?::bigint is null or e.career_id = ?) order by e.id", (rs, i) -> new Pass(rs.getLong(1), rs.getLong(2), rs.getBoolean(3)),
                    key == null ? null : CareerService.hash(key), device, career ? number(m.group(1)) : null, career ? number(m.group(1)) : null);
            // Both need the code, so both count as attempts to guess it.
            boolean joining = path.equals("/api/friends/join") && q.getMethod().equals("POST") || path.equals("/api/friends/clubs") && q.getMethod().equals("GET");
            if (joining && !here && tooMany()) { s.sendError(429, "Too many attempts. Wait a minute"); return; }
            Pass pass = here && career && !passes.isEmpty() ? passes.getFirst() : null;
            if (!here && path.startsWith("/api/") && !joining && !(read && Set.of("/api/meta", "/api/clubs", "/api/media", "/api/media/credits").contains(path))) {
                for (Pass p : passes) if (allowed(path, q.getMethod(), read, q, p)) { pass = p; break; }
                // The list of a phone's own careers, which can be empty, and a new one.
                boolean own = device != null && path.equals("/api/careers") && (read || q.getMethod().equals("POST"));
                if (pass == null && !own) {
                    // Someone we know who asks for another career is told so; everybody else has to join first.
                    boolean known = !passes.isEmpty() || career && (device != null || key != null && db.queryForObject("select count(*) from seat where key_hash = ?", Integer.class, CareerService.hash(key)) > 0);
                    s.sendError(known ? 403 : 401, "Join the career first");
                    return;
                }
            }
            if (!here && !read && !path.startsWith("/api/")) { s.sendError(403, "Not available"); return; }
            // On the host's computer the key only counts for the career it belongs to.
            Seats.asking(pass == null ? null : pass.seat);
            Seats.device(device);
            // Friends and the date of the career are the same for everybody; what happened on later days is not shown.
            try { if (read && path.startsWith("/api/")) seen.through(career(path, q), () -> chain.doFilter(q, s)); else chain.doFilter(q, s); } finally { Seats.asking(null); Seats.device(null); }
        }

        private record Pass(long seat, long career, boolean host) {}

        /** Numbers too long to be a career match none. */
        private static long number(String digits) { return digits.length() > 18 ? -1 : Long.parseLong(digits); }

        private boolean allowed(String path, String method, boolean read, HttpServletRequest q, Pass pass) {
            long career = pass.career;
            Matcher m = CAREER.matcher(path);
            // Only the host deletes a career.
            if (m.matches()) return number(m.group(1)) == career && (m.group(2) != null || read || pass.host && method.equals("DELETE"));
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
