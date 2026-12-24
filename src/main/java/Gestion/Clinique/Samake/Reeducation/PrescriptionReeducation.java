package Gestion.Clinique.Samake.Reeducation;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Prescription de rééducation faite par un médecin (médecine physique et réadaptation, orthopédiste, neurologue, généraliste…)
 * depuis sa consultation. Elle arrive dans la file « à accueillir » du centre de kinésithérapie, qui ouvre le programme
 * pré-rempli, ou la refuse avec un motif que le médecin voit.
 */
@Entity
@Table(name = "prescription_reeducation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PrescriptionReeducation extends StructureEntity {

    public enum Statut { EN_ATTENTE, ACCUEILLIE, REFUSEE, ANNULEE }

    public enum Priorite { ROUTINE, PRIORITAIRE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    private Long consultationId;
    private Long prescripteurId;
    @Column(length = 120)
    private String prescripteurNom;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ProgrammeReeducation.Specialite specialite;
    @Column(name = "diagnostic_code", length = 10)
    private String diagnosticCode;
    @Column(name = "diagnostic_libelle", length = 255)
    private String diagnosticLibelle;
    @Column(nullable = false, length = 300)
    private String indication;
    @Column(name = "zone_corps", length = 80)
    private String zone;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ProgrammeReeducation.Cote cote;
    private Integer seances;
    private Integer seancesParSemaine;
    /** Techniques souhaitées par le prescripteur, codes séparés par des virgules. */
    @Column(length = 400)
    private String techniques;
    @Column(length = 1000)
    private String objectifs;
    /** Précautions et contre-indications : charge autorisée, mouvements interdits, surveillance tensionnelle… */
    @Column(length = 500)
    private String precautions;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Priorite priorite;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut;
    private Long programmeId;
    @Column(length = 300)
    private String motifRefus;
    private Instant traiteeLe;
    private Long traiteePar;
    @Column(nullable = false)
    private Instant creeLe;
    @Version
    private Long version;

    PrescriptionReeducation(Patient patient, Long consultationId, Long prescripteurId, String prescripteurNom) {
        this.patient = patient;
        this.consultationId = consultationId;
        this.prescripteurId = prescripteurId;
        this.prescripteurNom = prescripteurNom;
        this.statut = Statut.EN_ATTENTE;
        this.creeLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }

    void renseigner(ProgrammeReeducation.Specialite specialite, String diagnosticCode, String diagnosticLibelle, String indication, String zone,
                    ProgrammeReeducation.Cote cote, Integer seances, Integer seancesParSemaine, String techniques, String objectifs,
                    String precautions, Priorite priorite) {
        this.specialite = specialite;
        this.diagnosticCode = diagnosticCode;
        this.diagnosticLibelle = diagnosticLibelle;
        this.indication = indication;
        this.zone = zone;
        this.cote = cote;
        this.seances = seances;
        this.seancesParSemaine = seancesParSemaine;
        this.techniques = techniques;
        this.objectifs = objectifs;
        this.precautions = precautions;
        this.priorite = priorite;
    }

    void accueillir(Long programmeId, Long auteur) {
        this.statut = Statut.ACCUEILLIE;
        this.programmeId = programmeId;
        this.traiteeLe = Instant.now();
        this.traiteePar = auteur;
    }

    void refuser(Statut statut, String motif, Long auteur) {
        this.statut = statut;
        this.motifRefus = motif;
        this.traiteeLe = Instant.now();
        this.traiteePar = auteur;
    }
}
