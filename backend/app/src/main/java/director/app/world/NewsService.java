package director.app.world;

import director.app.model.Career;
import director.app.model.News;
import director.app.model.Repositories.NewsItems;

import org.springframework.stereotype.Service;

@Service
public class NewsService {
    private final NewsItems items;

    public NewsService(NewsItems items) { this.items = items; }

    public void add(Career c, String kind, String title, String body, Long fixtureId) {
        News n = new News();
        n.careerId = c.id;
        n.newsDate = c.today;
        n.kind = kind;
        n.title = title;
        n.body = body;
        n.fixtureId = fixtureId;
        items.save(n);
    }
}
