package director.app.web;

import director.app.Sql;

import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.*;
import java.time.Duration;
import java.util.*;

/** Pictures from data/media and the credits their licences require. */
@RestController
public class MediaController {
    private final Sql sql;

    public MediaController(Sql sql) { this.sql = sql; }

    /** Which players and clubs have a picture that has really been downloaded. */
    @GetMapping("/api/media")
    public Map<String, Object> media() {
        Map<Object, String> players = new HashMap<>(), badges = new HashMap<>(), stadiums = new HashMap<>();
        for (var r : sql.rows("select m.kind, m.file, coalesce(p.id, c.id) id from media m left join player p on m.kind = 'PLAYER' and p.external_id = m.owner left join club c on m.kind <> 'PLAYER' and c.external_id = m.owner"))
            if (r.get("id") != null && Files.exists(Files.dir.resolve((String) r.get("file")))) (r.get("kind").equals("PLAYER") ? players : r.get("kind").equals("BADGE") ? badges : stadiums).put(r.get("id"), "/media/" + r.get("file"));
        Map<Long, String> clubs = new HashMap<>();
        for (var r : sql.rows("select id, name from club")) clubs.put((Long) r.get("id"), (String) r.get("name"));
        badges.putAll(Logos.find(Files.dir, clubs));
        return Map.of("players", players, "badges", badges, "stadiums", stadiums);
    }

    @GetMapping("/api/media/credits")
    public List<Map<String, Object>> credits() {
        return sql.rows("select m.kind, coalesce(p.name, c.name) subject, m.author, m.licence, m.licence_url, m.page from media m left join player p on m.kind = 'PLAYER' and p.external_id = m.owner left join club c on m.kind <> 'PLAYER' and c.external_id = m.owner where coalesce(p.name, c.name) is not null order by m.kind, subject");
    }

    @Configuration
    static class Files implements WebMvcConfigurer {
        static Path dir = Path.of("data", "media").toAbsolutePath();

        Files(@Value("${MEDIA_DIR:}") String configured) {
            if (!configured.isBlank()) dir = Path.of(configured).toAbsolutePath();
            else for (Path p = Path.of("").toAbsolutePath(); p != null; p = p.getParent()) if (java.nio.file.Files.isDirectory(p.resolve("data/media"))) { dir = p.resolve("data/media"); break; }
            LoggerFactory.getLogger(MediaController.class).info("Pictures are read from {}", dir);
        }

        static boolean exists(Path p) { return java.nio.file.Files.isRegularFile(p); }

        @Override public void addResourceHandlers(ResourceHandlerRegistry r) { r.addResourceHandler("/media/**").addResourceLocations(dir.toUri().toString()).setCacheControl(CacheControl.maxAge(Duration.ofDays(30))); }
    }
}
