package Gestion.Clinique.Samake.Model;

import Gestion.Clinique.Samake.DTO.PatientAccueil;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.Data;

import java.util.Date;

@Data
@Entity
public class Consultation extends StructureEntity  {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;

    private String description;
    private String note;

    @Temporal(TemporalType.TIMESTAMP)
    private Date dateCreation; // Date de création automatique

    @ManyToOne
    @JoinColumn(name = "patient_id", nullable = false)
    @JsonIgnore
    private Patient patient;

    @ManyToOne
    @JoinColumn(name = "medecin_id", nullable = false)
    private Utilisateur medecin;

    @JsonIgnore
    @OneToOne
    @JoinColumn(name = "ticket_id", unique = true)
    private Ticket ticket;

    public Long getTicketId() {
        return ticket == null ? null : ticket.getId();
    }

    @JsonProperty("patient")
    public PatientAccueil getIdentitePatient() {
        return patient == null ? null : new PatientAccueil(patient.getId(), patient.getNom(), patient.getPrenom(), null);
    }

    // Constructeur pour définir la date automatiquement à "now"
    public Consultation() {
        this.dateCreation = new Date(); // Date et heure actuelles
    }
}
