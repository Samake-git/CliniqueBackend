package Gestion.Clinique.Samake.Dossier;

import java.time.LocalDate;

/** Corps JSON acceptés par l'API du dossier. */
public final class Demandes {
    private Demandes() {}

    public record Allergie(String agent, Gestion.Clinique.Samake.Dossier.Allergie.Categorie categorie,
                           Gestion.Clinique.Samake.Dossier.Allergie.Severite severite, String reaction) {}

    public record Antecedent(Gestion.Clinique.Samake.Dossier.Antecedent.Categorie categorie, String libelle,
                             String codeCim10, String depuis, String precisions) {}

    public record Diagnostic(String code, Gestion.Clinique.Samake.Dossier.Diagnostic.Rang rang,
                             Gestion.Clinique.Samake.Dossier.Diagnostic.Certitude certitude, LocalDate date,
                             String note, Integer consultationId) {}

    public record Motif(String motif) {}
}
