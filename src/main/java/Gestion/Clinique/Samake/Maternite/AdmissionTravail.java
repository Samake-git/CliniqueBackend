package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Maternite.Accouchement.Liquide;
import Gestion.Clinique.Samake.Maternite.ConsultationPrenatale.Presentation;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Admission en salle de naissance, selon l'en-tête du guide de gestion du travail d'accouchement (GGTA) : entrée, motif, début et type
 * du travail, rupture des membranes, phase active, facteurs de risque et premier examen. Les facteurs de risque connus du dossier
 * (taille, gestité, parité, IIG, CPN, césarienne, terme) ne sont pas ressaisis : ils sont lus dans la grossesse.
 */
@Entity
@Table(name = "admission_travail", uniqueConstraints = @UniqueConstraint(name = "uk_admission_travail_grossesse", columnNames = {"tenant_id", "grossesse_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdmissionTravail extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grossesse_id", nullable = false)
    private Grossesse grossesse;
    @Column(nullable = false)
    private Instant admiseLe;
    @Column(length = 300)
    private String motif;
    private Instant debutTravail;
    private Boolean travailInduit;
    private Instant ruptureMembranes;
    private Instant phaseActiveLe;
    private Boolean hemorragie;
    private Boolean dernierEnfantMortNe;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Presentation presentation;
    private Integer tensionSystolique;
    private Integer tensionDiastolique;
    private Integer pouls;
    private Double temperature;
    private Double hauteurUterine;
    private Integer bruitsCoeur;
    private Integer contractions;
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Liquide liquide;
    private Integer dilatation;
    @Column(length = 500)
    private String observations;
    @Column(length = 120)
    private String agentAccueil;
    private Long auteur;
    private Instant creeLe;
    private Instant modifieLe;

    AdmissionTravail(Grossesse grossesse, Long auteur, String agentAccueil) {
        this.grossesse = grossesse;
        this.auteur = auteur;
        this.agentAccueil = agentAccueil;
        this.creeLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }

    void entree(Instant admiseLe, String motif, Instant debutTravail, Boolean induit, Instant rupture, Instant phaseActive, Boolean hemorragie,
                Boolean dernierEnfantMortNe) {
        this.admiseLe = admiseLe;
        this.motif = motif;
        this.debutTravail = debutTravail;
        this.travailInduit = induit;
        this.ruptureMembranes = rupture;
        this.phaseActiveLe = phaseActive;
        this.hemorragie = hemorragie;
        this.dernierEnfantMortNe = dernierEnfantMortNe;
        if (id != null) this.modifieLe = Instant.now();
    }

    void premierExamen(Presentation presentation, Integer systolique, Integer diastolique, Integer pouls, Double temperature, Double hauteurUterine,
                       Integer bruitsCoeur, Integer contractions, Liquide liquide, Integer dilatation, String observations) {
        this.presentation = presentation;
        this.tensionSystolique = systolique;
        this.tensionDiastolique = diastolique;
        this.pouls = pouls;
        this.temperature = temperature;
        this.hauteurUterine = hauteurUterine;
        this.bruitsCoeur = bruitsCoeur;
        this.contractions = contractions;
        this.liquide = liquide;
        this.dilatation = dilatation;
        this.observations = observations;
    }
}
