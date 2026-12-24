package Gestion.Clinique.Samake.DTO;

import Gestion.Clinique.Samake.Model.MotifConsultation;

/** {@code medecinId} : médecin demandé ; 0 pour « n'importe quel médecin », vide pour ne rien changer. */
public record TicketRequest(String description, String tel, MotifConsultation motifConsultation, Long patientId, String etat, Long medecinId) {
    public TicketRequest(String description, String tel, MotifConsultation motifConsultation, Long patientId, String etat) {
        this(description, tel, motifConsultation, patientId, etat, null);
    }
}
