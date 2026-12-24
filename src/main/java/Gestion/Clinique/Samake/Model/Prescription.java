// Prescription.java
package Gestion.Clinique.Samake.Model;

import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.Data;
import java.util.Date;
import java.util.List;

@Data
@Entity
public class Prescription extends StructureEntity  {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;
    /** Numéro propre à la structure : c’est lui qu’on montre et qu’on imprime, jamais l’identifiant. */
    @Gestion.Clinique.Samake.Numerotation.NumeroStructure(Gestion.Clinique.Samake.Numerotation.GenreNumero.ORDONNANCE)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "numero", nullable = false, updatable = false)
    private Long numero;

    @Temporal(TemporalType.DATE)
    private Date datePrescription;

    @Column(length = 1000)
    private String commentaire;

    /** Consultation d’où l’ordonnance a été rédigée, quand elle l’a été depuis une consultation. */
    private Integer consultationId;

    /** Poids du patient (kg) au jour de la prescription : relevé au triage ou saisi par le prescripteur. */
    private Double poidsPatient;

    // Relation Many-to-One avec Patient
    @ManyToOne
    @JoinColumn(name = "patient_id")
    private Patient patient;

    // Relation Many-to-One avec Medecin
    @ManyToOne
    @JoinColumn(name = "medecin_id")
    /** Le patient et les collègues n'ont pas à recevoir le téléphone, l'adresse, l'e-mail ou les droits du médecin. */
    @com.fasterxml.jackson.annotation.JsonIncludeProperties({"id", "nom", "prenom", "specialite"})
    private Utilisateur medecin;


    @OneToMany(mappedBy = "prescription", cascade = CascadeType.ALL)
    @JsonManagedReference
    private List<PrescriptionDetail> prescriptionDetails;
}

