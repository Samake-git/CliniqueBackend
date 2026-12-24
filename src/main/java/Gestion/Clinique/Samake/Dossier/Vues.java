package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Service.TriageService;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Ce que l'API du dossier renvoie : jamais les entités elles-mêmes. */
public final class Vues {
    private Vues() {}

    public record Dossier(Identite identite, List<AllergieVue> allergies, List<AntecedentVue> antecedents,
                          List<DiagnosticVue> diagnostics, List<TriageService.Revision> constantes,
                          List<ConsultationVue> consultations, long nombreConsultations, List<SejourVue> hospitalisations) {}

    /** Séjour hospitalier du patient, pour ouvrir la fiche de soins et la feuille de température depuis le dossier. */
    public record SejourVue(Long id, Instant entreeLe, Instant sortieLe, boolean enCours, String unite, String chambre, String lit,
                            String motif, String medecinReferent, String modeSortie) {}

    public record Identite(Long id, String numeroDossier, String nom, String prenom, String sexe,
                           LocalDate dateNaissance, boolean dateNaissanceEstimee, Integer age, String ageLibelle,
                           String groupeSanguin, String profession, String phone, String email, String adresse,
                           String contactUrgenceNom, String contactUrgenceTelephone, String contactUrgenceLien,
                           String photo) {}

    public record AllergieVue(Long id, String agent, Allergie.Categorie categorie, Allergie.Severite severite,
                              String reaction, boolean active, String motifRetrait, Instant dateRetrait,
                              Instant saisiLe, String auteur) {
        static AllergieVue de(Allergie a) {
            return new AllergieVue(a.getId(), a.getAgent(), a.getCategorie(), a.getSeverite(), a.getReaction(),
                    a.isActive(), a.getMotifRetrait(), a.getDateRetrait(), a.getTrace().saisiLe(), a.getTrace().auteurNom());
        }
    }

    public record AntecedentVue(Long id, Antecedent.Categorie categorie, String libelle, String codeCim10,
                                String depuis, String precisions, boolean actif, String motifRetrait,
                                Instant dateRetrait, Instant saisiLe, String auteur) {
        static AntecedentVue de(Antecedent a) {
            return new AntecedentVue(a.getId(), a.getCategorie(), a.getLibelle(), a.getCodeCim10(), a.getDepuis(),
                    a.getPrecisions(), a.isActif(), a.getMotifRetrait(), a.getDateRetrait(),
                    a.getTrace().saisiLe(), a.getTrace().auteurNom());
        }
    }

    public record DiagnosticVue(Long id, String code, String libelle, String chapitre, Diagnostic.Rang rang,
                                Diagnostic.Certitude certitude, LocalDate date, String note, Integer consultationId,
                                boolean annule, String motifAnnulation, Instant saisiLe, String auteur) {
        static DiagnosticVue de(Diagnostic d) {
            return new DiagnosticVue(d.getId(), d.getCode(), d.getLibelle(), Cim10.chapitre(d.getCode()), d.getRang(),
                    d.getCertitude(), d.getDateDiagnostic(), d.getNote(),
                    d.getConsultation() == null ? null : d.getConsultation().getId(), d.isAnnule(),
                    d.getMotifAnnulation(), d.getTrace().saisiLe(), d.getTrace().auteurNom());
        }
    }

    public record ConsultationVue(@Gestion.Clinique.Samake.Numerotation.Numerote(Gestion.Clinique.Samake.Numerotation.GenreNumero.CONSULTATION) int id, Instant date, String medecin, String description, Long ticketId,
                                  List<String> diagnostics) {}

    public record CodeCim10(String code, String libelle, String chapitre) {}
}
