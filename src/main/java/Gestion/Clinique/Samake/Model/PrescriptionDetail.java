
package Gestion.Clinique.Samake.Model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalTime;
import java.util.Date;

@Data
@Entity
public class PrescriptionDetail extends StructureEntity  {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;
    private String nomMedicament;
    private String dosage;
    private String frequence;
    private String duree;
    @Column(length = 500)
    private String instructions;
    /** Forme galénique : comprimé, sirop, injectable… */
    @Column(length = 40)
    private String forme;
    /** Voie d’administration : orale, IV, IM, cutanée… */
    @Column(length = 40)
    private String voie;
    /** Quantité à délivrer, en clair (« 1 boîte de 20 », « 2 flacons »). */
    @Column(length = 60)
    private String quantite;
    /** Nombre de renouvellements autorisés ; vide ou 0 : non renouvelable. */
    private Integer renouvellements;
    /** Le pharmacien ne peut pas remplacer ce médicament par un générique ou un équivalent. */
    private Boolean nonSubstituable;
    @Temporal(TemporalType.DATE)
    private Date datePremierDose;
    private LocalTime heurePremierDose;

    @ManyToOne
    @JoinColumn(name = "prescription_id")
    @JsonBackReference
    private Prescription prescription;
}

