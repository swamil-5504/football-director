package director.app.model;

import jakarta.persistence.*;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;

@Entity
public class UserTactic {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public Long careerId, seatId;
    public String name;
    public boolean active;
    @JdbcTypeCode(SqlTypes.JSON) public String tactic;
    public Long[] starters = {}, bench = {};
    public BigDecimal familiarity = new BigDecimal("0.6");
}
