package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Allergie connue du patient. Une allergie retirée reste visible dans l'historique, avec son motif. */
@Entity
@Table(name = "dossier_allergie", indexes = @Index(name = "ix_dossier_allergie_patient", columnList = "patient_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Allergie extends StructureEntity {
    public enum Categorie { MEDICAMENT, ALIMENT, ENVIRONNEMENT, AUTRE }
    public enum Severite { LEGERE, MODEREE, SEVERE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    @Column(nullable = false, length = 150)
    private String agent;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Categorie categorie;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Severite severite;
    @Column(length = 300)
    private String reaction;
    @Column(nullable = false)
    private boolean active = true;
    @Column(length = 300)
    private String motifRetrait;
    private Instant dateRetrait;
    @Embedded
    private Trace trace;

    Allergie(Patient patient, String agent, Categorie categorie, Severite severite, String reaction, Trace trace) {
        this.patient = patient;
        this.agent = agent;
        this.categorie = categorie;
        this.severite = severite;
        this.reaction = reaction;
        this.trace = trace;
    }

    void retirer(String motif) {
        this.active = false;
        this.motifRetrait = motif;
        this.dateRetrait = Instant.now();
    }
}
