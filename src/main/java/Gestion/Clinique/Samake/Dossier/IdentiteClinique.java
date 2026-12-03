package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.Patient;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.Period;
import java.util.Set;

/**
 * Champs d'identité clinique saisis avec la fiche patient (formulaire multipart de création et de modification).
 * La date de naissance remplace l'âge : quand seul l'âge est connu, une date approximative est déduite.
 */
public record IdentiteClinique(
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateNaissance,
        Boolean dateNaissanceEstimee,
        Integer age,
        String groupeSanguin,
        String profession,
        String contactUrgenceNom,
        String contactUrgenceTelephone,
        String contactUrgenceLien) {

    static final Set<String> GROUPES = Set.of("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-");

    /** Valide puis recopie ces champs sur le patient. */
    public void appliquer(Patient patient) {
        LocalDate aujourdHui = LocalDate.now();
        LocalDate naissance = dateNaissance;
        boolean estimee = Boolean.TRUE.equals(dateNaissanceEstimee);
        if (naissance == null && age != null) {
            if (age < 0 || age > 130) throw invalide("L’âge doit être compris entre 0 et 130 ans.");
            naissance = aujourdHui.minusYears(age).withDayOfYear(1);
            estimee = true;
        }
        if (naissance == null) throw invalide("Indiquez la date de naissance ou, à défaut, l’âge approximatif.");
        if (naissance.isAfter(aujourdHui)) throw invalide("La date de naissance ne peut pas être dans le futur.");
        if (naissance.isBefore(aujourdHui.minusYears(130))) throw invalide("Vérifiez la date de naissance.");
        String groupe = nettoyer(groupeSanguin, 3);
        if (groupe != null && !GROUPES.contains(groupe.toUpperCase())) throw invalide("Groupe sanguin inconnu.");

        patient.setDateNaissance(naissance);
        patient.setDateNaissanceEstimee(estimee);
        patient.setAge(Period.between(naissance, aujourdHui).getYears());
        patient.setGroupeSanguin(groupe == null ? null : groupe.toUpperCase());
        patient.setProfession(nettoyer(profession, 120));
        patient.setContactUrgenceNom(nettoyer(contactUrgenceNom, 120));
        patient.setContactUrgenceTelephone(nettoyer(contactUrgenceTelephone, 30));
        patient.setContactUrgenceLien(nettoyer(contactUrgenceLien, 60));
    }

    /** Recopie les champs d'identité clinique d'un patient vers un autre (modification d'une fiche). */
    public static void recopier(Patient source, Patient cible) {
        cible.setDateNaissance(source.getDateNaissance());
        cible.setDateNaissanceEstimee(source.getDateNaissanceEstimee());
        cible.setAge(source.getAge());
        cible.setGroupeSanguin(source.getGroupeSanguin());
        cible.setProfession(source.getProfession());
        cible.setContactUrgenceNom(source.getContactUrgenceNom());
        cible.setContactUrgenceTelephone(source.getContactUrgenceTelephone());
        cible.setContactUrgenceLien(source.getContactUrgenceLien());
    }

    private static String nettoyer(String texte, int maximum) {
        if (texte == null || texte.isBlank()) return null;
        String propre = texte.strip();
        if (propre.length() > maximum) throw invalide("Un champ dépasse " + maximum + " caractères.");
        return propre;
    }

    private static ResponseStatusException invalide(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
