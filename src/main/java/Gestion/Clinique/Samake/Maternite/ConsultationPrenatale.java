package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/** Consultation prénatale (CPN) : examen de la mère et du fœtus, préventions données et prochain rendez-vous. */
@Entity
@Table(name = "consultation_prenatale")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConsultationPrenatale extends StructureEntity {
    public enum Presentation { CEPHALIQUE, SIEGE, TRANSVERSE, INDETERMINEE }
    public enum Proteinurie { NEGATIVE, TRACES, UNE_CROIX, DEUX_CROIX, TROIS_CROIX }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grossesse_id", nullable = false)
    private Grossesse grossesse;
    private int numero;
    @Column(nullable = false)
    private LocalDate faiteLe;
    private int ageGestationnel;
    private Double poids;
    private Integer tensionSystolique;
    private Integer tensionDiastolique;
    private Integer hauteurUterine;
    private Integer bruitsCoeur;
    private Boolean mouvementsActifs;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Presentation presentation;
    private Boolean oedemes;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Proteinurie proteinurie;
    private Double hemoglobine;
    /** Numéro de la dose de traitement préventif intermittent du paludisme (SP) donnée, sinon vide. */
    private Integer dosePaludisme;
    /** Numéro de la dose de vaccin antitétanique donnée, sinon vide. */
    private Integer doseTetanos;
    private boolean ferAcideFolique;
    private boolean moustiquaire;
    private boolean deparasitage;
    @Column(length = 500)
    private String examens;
    @Column(length = 1000)
    private String observations;
    private LocalDate prochainRendezVous;
    private Long auteur;
    @Column(length = 120)
    private String auteurNom;
    private Instant creeLe;
    private Instant annuleLe;
    @Column(length = 300)
    private String motifAnnulation;

    ConsultationPrenatale(Grossesse grossesse, int numero, LocalDate faiteLe, Long auteur, String auteurNom) {
        this.grossesse = grossesse;
        this.numero = numero;
        this.faiteLe = faiteLe;
        this.ageGestationnel = grossesse.ageGestationnel(faiteLe);
        this.auteur = auteur;
        this.auteurNom = auteurNom;
        this.creeLe = Instant.now();
    }

    void examen(Double poids, Integer systolique, Integer diastolique, Integer hauteurUterine, Integer bruitsCoeur, Boolean mouvementsActifs,
                Presentation presentation, Boolean oedemes, Proteinurie proteinurie, Double hemoglobine) {
        this.poids = poids;
        this.tensionSystolique = systolique;
        this.tensionDiastolique = diastolique;
        this.hauteurUterine = hauteurUterine;
        this.bruitsCoeur = bruitsCoeur;
        this.mouvementsActifs = mouvementsActifs;
        this.presentation = presentation;
        this.oedemes = oedemes;
        this.proteinurie = proteinurie;
        this.hemoglobine = hemoglobine;
    }

    void prevention(Integer dosePaludisme, Integer doseTetanos, boolean fer, boolean moustiquaire, boolean deparasitage) {
        this.dosePaludisme = dosePaludisme;
        this.doseTetanos = doseTetanos;
        this.ferAcideFolique = fer;
        this.moustiquaire = moustiquaire;
        this.deparasitage = deparasitage;
    }

    void conclure(String examens, String observations, LocalDate prochainRendezVous) {
        this.examens = examens;
        this.observations = observations;
        this.prochainRendezVous = prochainRendezVous;
    }

    public boolean annulee() { return annuleLe != null; }

    void annuler(String motif) {
        this.annuleLe = Instant.now();
        this.motifAnnulation = motif;
    }
}
