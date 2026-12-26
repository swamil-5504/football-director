package director.app.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

@Entity
public class Club {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public String externalId, name, code, country, stadium, primaryColor, secondaryColor;
    public Integer capacity, founded;
    public BigDecimal reputation = BigDecimal.ZERO;
}
