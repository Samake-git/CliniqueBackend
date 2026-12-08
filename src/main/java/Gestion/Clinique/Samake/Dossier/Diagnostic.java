package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.Consultation;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/** Diagnostic codé CIM-10, posé lors d'une consultation ou directement dans le dossier. */
@Entity
@Table(name = "dossier_diagnostic", indexes = {
    @Index(name = "ix_dossier_diagnostic_patient", columnList = "patient_id"),
    @Index(name = "ix_dossier_diagnostic_code", columnList = "code")})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Diagnostic extends StructureEntity {
    public enum Rang { PRINCIPAL, SECONDAIRE }
    public enum Certitude { SUSPECTE, CONFIRME }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "consultation_id")
    private Consultation consultation;
    @Column(nullable = false, length = 10)
    private String code;
    @Column(nullable = false, length = 255)
    private String libelle;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Rang rang;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Certitude certitude;
    @Column(nullable = false)
    private LocalDate dateDiagnostic;
    @Column(length = 500)
    private String note;
    @Column(nullable = false)
    private boolean annule;
    @Column(length = 300)
    private String motifAnnulation;
    private Instant dateConfirmation;
    @Embedded
    private Trace trace;

    Diagnostic(Patient patient, Consultation consultation, Cim10 code, Rang rang, Certitude certitude,
               LocalDate dateDiagnostic, String note, Trace trace) {
        this.patient = patient;
        this.consultation = consultation;
        this.code = code.getCode();
        this.libelle = code.getLibelle();
        this.rang = rang;
        this.certitude = certitude;
        this.dateDiagnostic = dateDiagnostic;
        this.note = note;
        this.trace = trace;
    }

    void confirmer() {
        this.certitude = Certitude.CONFIRME;
        this.dateConfirmation = Instant.now();
    }

    void annuler(String motif) {
        this.annule = true;
        this.motifAnnulation = motif;
    }
}
