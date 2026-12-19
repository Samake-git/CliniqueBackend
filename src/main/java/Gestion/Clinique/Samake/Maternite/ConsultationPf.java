package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/** Consultation de planification familiale (PF) : méthode choisie, renouvellement, retrait prévu et prochain rendez-vous. */
@Entity
@Table(name = "consultation_pf", indexes = {
        @Index(name = "idx_pf_patient", columnList = "tenant_id, patient_id"),
        @Index(name = "idx_pf_rdv", columnList = "tenant_id, prochain_rendez_vous")})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConsultationPf extends StructureEntity {
    public enum Type {
        PREMIERE("Nouvelle utilisatrice"), RENOUVELLEMENT("Renouvellement"), CHANGEMENT("Changement de méthode"),
        CONTROLE("Contrôle"), ARRET("Arrêt ou retrait"), CONSEIL("Conseil seulement");

        public final String libelle;

        Type(String libelle) { this.libelle = libelle; }
    }

    /** Méthodes contraceptives, avec le délai du prochain rendez-vous et la durée d'efficacité des méthodes longues. */
    public enum Methode {
        PILULE_COMBINEE("Pilule combinée", 28, 0, true), PILULE_PROGESTATIVE("Pilule progestative", 28, 0, true),
        INJECTABLE_3_MOIS("Injectable 3 mois (intramusculaire)", 91, 0, false),
        INJECTABLE_SC("Injectable sous-cutané (Sayana Press)", 91, 0, false),
        IMPLANT_3_ANS("Implant 3 ans (Implanon)", 90, 3, false), IMPLANT_5_ANS("Implant 5 ans (Jadelle)", 90, 5, false),
        DIU_CUIVRE("Dispositif intra-utérin au cuivre", 42, 12, false), DIU_HORMONAL("Dispositif intra-utérin hormonal", 42, 5, false),
        PRESERVATIF_MASCULIN("Préservatif masculin", 30, 0, true), PRESERVATIF_FEMININ("Préservatif féminin", 30, 0, true),
        MAMA("Allaitement maternel exclusif (MAMA)", 42, 0, false), COLLIER("Méthode des jours fixes (collier)", 90, 0, false),
        CONTRACEPTION_URGENCE("Contraception d’urgence", 0, 0, false), LIGATURE("Ligature des trompes", 7, 0, false),
        AUCUNE("Aucune méthode", 0, 0, false);

        public final String libelle;
        /** Jours avant le prochain rendez-vous (par unité pour les méthodes comptées), 0 = pas de rendez-vous automatique. */
        public final int jours;
        /** Années d'efficacité des méthodes de longue durée, 0 sinon. */
        public final int annees;
        /** Le rendez-vous dépend du nombre de plaquettes ou d'unités remises. */
        public final boolean parUnite;

        Methode(String libelle, int jours, int annees, boolean parUnite) {
            this.libelle = libelle;
            this.jours = jours;
            this.annees = annees;
            this.parUnite = parUnite;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "grossesse_id")
    private Grossesse grossesse;
    @Column(nullable = false)
    private LocalDate faiteLe;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private Methode methode;
    private Integer quantite;
    private Double poids;
    private Integer tensionSystolique;
    private Integer tensionDiastolique;
    private LocalDate prochainRendezVous;
    private LocalDate retraitPrevu;
    @Column(length = 300)
    private String effetsSecondaires;
    @Column(length = 1000)
    private String observations;
    private Long auteur;
    @Column(length = 120)
    private String auteurNom;
    private Instant creeLe;
    private Instant annuleLe;
    @Column(length = 300)
    private String motifAnnulation;

    ConsultationPf(Patient patient, Long auteur, String auteurNom) {
        this.patient = patient;
        this.auteur = auteur;
        this.auteurNom = auteurNom;
        this.creeLe = Instant.now();
    }

    void renseigner(Grossesse grossesse, LocalDate faiteLe, Type type, Methode methode, Integer quantite, Double poids, Integer systolique,
                    Integer diastolique, LocalDate prochainRendezVous, LocalDate retraitPrevu, String effetsSecondaires, String observations) {
        this.grossesse = grossesse;
        this.faiteLe = faiteLe;
        this.type = type;
        this.methode = methode;
        this.quantite = quantite;
        this.poids = poids;
        this.tensionSystolique = systolique;
        this.tensionDiastolique = diastolique;
        this.prochainRendezVous = prochainRendezVous;
        this.retraitPrevu = retraitPrevu;
        this.effetsSecondaires = effetsSecondaires;
        this.observations = observations;
    }

    public boolean annulee() { return annuleLe != null; }

    void annuler(String motif) {
        this.annuleLe = Instant.now();
        this.motifAnnulation = motif;
    }
}
