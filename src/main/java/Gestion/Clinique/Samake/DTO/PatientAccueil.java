package Gestion.Clinique.Samake.DTO;

import Gestion.Clinique.Samake.Model.Patient;

import java.time.LocalDate;
import java.time.Period;

/**
 * Ce que l'accueil voit d'un patient dans une liste : de quoi distinguer deux homonymes (nº de dossier, sexe, âge)
 * sans exposer le reste du dossier. L'icône « ? » charge la fiche d'identification complète à la demande.
 */
public record PatientAccueil(Long id, String nom, String prenom, String phone, String numeroDossier, String sexe,
                             Integer age, boolean ageEstime, LocalDate dateNaissance) {

    public PatientAccueil(Long id, String nom, String prenom, String phone) {
        this(id, nom, prenom, phone, null, null, null, false, null);
    }

    /** Constructeur des requêtes JPQL : l'âge se calcule depuis la date de naissance quand elle est connue. */
    public PatientAccueil(Long id, String nom, String prenom, String phone, String numeroDossier, String sexe,
                          LocalDate dateNaissance, Boolean estimee, int age) {
        this(id, nom, prenom, phone, numeroDossier, sexe,
                dateNaissance != null ? Integer.valueOf(Period.between(dateNaissance, LocalDate.now()).getYears()) : age > 0 ? Integer.valueOf(age) : null,
                dateNaissance == null || Boolean.TRUE.equals(estimee),
                dateNaissance != null && !Boolean.TRUE.equals(estimee) ? dateNaissance : null);
    }

    /** Inscrit en vitesse à l'accueil (nom, téléphone) : sexe et âge restent à compléter avant la consultation. */
    public boolean isFicheACompleter() { return sexe == null || sexe.isBlank() || age == null; }

    public static PatientAccueil de(Patient p, String telephone) {
        if (p == null) return null;
        return new PatientAccueil(p.getId(), p.getNom(), p.getPrenom(), telephone, p.getNumeroDossier(), p.getSexe(),
                p.getDateNaissance(), p.getDateNaissanceEstimee(), p.getAge());
    }
}
