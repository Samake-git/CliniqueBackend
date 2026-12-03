package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Antécédent du patient : médical, chirurgical, obstétrical, familial, mode de vie,
 * ou traitement au long cours. Un antécédent retiré reste dans l'historique.
 */
@Entity
@Table(name = "dossier_antecedent", indexes = @Index(name = "ix_dossier_antecedent_patient", columnList = "patient_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Antecedent extends StructureEntity {
    public enum Categorie { MEDICAL, CHIRURGICAL, OBSTETRICAL, FAMILIAL, MODE_DE_VIE, TRAITEMENT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Categorie categorie;
    @Column(nullable = false, length = 200)
    private String libelle;
    /** Code CIM-10 facultatif, quand l'antécédent correspond à une maladie codée. */
    @Column(length = 10)
    private String codeCim10;
    /** Depuis quand : année, âge ou période libre (« 2019 », « enfance »…). */
    @Column(length = 40)
    private String depuis;
    @Column(length = 500)
    private String precisions;
    @Column(nullable = false)
    private boolean actif = true;
    @Column(length = 300)
    private String motifRetrait;
    private Instant dateRetrait;
    @Embedded
    private Trace trace;

    Antecedent(Patient patient, Categorie categorie, String libelle, String codeCim10, String depuis,
               String precisions, Trace trace) {
        this.patient = patient;
        this.categorie = categorie;
        this.libelle = libelle;
        this.codeCim10 = codeCim10;
        this.depuis = depuis;
        this.precisions = precisions;
        this.trace = trace;
    }

    void retirer(String motif) {
        this.actif = false;
        this.motifRetrait = motif;
        this.dateRetrait = Instant.now();
    }
}
