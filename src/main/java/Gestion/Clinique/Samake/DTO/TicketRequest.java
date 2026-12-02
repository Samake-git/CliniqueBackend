package Gestion.Clinique.Samake.DTO;

import Gestion.Clinique.Samake.Model.MotifConsultation;

public record TicketRequest(String description, String tel, MotifConsultation motifConsultation, Long patientId, String etat) {
}
