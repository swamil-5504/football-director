package director.app.model;

import jakarta.persistence.*;

import java.time.LocalDate;

@Entity
public class News {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public Long careerId, fixtureId;
    public LocalDate newsDate;
    public String kind, title, body = "";
}
