package director.app.model;

import jakarta.persistence.*;

import java.time.LocalDate;

@Entity
public class PointsAdjustment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public Long seasonId, clubId;
    public int points;
    public String reason, authority, status = "ACTIVE";
    public LocalDate decided;
}
