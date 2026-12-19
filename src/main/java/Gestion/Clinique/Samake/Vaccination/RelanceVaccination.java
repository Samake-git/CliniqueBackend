package Gestion.Clinique.Samake.Vaccination;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/** Une relance d'enfant en retard de vaccination : appel, SMS, visite à domicile par l'agent ou le relais communautaire. */
@Entity
@Table(name = "relance_vaccination", indexes = @Index(name = "idx_relance_vaccination_patient", columnList = "tenant_id, patient_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RelanceVaccination extends StructureEntity {
    public enum Moyen { APPEL, SMS, VISITE, RELAIS }
    public enum Resultat { JOINT, RDV_PRIS, INJOIGNABLE, REFUS, DEMENAGE, DECEDE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "patient_id", nullable = false)
    private Long patientId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Moyen moyen;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Resultat resultat;
    @Column(name = "rendez_vous")
    private LocalDate rendezVous;
    @Column(length = 500)
    private String note;
    @Column(name = "auteur_nom", length = 160)
    private String auteurNom;
    @Column(name = "faite_le", nullable = false)
    private Instant faiteLe;

    RelanceVaccination(Long patientId, Moyen moyen, Resultat resultat, LocalDate rendezVous, String note, String auteurNom) {
        this.patientId = patientId;
        this.moyen = moyen;
        this.resultat = resultat;
        this.rendezVous = rendezVous;
        this.note = note;
        this.auteurNom = auteurNom;
        this.faiteLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }
}
