package director.app.model;

import jakarta.persistence.*;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;

@Entity
public class CompetitionSeason {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public Long careerId;
    public Integer competitionId;
    public int seasonYear;
    public String name;
    public LocalDate startDate, endDate;
    public String status = "SCHEDULED";
    public int currentMatchday;
    @JdbcTypeCode(SqlTypes.JSON) public String rules;
    public Long winnerId;
}
