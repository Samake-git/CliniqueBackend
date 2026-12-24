package Gestion.Clinique.Samake.DTO;

/** Nouveau patient reçu par un soignant pendant une coupure : de quoi retrouver la fiche que l'accueil crée de son côté. */
public record PatientRapideRequest(String nomComplet, String tel) {
}
