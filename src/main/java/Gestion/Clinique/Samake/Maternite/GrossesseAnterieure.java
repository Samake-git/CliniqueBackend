package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Antécédent obstétrical de la femme (tableau « Grossesse N° / Année · Avortement · Accouchement · Enfant » de la fiche papier).
 * Il appartient à la femme et non à une grossesse : il est repris à chaque nouveau suivi.
 */
@Entity
@Table(name = "grossesse_anterieure", indexes = @Index(name = "idx_grossesse_anterieure_patient", columnList = "tenant_id, patient_id"))
@Getter
@Setter
public class GrossesseAnterieure extends StructureEntity {
    public enum Issue {
        ACCOUCHEMENT("Accouchement"), AVORTEMENT_SPONTANE("Avortement spontané"), AVORTEMENT_PROVOQUE("Avortement provoqué"),
        GROSSESSE_EXTRA_UTERINE("Grossesse extra-utérine"), MOLE("Môle hydatiforme");
        public final String libelle;
        Issue(String libelle) { this.libelle = libelle; }
    }
    public enum ModeAccouchement {
        VOIE_BASSE("Voie basse"), INSTRUMENTAL("Ventouse ou forceps"), CESARIENNE("Césarienne");
        public final String libelle;
        ModeAccouchement(String libelle) { this.libelle = libelle; }
    }
    public enum EtatEnfant {
        VIVANT("Vivant"), DECEDE("Décédé après la naissance"), MORT_NE("Mort-né");
        public final String libelle;
        EtatEnfant(String libelle) { this.libelle = libelle; }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false, updatable = false)
    private Patient patient;

    private Integer rang;
    private Integer annee;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24) private Issue issue;
    private Integer termeSemaines;
    @Enumerated(EnumType.STRING) @Column(length = 12) private ModeAccouchement mode;
    @Column(length = 120) private String lieu;
    @Column(length = 1) private String enfantSexe;
    private Integer enfantPoids;
    @Enumerated(EnumType.STRING) @Column(length = 8) private EtatEnfant enfantEtat;
    @Column(length = 300) private String complications;
    @Column(length = 300) private String observation;
    private Long auteur;
    private Instant creeLe;

    protected GrossesseAnterieure() { }

    GrossesseAnterieure(Patient patient, Long auteur) {
        this.patient = patient;
        this.auteur = auteur;
        this.creeLe = Instant.now();
    }
}
