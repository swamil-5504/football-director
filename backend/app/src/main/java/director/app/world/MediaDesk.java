package director.app.world;

import director.app.model.Career;
import director.world.media.Press.Topic;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

/** Decides which journalist writes a story. Every story names the event behind it and appears once. */
@Service
public class MediaDesk {
    private final JdbcTemplate db;

    public MediaDesk(JdbcTemplate db) { this.db = db; }

    private static final Map<String, Topic> TOPICS = Map.of("PREVIEW", Topic.MATCH, "REPORT", Topic.RESULT, "RUMOUR", Topic.TRANSFER, "SPECULATION", Topic.SPECULATION, "RIVALRY", Topic.RIVALRY, "MILESTONE", Topic.FORM, "YOUTH", Topic.SELECTION, "FINANCE", Topic.CONTRACT, "PRESS", Topic.CRITICISM, "SUPPORTERS", Topic.FORM);

    /** Journalists who follow the club come first, then those who like the subject. */
    public void tell(Career c, String kind, Long club, String source, String title, String body, Long fixture) {
        db.update("""
                insert into news (career_id, seat_id, news_date, kind, title, body, fixture_id, source, club_id, journalist_id)
                select ?, ?::bigint, ?, ?, ?, ?, ?, ?, ?, (select j.id from journalist j where j.career_id = ? and j.country = coalesce((select country from club where id = ?), j.country)
                    order by (case when j.club_id = ? then 2 else 0 end + case when j.favourite = ? then 1.5 else 0 end + j.reputation + (hashtext(j.id || ?) % 100) / 120.0) desc limit 1)
                on conflict do nothing""", c.id, c.seat, c.today, kind, title, body, fixture, source, club, c.id, club, club, TOPICS.getOrDefault(kind, Topic.MATCH).name(), source);
    }
}
