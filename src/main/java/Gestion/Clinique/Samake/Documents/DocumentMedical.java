package Gestion.Clinique.Samake.Documents;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import Gestion.Clinique.Samake.Model.Utilisateur;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/** Pièce signée par un médecin et remise au patient. Elle ne se modifie pas : on l'annule et on en refait une. */
@Entity
@Table(name = "document_medical", indexes = @Index(name = "ix_document_medical_patient", columnList = "patient_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DocumentMedical extends StructureEntity {
    public enum Type {
        CERTIFICAT_MEDICAL("Certificat médical"), ARRET_TRAVAIL("Certificat de repos médical"), APTITUDE("Certificat d’aptitude"),
        PRESENCE("Attestation de présence"), REFERENCE("Lettre de référence");

        private final String libelle;
        Type(String libelle) { this.libelle = libelle; }
        public String libelle() { return libelle; }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** Numéro propre à la structure : c’est lui qu’on montre et qu’on imprime, jamais l’identifiant. */
    @Gestion.Clinique.Samake.Numerotation.NumeroStructure(Gestion.Clinique.Samake.Numerotation.GenreNumero.DOCUMENT)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "numero", nullable = false, updatable = false)
    private Long numero;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Type type;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medecin_id", nullable = false)
    private Utilisateur medecin;
    @Column(name = "consultation_id")
    private Integer consultationId;
    /** Confrère, service ou établissement à qui la lettre s'adresse. */
    @Column(length = 200)
    private String destinataire;
    @Column(nullable = false, length = 4000)
    private String texte;
    /** Repos médical : premier jour et nombre de jours. */
    private LocalDate debut;
    private Integer jours;
    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;
    @Column(name = "annule_le")
    private Instant annuleLe;
    @Column(name = "motif_annulation", length = 300)
    private String motifAnnulation;

    DocumentMedical(Type type, Patient patient, Utilisateur medecin, Integer consultationId, String destinataire, String texte,
                    LocalDate debut, Integer jours) {
        this.type = type;
        this.patient = patient;
        this.medecin = medecin;
        this.consultationId = consultationId;
        this.destinataire = destinataire;
        this.texte = texte;
        this.debut = debut;
        this.jours = jours;
        this.creeLe = Instant.now();
    }

    void annuler(String motif) {
        this.annuleLe = Instant.now();
        this.motifAnnulation = motif;
    }
}
