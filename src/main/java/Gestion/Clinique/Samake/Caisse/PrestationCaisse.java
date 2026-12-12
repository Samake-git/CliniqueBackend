package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Ce qu'un service a fait et que le patient doit payer à la caisse (CPN, accouchement…). Le service la crée, seule la
 * caisse l'encaisse. {@code source} identifie l'acte d'origine (par exemple « cpn-12 ») : un acte ne crée qu'une dette.
 */
@Entity
@Table(name = "prestation_caisse", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "source"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PrestationCaisse extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ActeTarife acte;
    @Column(nullable = false, length = 60)
    private String source;
    @Column(nullable = false, length = 160)
    private String libelle;
    private long montant;
    @Column(nullable = false)
    private Instant creeLe;
    private Long creePar;
    private Instant annuleLe;
    @Column(length = 300)
    private String motifAnnulation;

    public PrestationCaisse(Patient patient, ActeTarife acte, String source, String libelle, long montant, Long auteur) {
        this.patient = patient;
        this.acte = acte;
        this.source = source;
        this.libelle = libelle;
        this.montant = montant;
        this.creePar = auteur;
        this.creeLe = Instant.now();
    }

    public void requalifier(ActeTarife acte, String libelle, long montant) {
        this.acte = acte;
        this.libelle = libelle;
        this.montant = montant;
        this.annuleLe = null;
        this.motifAnnulation = null;
    }

    public void annuler(String motif) {
        this.annuleLe = Instant.now();
        this.motifAnnulation = motif;
    }

    public boolean annulee() { return annuleLe != null; }
}
