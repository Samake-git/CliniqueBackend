package Gestion.Clinique.Samake.SecurityConfig;

import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Component
public class ConnexionLimiteur {
    private static final Duration FENETRE = Duration.ofMinutes(5);
    private static final int MAX_CLES = 10_000;
    private final Map<String, Tentatives> compteurs = new HashMap<>();
    private record Tentatives(Instant expire, int nombre) {}

    public synchronized void verifier(String espace, String adresse, String identifiant) {
        Instant maintenant = Instant.now();
        compteurs.values().removeIf(t -> !t.expire().isAfter(maintenant));
        compter(espace + ":source:" + adresse, "plateforme".equals(espace) ? 20 : 120, maintenant);
        compter(cleCompte(espace, adresse, identifiant), 8, maintenant);
        // Toutes adresses confondues : changer d'adresse ne donne pas des essais sans fin sur le même compte.
        if (!"reinitialisation".equals(espace)) compter(cleCompte(espace, "*", identifiant), 60, maintenant);
    }

    public synchronized void reussite(String espace, String adresse, String identifiant) {
        compteurs.remove(cleCompte(espace, adresse, identifiant));
        compteurs.remove(cleCompte(espace, "*", identifiant));
        // Chez les opérateurs mobiles, des centaines de cliniques sortent par la même adresse : seuls les échecs comptent contre elle,
        // sinon la rentrée de 8 h bloquerait tout le monde.
        compteurs.computeIfPresent(espace + ":source:" + adresse,
                (cle, t) -> t.nombre() <= 1 ? null : new Tentatives(t.expire(), t.nombre() - 1));
    }

    private static String cleCompte(String espace, String adresse, String identifiant) {
        String compte = identifiant == null || identifiant.length() > 254 ? "invalide"
                : identifiant.strip().toLowerCase(Locale.ROOT);
        return espace + ":compte:" + adresse + ':' + compte;
    }

    private void compter(String cle, int maximum, Instant maintenant) {
        Tentatives t = compteurs.get(cle);
        if ((t == null && compteurs.size() >= MAX_CLES) || (t != null && t.nombre() >= maximum)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Trop de tentatives. Réessayez dans quelques minutes.");
        }
        compteurs.put(cle, t == null ? new Tentatives(maintenant.plus(FENETRE), 1)
                : new Tentatives(t.expire(), t.nombre() + 1));
    }
}
