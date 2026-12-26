package director.app.world;

import director.app.model.Career;
import director.app.model.News;
import director.app.model.Repositories.NewsItems;

import org.springframework.stereotype.Service;

@Service
public class NewsService {
    private static final java.time.format.DateTimeFormatter DAY = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH);

    /** A date the way a newspaper prints it. */
    public static String day(java.time.LocalDate d) { return d == null ? "an unknown date" : DAY.format(d); }

    private final NewsItems items;

    public NewsService(NewsItems items) { this.items = items; }

    public void add(Career c, String kind, String title, String body, Long fixtureId) { add(c, kind, title, body, fixtureId, fixtureId == null ? "season:" + c.seasonYear : "fixture:" + fixtureId); }

    /** Only for the human in charge of the club, if there is one. */
    public void to(Career c, Long club, String kind, String title, String body, Long fixtureId, String source) { c.as(club, () -> add(c, kind, title, body, fixtureId, source)); }

    /** For every human whose club is involved. */
    public void about(Career c, java.util.List<Long> clubs, String kind, String title, String body) { for (Long k : clubs) c.as(k, () -> add(c, kind, title, body, null)); }

    /** Private to the manager from whose seat the career is seen; public if that is nobody. */
    public void add(Career c, String kind, String title, String body, Long fixtureId, String source) {
        News n = new News();
        n.careerId = c.id;
        n.seatId = c.seat;
        n.newsDate = c.today;
        n.kind = kind;
        n.title = title;
        n.body = body;
        n.fixtureId = fixtureId;
        n.source = source;
        items.save(n);
    }
}
