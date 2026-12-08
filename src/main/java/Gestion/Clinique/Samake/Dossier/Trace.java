package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.Utilisateur;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.time.Instant;

/** Qui a saisi une donnée du dossier, et quand. Le nom est figé à la saisie, comme sur un dossier papier signé. */
@Embeddable
public record Trace(
        @Column(name = "saisi_le", nullable = false) Instant saisiLe,
        @Column(name = "auteur_id", nullable = false) Long auteurId,
        @Column(name = "auteur_nom", length = 160) String auteurNom) {

    static Trace par(Utilisateur auteur) {
        String nom = ((auteur.getPrenom() == null ? "" : auteur.getPrenom()) + " "
                + (auteur.getNom() == null ? "" : auteur.getNom())).strip();
        return new Trace(Instant.now(), auteur.getId(), nom.isEmpty() ? auteur.getEmail() : nom);
    }
}
