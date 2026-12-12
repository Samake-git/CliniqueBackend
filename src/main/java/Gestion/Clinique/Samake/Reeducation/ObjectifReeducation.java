package Gestion.Clinique.Samake.Reeducation;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Objectif de rééducation fixé avec le patient : formulé de façon mesurable, rattaché si possible à une catégorie de la CIF
 * (problème de départ et niveau visé) et évalué à l'échéance sur l'échelle d'atteinte des objectifs (GAS, de -2 à +2).
 */
@Entity
@Table(name = "objectif_reeducation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ObjectifReeducation extends StructureEntity {

    public enum Statut {
        EN_COURS("En cours"), ATTEINT("Atteint"), PARTIELLEMENT_ATTEINT("Partiellement atteint"), NON_ATTEINT("Non atteint"),
        ABANDONNE("Abandonné");

        public final String libelle;

        Statut(String libelle) { this.libelle = libelle; }
    }

    public enum Horizon { COURT_TERME, MOYEN_TERME, LONG_TERME }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "programme_id", nullable = false)
    private ProgrammeReeducation programme;
    @Column(nullable = false, length = 300)
    private String libelle;
    @Column(name = "code_cif", length = 10)
    private String codeCif;
    private Integer qualificatifInitial;
    private Integer qualificatifCible;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Horizon horizon;
    private LocalDate echeance;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Statut statut;
    /** Score GAS à l'évaluation : -2 bien en dessous, 0 attendu, +2 bien au-dessus. */
    private Integer gas;
    private Integer qualificatifAtteint;
    private LocalDate evalueLe;
    @Column(length = 500)
    private String commentaire;
    private Instant creeLe;
    private Long creePar;
    @Version
    private Long version;

    ObjectifReeducation(ProgrammeReeducation programme, Long auteur) {
        this.programme = programme;
        this.statut = Statut.EN_COURS;
        this.creeLe = Instant.now();
        this.creePar = auteur;
    }

    void renseigner(String libelle, String codeCif, Integer qualificatifInitial, Integer qualificatifCible, Horizon horizon, LocalDate echeance) {
        this.libelle = libelle;
        this.codeCif = codeCif;
        this.qualificatifInitial = qualificatifInitial;
        this.qualificatifCible = qualificatifCible;
        this.horizon = horizon;
        this.echeance = echeance;
    }

    void evaluer(int gas, Integer qualificatifAtteint, String commentaire, LocalDate jour) {
        this.gas = gas;
        this.qualificatifAtteint = qualificatifAtteint;
        this.commentaire = commentaire;
        this.evalueLe = jour;
        this.statut = gas >= 0 ? Statut.ATTEINT : gas == -1 ? Statut.PARTIELLEMENT_ATTEINT : Statut.NON_ATTEINT;
    }

    void abandonner(String motif, LocalDate jour) {
        this.statut = Statut.ABANDONNE;
        this.commentaire = motif;
        this.evalueLe = jour;
        this.gas = null;
    }

    void rouvrir() {
        this.statut = Statut.EN_COURS;
        this.gas = null;
        this.qualificatifAtteint = null;
        this.evalueLe = null;
    }
}
