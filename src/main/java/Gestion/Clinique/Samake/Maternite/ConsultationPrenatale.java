package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Maternite.Obstetrique.Conseil;
import Gestion.Clinique.Samake.Maternite.Obstetrique.Plainte;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

/**
 * Consultation prénatale (CPN) : plaintes de la femme, examen de la mère et du fœtus, préventions données, conseils et prochain
 * rendez-vous. Le numéro suit l'ordre des dates : une CPN saisie en retard prend sa place dans la série.
 */
@Entity
@Table(name = "consultation_prenatale", indexes = @Index(name = "idx_cpn_grossesse", columnList = "tenant_id, grossesse_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConsultationPrenatale extends StructureEntity {
    /** Présentation fœtale : céphalique (sommet, face, front, bregma), siège (complet, décomplété, mode des pieds ou des genoux). */
    public enum Presentation {
        CEPHALIQUE("Céphalique (non précisée)"), CEPHALIQUE_SOMMET("Céphalique : sommet"), CEPHALIQUE_FACE("Céphalique : face"),
        CEPHALIQUE_FRONT("Céphalique : front"), CEPHALIQUE_BREGMA("Céphalique : bregma"),
        SIEGE("Siège (non précisé)"), SIEGE_COMPLET("Siège complet"), SIEGE_DECOMPLETE("Siège décomplété (mode des fesses)"),
        SIEGE_MODE_PIEDS("Siège semi-décomplété : mode des pieds"), SIEGE_MODE_GENOUX("Siège semi-décomplété : mode des genoux"),
        TRANSVERSE("Transverse (épaule)"), INDETERMINEE("Indéterminée");

        public final String libelle;

        Presentation(String libelle) { this.libelle = libelle; }

        public boolean siege() { return name().startsWith("SIEGE"); }

        /** Présentations céphaliques défléchies, dystociques à terme. */
        public boolean defechie() { return this == CEPHALIQUE_FACE || this == CEPHALIQUE_FRONT || this == CEPHALIQUE_BREGMA; }
    }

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
    /** Plaintes de la femme à l'arrivée (codes {@link Plainte}). */
    @Column(length = 400)
    private String plaintes;
    @Column(length = 500)
    private String plaintesDetail;
    private Double poids;
    private Integer tensionSystolique;
    private Integer tensionDiastolique;
    private Integer pouls;
    private Double temperature;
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
    private Boolean glycosurie;
    private Double hemoglobine;
    /** Numéro de la dose de traitement préventif intermittent du paludisme (SP) donnée, sinon vide. */
    private Integer dosePaludisme;
    /** Numéro de la dose de vaccin antitétanique (VAT 1 à 5) donnée, sinon vide. */
    private Integer doseTetanos;
    private boolean ferAcideFolique;
    private boolean moustiquaire;
    private boolean deparasitage;
    /** Conseils donnés (codes {@link Conseil}). */
    @Column(length = 500)
    private String conseils;
    /** Conseils donnés en texte libre : ce que la sage-femme a dit, adapté à la situation de la femme. */
    @Column(length = 1500)
    private String conseilsTexte;
    @Column(length = 500)
    private String examens;
    @Column(length = 1000)
    private String observations;
    private LocalDate prochainRendezVous;
    private Long auteur;
    @Column(length = 120)
    private String auteurNom;
    private Instant creeLe;
    private Instant modifieLe;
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
        this.creeLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }

    void dater(LocalDate faiteLe) {
        this.faiteLe = faiteLe;
        this.ageGestationnel = grossesse.ageGestationnel(faiteLe);
        this.modifieLe = Instant.now();
    }

    /** Recalcule l'âge gestationnel après une nouvelle datation de la grossesse. */
    void redater() { this.ageGestationnel = grossesse.ageGestationnel(faiteLe); }

    void numeroter(int numero) { this.numero = numero; }

    void plaintes(Set<Plainte> plaintes, String detail) {
        this.plaintes = Obstetrique.coder(plaintes);
        this.plaintesDetail = detail;
    }

    void examen(Double poids, Integer systolique, Integer diastolique, Integer pouls, Double temperature, Integer hauteurUterine,
                Integer bruitsCoeur, Boolean mouvementsActifs, Presentation presentation, Boolean oedemes, Proteinurie proteinurie,
                Boolean glycosurie, Double hemoglobine) {
        this.poids = poids;
        this.tensionSystolique = systolique;
        this.tensionDiastolique = diastolique;
        this.pouls = pouls;
        this.temperature = temperature;
        this.hauteurUterine = hauteurUterine;
        this.bruitsCoeur = bruitsCoeur;
        this.mouvementsActifs = mouvementsActifs;
        this.presentation = presentation;
        this.oedemes = oedemes;
        this.proteinurie = proteinurie;
        this.glycosurie = glycosurie;
        this.hemoglobine = hemoglobine;
    }

    void prevention(Integer dosePaludisme, Integer doseTetanos, boolean fer, boolean moustiquaire, boolean deparasitage) {
        this.dosePaludisme = dosePaludisme;
        this.doseTetanos = doseTetanos;
        this.ferAcideFolique = fer;
        this.moustiquaire = moustiquaire;
        this.deparasitage = deparasitage;
    }

    void conclure(Set<Conseil> conseils, String conseilsTexte, String examens, String observations, LocalDate prochainRendezVous) {
        this.conseils = Obstetrique.coder(conseils);
        this.conseilsTexte = conseilsTexte;
        this.examens = examens;
        this.observations = observations;
        this.prochainRendezVous = prochainRendezVous;
    }

    public Set<Plainte> listePlaintes() { return Obstetrique.decoder(plaintes, Plainte.class); }

    public Set<Conseil> listeConseils() { return Obstetrique.decoder(conseils, Conseil.class); }

    public boolean annulee() { return annuleLe != null; }

    void annuler(String motif) {
        this.annuleLe = Instant.now();
        this.motifAnnulation = motif;
    }
}
