package Gestion.Clinique.Samake.Reeducation;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDateTime;

/** Séance d'un programme : planifiée, puis réalisée (techniques, douleur avant et après, observations), manquée ou annulée. */
@Entity
@Table(name = "seance_reeducation", indexes = @Index(name = "idx_seance_reeducation_debut", columnList = "debut"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SeanceReeducation extends StructureEntity {

    public enum Statut { PLANIFIEE, REALISEE, ABSENT, ANNULEE }

    public enum Technique {
        MASSAGE("Massage"), MOBILISATION("Mobilisation articulaire"), RENFORCEMENT("Renforcement musculaire"), ETIREMENTS("Étirements"),
        REEDUCATION_MARCHE("Rééducation à la marche"), EQUILIBRE("Équilibre et proprioception"), ELECTROTHERAPIE("Électrothérapie (TENS)"),
        ULTRASONS("Ultrasons"), ONDES_CHOC("Ondes de choc"), THERMOTHERAPIE("Chaleur (thermothérapie)"), CRYOTHERAPIE("Froid (cryothérapie)"),
        KINE_RESPIRATOIRE("Kinésithérapie respiratoire"), DRAINAGE_LYMPHATIQUE("Drainage lymphatique"), BALNEOTHERAPIE("Balnéothérapie"),
        TAPING("Taping"), PERINEALE("Rééducation périnéale"), ERGOTHERAPIE("Ergothérapie"), ORTHOPHONIE("Orthophonie"),
        PSYCHOMOTRICITE("Psychomotricité");

        public final String libelle;

        Technique(String libelle) { this.libelle = libelle; }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "programme_id", nullable = false)
    private ProgrammeReeducation programme;
    @Column(nullable = false)
    private LocalDateTime debut;
    private Integer dureeMinutes;
    private Long therapeuteId;
    @Column(length = 120)
    private String therapeuteNom;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut;
    @Column(length = 400)
    private String techniques;
    private Integer douleurAvant;
    private Integer douleurApres;
    @Column(length = 1000)
    private String observations;
    @Column(length = 500)
    private String exercicesDomicile;
    /** Tarif figé quand la séance est réalisée (facturation à la séance), zéro au forfait. */
    private Long tarif;
    private Instant realiseeLe;
    private Long realiseePar;
    @Column(length = 300)
    private String motifAnnulation;
    private Instant annuleeLe;
    private Long annuleePar;
    private Instant creeLe;
    @Version
    private Long version;

    public SeanceReeducation(ProgrammeReeducation programme, LocalDateTime debut, int dureeMinutes, Long therapeuteId, String therapeuteNom) {
        this.programme = programme;
        this.debut = debut;
        this.dureeMinutes = dureeMinutes;
        this.therapeuteId = therapeuteId;
        this.therapeuteNom = therapeuteNom;
        this.statut = Statut.PLANIFIEE;
        this.creeLe = Instant.now();
    }

    void realiser(String techniques, Integer douleurAvant, Integer douleurApres, String observations, String exercices, long tarif,
                  Long auteur, Long therapeuteId, String therapeuteNom) {
        this.statut = Statut.REALISEE;
        this.techniques = techniques;
        this.douleurAvant = douleurAvant;
        this.douleurApres = douleurApres;
        this.observations = observations;
        this.exercicesDomicile = exercices;
        this.tarif = tarif;
        this.realiseeLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
        this.realiseePar = auteur;
        if (therapeuteId != null) {
            this.therapeuteId = therapeuteId;
            this.therapeuteNom = therapeuteNom;
        }
    }

    void absent(String motif) {
        this.statut = Statut.ABSENT;
        this.motifAnnulation = motif;
    }

    void annuler(String motif, Long auteur) {
        this.statut = Statut.ANNULEE;
        this.motifAnnulation = motif;
        this.annuleeLe = Instant.now();
        this.annuleePar = auteur;
        this.tarif = null;
    }

    void deplacer(LocalDateTime debut, int dureeMinutes, Long therapeuteId, String therapeuteNom) {
        this.debut = debut;
        this.dureeMinutes = dureeMinutes;
        this.therapeuteId = therapeuteId;
        this.therapeuteNom = therapeuteNom;
    }

    public LocalDateTime fin() { return debut.plusMinutes(dureeMinutes == null ? 45 : dureeMinutes); }

    public boolean occupe() { return statut == Statut.PLANIFIEE || statut == Statut.REALISEE; }

    public long montant() { return statut == Statut.REALISEE && tarif != null ? tarif : 0; }
}
