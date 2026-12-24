package Gestion.Clinique.Samake.Service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Un élément de liste (service, catégorie, analyse) sans nom ne se retrouve plus et bloque les écrans qui trient par nom. */
final class NomObligatoire {
    private NomObligatoire() {}

    static String verifier(String nom, String quoi) {
        String propre = nom == null ? "" : nom.strip().replaceAll("\\s+", " ");
        if (propre.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indiquez le nom " + quoi + ".");
        if (propre.length() > 120) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le nom " + quoi + " est trop long (120 caractères au plus).");
        return propre;
    }
}
