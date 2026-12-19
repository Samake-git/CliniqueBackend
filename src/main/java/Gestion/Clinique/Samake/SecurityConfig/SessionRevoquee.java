package Gestion.Clinique.Samake.SecurityConfig;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;

@Entity
public class SessionRevoquee {
    @Id
    private String identifiant;
    private Instant expiration;

    protected SessionRevoquee() {}

    SessionRevoquee(String identifiant, Instant expiration) {
        this.identifiant = identifiant;
        this.expiration = expiration;
    }
}
