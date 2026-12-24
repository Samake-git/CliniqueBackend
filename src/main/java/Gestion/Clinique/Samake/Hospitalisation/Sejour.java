package Gestion.Clinique.Samake.Hospitalisation;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import java.time.Instant;
import java.time.LocalDate;

/** Séjour hospitalier d'un patient, de l'admission à la sortie. */
@Entity
@Table(name = "sejour_hospitalisation", indexes = {
        @Index(name = "ix_sejour_en_cours", columnList = "tenant_id, sortie_le"),
        @Index(name = "ix_sejour_patient", columnList = "patient_id")})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Sejour extends StructureEntity {
    public enum ModeSortie { DOMICILE, TRANSFERT_EXTERNE, CONTRE_AVIS_MEDICAL, DECES }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** Numéro propre à la structure : c’est lui qu’on montre et qu’on imprime, jamais l’identifiant. */
    @Gestion.Clinique.Samake.Numerotation.NumeroStructure(Gestion.Clinique.Samake.Numerotation.GenreNumero.SEJOUR)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "numero", nullable = false, updatable = false)
    private Long numero;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    /** Lit occupé actuellement (ou au moment de la sortie). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lit_id", nullable = false)
    private Lit lit;
    @Column(nullable = false, length = 300)
    private String motif;
    /** Nom affiché et imprimé ; garde ce qui a été saisi avant la liste des médecins, ou un médecin extérieur. */
    @Column(length = 160)
    private String medecinReferent;
    @Column(name = "medecin_id")
    private Long medecinId;
    @Column(name = "entree_le", nullable = false)
    private Instant entreeLe;
    private LocalDate sortiePrevue;
    private Long admisPar;
    @Column(name = "sortie_le")
    private Instant sortieLe;
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private ModeSortie modeSortie;
    @Column(length = 2000)
    private String resumeSortie;
    private Long sortiPar;

    public Sejour(Patient patient, Lit lit, String motif, String medecinReferent, LocalDate sortiePrevue, Long admisPar) {
        this.patient = patient;
        this.lit = lit;
        this.motif = motif;
        this.medecinReferent = medecinReferent;
        this.sortiePrevue = sortiePrevue;
        this.admisPar = admisPar;
        this.entreeLe = Instant.now();
    }

    public void corriger(String motif, String medecinReferent, Long medecinId, LocalDate sortiePrevue) {
        this.motif = motif;
        this.sortiePrevue = sortiePrevue;
        confier(medecinReferent, medecinId);
    }

    public void confier(String medecinReferent, Long medecinId) {
        this.medecinReferent = medecinReferent;
        this.medecinId = medecinId;
    }

    /** Sortie prévue dépassée alors que le patient est toujours là. */
    public boolean sortieDepassee(LocalDate jour) { return enCours() && sortiePrevue != null && sortiePrevue.isBefore(jour); }

    public boolean enCours() { return sortieLe == null; }

    public void deplacer(Lit lit) { this.lit = lit; }

    public void sortir(ModeSortie mode, String resume, Long auteur) {
        this.modeSortie = mode;
        this.resumeSortie = resume;
        this.sortiPar = auteur;
        this.sortieLe = Instant.now();
    }
}
