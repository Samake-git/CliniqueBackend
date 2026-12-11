package Gestion.Clinique.Samake.DTO;

import java.time.LocalDate;
import java.util.Date;

/** Fiche affichée par l'icône « ? » à côté d'un nom : de quoi être sûr que c'est bien cette personne. */
public record IdentificationPatient(Long id, String numeroDossier, String nom, String prenom, String sexe, Integer age,
                                    boolean ageEstime, LocalDate dateNaissance, String telephone, String adresse,
                                    String profession, String contactUrgenceNom, String contactUrgenceTelephone,
                                    String contactUrgenceLien, String groupeSanguin, Date derniereVisite,
                                    String derniereVisiteMotif, boolean photo) {
}
