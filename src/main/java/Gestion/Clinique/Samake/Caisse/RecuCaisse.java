package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.ReglementFacture;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Un passage du patient à la caisse : un seul reçu pour tout ce qu'il règle en une fois (consultation, analyses,
 * médicaments, séjour, séances…). Chaque ligne pointe vers le règlement enregistré dans le service concerné.
 */
@Entity
@Table(name = "recu_caisse", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "reference_saisie"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecuCaisse extends StructureEntity implements Gestion.Clinique.Samake.Numerotation.NumeroAnnuel {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** Numéro propre à la structure : c’est lui qu’on montre et qu’on imprime, jamais l’identifiant. */
    @Gestion.Clinique.Samake.Numerotation.NumeroStructure(Gestion.Clinique.Samake.Numerotation.GenreNumero.RECU)
    @Column(name = "numero", nullable = false, updatable = false)
    private Long numero;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    @Column(name = "reference_saisie", nullable = false, length = 36)
    private String referenceSaisie;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReglementFacture.Mode mode;
    @Column(name = "reference_externe", length = 80)
    private String referenceExterne;
    /** Moyen précis choisi (« Orange Money », « Wave »…) parmi ceux de la structure ; null : famille par défaut. */
    /** Session de caisse du caissier au moment de l'encaissement (clôture et contrôle des écarts). */
    @Column(name = "session_id")
    @lombok.Setter
    private Long sessionId;
    @Column(name = "mode_libelle", length = 60)
    @lombok.Setter
    private String modeLibelle;
    private long total;
    /** Somme remise en espèces (pour la monnaie rendue), facultative. */
    private Long remis;
    @Column(nullable = false)
    private Instant emisLe;
    private Long caissierId;
    @Column(length = 120)
    private String caissierNom;
    private Instant annuleLe;
    private Long annulePar;
    @Column(length = 300)
    private String motifAnnulation;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "recu_caisse_ligne", joinColumns = @JoinColumn(name = "recu_id"))
    @OrderColumn(name = "position")
    private List<Ligne> lignes = new ArrayList<>();
    /** Détail de chaque ligne (actes, analyses, médicaments…), figé au moment du paiement. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "recu_caisse_detail", joinColumns = @JoinColumn(name = "recu_id"))
    @OrderColumn(name = "position")
    @org.hibernate.annotations.Fetch(org.hibernate.annotations.FetchMode.SUBSELECT)
    private List<Detail> details = new ArrayList<>();

    public RecuCaisse(Patient patient, String referenceSaisie, ReglementFacture.Mode mode, String referenceExterne, Long remis,
                      Long caissierId, String caissierNom) {
        this.patient = patient;
        this.referenceSaisie = referenceSaisie;
        this.mode = mode;
        this.referenceExterne = referenceExterne;
        this.remis = remis;
        this.caissierId = caissierId;
        this.caissierNom = caissierNom;
        this.emisLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }

    public void ajouter(Ligne ligne) {
        lignes.add(ligne);
        total += ligne.getMontant();
    }

    public void detailler(Detail detail) {
        if (details.size() < 500) details.add(detail);
    }

    public void annuler(Long caissierId, String motif) {
        this.annuleLe = Instant.now();
        this.annulePar = caissierId;
        this.motifAnnulation = motif;
    }

    @Override
    public int anneeNumero() { return emisLe.atZone(java.time.ZoneId.of("Africa/Bamako")).getYear(); }

    public String numero() {
        return "RC-" + anneeNumero() + "-" + String.format("%05d", numero);
    }

    @Embeddable
    @Getter
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    public static class Ligne {
        @Enumerated(EnumType.STRING)
        @Column(nullable = false, length = 20)
        private SourceDu source;
        @Column(name = "source_id", nullable = false)
        private Long sourceId;
        @Column(name = "reglement_id")
        private Long reglementId;
        @Column(nullable = false, length = 160)
        private String libelle;
        private long montant;
        private long resteApres;
        /** Montant total de la prestation, part de l'assurance et déjà payé avant ce reçu (null sur les anciens reçus). */
        private Long totalPrestation;
        private Long partAssureur;
        private Long dejaPaye;

        public Ligne(SourceDu source, Long sourceId, Long reglementId, String libelle, long montant, long resteApres) {
            this(source, sourceId, reglementId, libelle, montant, resteApres, null, null, null);
        }

        public Ligne(SourceDu source, Long sourceId, Long reglementId, String libelle, long montant, long resteApres,
                     Long totalPrestation, Long partAssureur, Long dejaPaye) {
            this.source = source;
            this.sourceId = sourceId;
            this.reglementId = reglementId;
            this.libelle = libelle;
            this.montant = montant;
            this.resteApres = resteApres;
            this.totalPrestation = totalPrestation;
            this.partAssureur = partAssureur;
            this.dejaPaye = dejaPaye;
        }
    }

    @Embeddable
    @Getter
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    public static class Detail {
        /** Position de la ligne du reçu à laquelle ce détail appartient. */
        private int ligne;
        @Column(nullable = false, length = 200)
        private String libelle;
        private Integer quantite;
        private Long prixUnitaire;
        private long montant;
        /** Part de cet élément qui restait à payer au moment du reçu : 0 s'il était déjà réglé (null sur les anciens reçus). */
        @Column(name = "a_payer")
        private Long aPayer;

        public Detail(int ligne, String libelle, Integer quantite, Long prixUnitaire, long montant, Long aPayer) {
            this.ligne = ligne;
            this.libelle = libelle == null ? "—" : libelle.length() > 200 ? libelle.substring(0, 200) : libelle;
            this.quantite = quantite;
            this.prixUnitaire = prixUnitaire;
            this.montant = montant;
            this.aPayer = aPayer;
        }
    }
}
