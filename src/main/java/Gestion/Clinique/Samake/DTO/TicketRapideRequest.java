package Gestion.Clinique.Samake.DTO;

/** Ticket créé en même temps que la fiche du patient : motif, description, téléphone et, si on l'a, le nom. */
public record TicketRapideRequest(Long motifConsultationId, String description, String tel, String nomComplet, Long medecinId) {
}
