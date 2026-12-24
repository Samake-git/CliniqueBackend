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
    /** Numéro propre à la structure : c’est lui qu’on montre et qu’on imprime, jamais l’identifiant. */
    @Gestion.Clinique.Samake.Numerotation.NumeroStructure(Gestion.Clinique.Samake.Numerotation.GenreNumero.CONSULTATION)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "numero", nullable = false, updatable = false)
    private Long numero;

    @Column(length = 4000)
    private String description;
    @Column(length = 4000)
    private String note;

    @Temporal(TemporalType.TIMESTAMP)
    private Date dateCreation; // Date de création automatique

    @ManyToOne
    @JoinColumn(name = "patient_id", nullable = false)
    @JsonIgnore
    private Patient patient;

    @ManyToOne
    @JoinColumn(name = "medecin_id", nullable = false)
    /** Le patient et les collègues n'ont pas à recevoir le téléphone, l'adresse, l'e-mail ou les droits du médecin. */
    @com.fasterxml.jackson.annotation.JsonIncludeProperties({"id", "nom", "prenom", "specialite"})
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
        return PatientAccueil.de(patient, null);
    }

    // Constructeur pour définir la date automatiquement à "now"
    public Consultation() {
        this.dateCreation = new Date(); // Date et heure actuelles
    }
}
