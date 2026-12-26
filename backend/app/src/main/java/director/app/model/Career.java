package director.app.model;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

@Entity
public class Career {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public String name, managerName, managerNationality, style;
    public Long clubId;
    public LocalDate today;
    public int seasonYear;
    public long seed;
    public int saveVersion = 1;
    public Instant createdAt = Instant.now(), playedAt = Instant.now();
}
