package Gestion.Clinique.Samake.Vaccination;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/** Une dose administrée (ici ou recopiée du carnet de l'enfant). Une erreur s'annule avec un motif ; rien ne s'efface. */
@Entity
@Table(name = "dose_vaccin", indexes = {
    @Index(name = "idx_dose_vaccin_patient", columnList = "tenant_id, patient_id"),
    @Index(name = "idx_dose_vaccin_date", columnList = "tenant_id, administre_le")})
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DoseVaccin extends StructureEntity {
    public enum Strategie { FIXE, AVANCEE, MOBILE, CAMPAGNE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "patient_id", nullable = false)
    private Long patientId;
    @Column(name = "vaccin_code", nullable = false, length = 20)
    private String vaccinCode;
    @Column(nullable = false, length = 30)
    private String antigene;
    @Column(nullable = false)
    private int dose;
    @Column(name = "administre_le", nullable = false)
    private LocalDate administreLe;
    @Column(length = 40)
    private String lot;
    private LocalDate peremption;
    @Column(length = 60)
    private String site;
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Strategie strategie;
    /** Dose faite ailleurs, recopiée du carnet : elle compte pour le calendrier, pas dans les doses administrées ici. */
    @Column(nullable = false)
    private boolean externe;
    @Column(length = 120)
    private String lieuExterne;
    @Column(length = 500)
    private String observation;
    /** Manifestation adverse post-immunisation constatée. */
    @Column(length = 500)
    private String mapi;
    @Column(name = "auteur_id")
    private Long auteurId;
    @Column(name = "auteur_nom", length = 160)
    private String auteurNom;
    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;
    @Column(name = "annule_le")
    private Instant annuleLe;
    @Column(name = "annule_par", length = 160)
    private String annulePar;
    @Column(name = "motif_annulation", length = 300)
    private String motifAnnulation;

    DoseVaccin(Long patientId, VaccinPlanifie v, LocalDate le) {
        this.patientId = patientId;
        this.vaccinCode = v.getCode();
        this.antigene = v.getAntigene();
        this.dose = v.getDose();
        this.administreLe = le;
        this.creeLe = Instant.now();
    }
}
