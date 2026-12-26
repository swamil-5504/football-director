package director.app.model;

import jakarta.persistence.*;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class Competition {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Integer id;
    public String code, name, country, type;
    public Integer tier, upperId, lowerId;
    @JdbcTypeCode(SqlTypes.JSON) public String rules;
}
