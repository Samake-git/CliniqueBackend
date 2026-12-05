package Gestion.Clinique.Samake.Reeducation;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Programme de rééducation d'un patient : l'indication, les objectifs, le nombre de séances prescrit, le kinésithérapeute
 * référent et le tarif (à la séance ou au forfait). Les séances, bilans et règlements s'y rattachent.
 */
@Entity
@Table(name = "programme_reeducation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProgrammeReeducation extends StructureEntity {

    public enum Specialite {
        ORTHOPEDIQUE("Orthopédie et traumatologie"), NEUROLOGIQUE("Neurologie (AVC, paralysies)"), RHUMATOLOGIQUE("Rhumatologie (lombalgies, arthrose)"),
        RESPIRATOIRE("Respiratoire"), PEDIATRIQUE("Pédiatrie (retard moteur, IMC)"), SPORTIVE("Sport"), GERIATRIQUE("Gériatrie (chutes, autonomie)"),
        POST_OPERATOIRE("Post-opératoire"), PERINEALE("Périnéale (post-partum)"), AUTRE("Autre");

        public final String libelle;

        Specialite(String libelle) { this.libelle = libelle; }
    }

    public enum Facturation { A_LA_SEANCE, FORFAIT }

    public enum Statut { EN_COURS, SUSPENDU, TERMINE, ABANDONNE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Specialite specialite;
    @Column(nullable = false, length = 300)
    private String indication;
    @Column(name = "zone_corps", length = 80)
    private String zone;
    @Column(length = 120)
    private String prescripteur;
    private Boolean prescriptionRecue;
    private LocalDate datePrescription;
    private Long therapeuteId;
    @Column(length = 120)
    private String therapeuteNom;
    @Column(length = 1000)
    private String objectifs;
    private Integer seancesPrevues;
    private Integer seancesParSemaine;
    private Integer dureeSeanceMinutes;
    private Long tarifSeance;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Facturation facturation;
    private Long montantForfait;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut;
    private LocalDate dateDebut;
    private LocalDate dateFin;
    @Column(length = 300)
    private String motifStatut;
    @Column(length = 1000)
    private String conclusion;
    private Instant creeLe;
    private Long creePar;
    @Version
    private Long version;

    public ProgrammeReeducation(Patient patient, Long auteur) {
        this.patient = patient;
        this.creePar = auteur;
        this.creeLe = Instant.now();
        this.statut = Statut.EN_COURS;
    }

    void renseigner(Specialite specialite, String indication, String zone, String prescripteur, boolean prescriptionRecue,
                    LocalDate datePrescription, Long therapeuteId, String therapeuteNom, String objectifs, int seancesPrevues,
                    int seancesParSemaine, int dureeSeanceMinutes, long tarifSeance, Facturation facturation, Long montantForfait,
                    LocalDate dateDebut) {
        this.specialite = specialite;
        this.indication = indication;
        this.zone = zone;
        this.prescripteur = prescripteur;
        this.prescriptionRecue = prescriptionRecue;
        this.datePrescription = datePrescription;
        this.therapeuteId = therapeuteId;
        this.therapeuteNom = therapeuteNom;
        this.objectifs = objectifs;
        this.seancesPrevues = seancesPrevues;
        this.seancesParSemaine = seancesParSemaine;
        this.dureeSeanceMinutes = dureeSeanceMinutes;
        this.tarifSeance = tarifSeance;
        this.facturation = facturation;
        this.montantForfait = facturation == Facturation.FORFAIT ? montantForfait : null;
        this.dateDebut = dateDebut;
    }

    void changerStatut(Statut statut, String motif, String conclusion, LocalDate jour) {
        this.statut = statut;
        this.motifStatut = motif;
        if (conclusion != null) this.conclusion = conclusion;
        this.dateFin = statut == Statut.TERMINE || statut == Statut.ABANDONNE ? jour : null;
    }

    public boolean actif() { return statut == Statut.EN_COURS; }

    public boolean clos() { return statut == Statut.TERMINE || statut == Statut.ABANDONNE; }

    public Facturation facturationEffective() { return facturation == null ? Facturation.A_LA_SEANCE : facturation; }

    public long tarif() { return tarifSeance == null ? 0 : tarifSeance; }

    public int prevues() { return seancesPrevues == null ? 0 : seancesPrevues; }

    public int duree() { return dureeSeanceMinutes == null ? 45 : dureeSeanceMinutes; }
}
