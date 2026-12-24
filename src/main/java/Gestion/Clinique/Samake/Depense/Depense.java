package Gestion.Clinique.Samake.Depense;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Une dépense de la structure, de la demande au paiement : À VALIDER → VALIDÉE → PAYÉE (ou REJETÉE, ANNULÉE).
 * Le demandeur, le validateur et celui qui paie sont tracés, avec la pièce justificative.
 */
@Entity
@Table(name = "depense")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Depense extends StructureEntity implements Gestion.Clinique.Samake.Numerotation.NumeroAnnuel {
    public enum Statut { A_VALIDER, VALIDEE, PAYEE, REJETEE, ANNULEE }
    public enum ModePaiement { ESPECES, MOBILE_MONEY, CHEQUE, VIREMENT, CARTE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** Numéro propre à la structure : c’est lui qu’on montre et qu’on imprime, jamais l’identifiant. */
    @Gestion.Clinique.Samake.Numerotation.NumeroStructure(Gestion.Clinique.Samake.Numerotation.GenreNumero.DEPENSE)
    @Column(name = "numero", nullable = false, updatable = false)
    private Long numero;
    @Column(nullable = false)
    private LocalDate dateDepense;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "categorie_id", nullable = false)
    private CategorieDepense categorie;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fournisseur_id")
    private Fournisseur fournisseur;
    /** Bénéficiaire occasionnel quand il n'y a pas de fiche fournisseur. */
    @Column(length = 120)
    private String beneficiaire;
    @Column(nullable = false, length = 200)
    private String libelle;
    private long montant;
    /** Service qui consomme la dépense (centre de coût) : LABORATOIRE, PHARMACIE… ou GENERAL. */
    @Column(nullable = false, length = 30)
    private String service;
    /** Numéro de la facture ou du bon du fournisseur. */
    @Column(length = 60)
    private String pieceReference;
    @Column(length = 500)
    private String note;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut;
    private Long demandeurId;
    @Column(length = 120)
    private String demandeurNom;
    @Column(nullable = false)
    private Instant creeLe;
    private Long validePar;
    @Column(length = 120)
    private String valideParNom;
    private Instant valideLe;
    @Column(length = 300)
    private String motifRejet;
    private Long payePar;
    @Column(length = 120)
    private String payeParNom;
    private Instant payeLe;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ModePaiement modePaiement;
    @Column(length = 80)
    private String referencePaiement;
    private Instant annuleLe;
    @Column(length = 300)
    private String motifAnnulation;
    private Long recurrenceId;
    @Column(length = 12)
    private String periode;
    @Column(length = 160)
    private String justificatifNom;
    @Column(length = 40)
    private String justificatifType;

    public Depense(Long demandeurId, String demandeurNom) {
        this.demandeurId = demandeurId;
        this.demandeurNom = demandeurNom;
        this.creeLe = Instant.now();
        this.statut = Statut.A_VALIDER;
    }

    public void renseigner(LocalDate date, CategorieDepense categorie, Fournisseur fournisseur, String beneficiaire, String libelle,
                           long montant, String service, String pieceReference, String note) {
        this.dateDepense = date;
        this.categorie = categorie;
        this.fournisseur = fournisseur;
        this.beneficiaire = beneficiaire;
        this.libelle = libelle;
        this.montant = montant;
        this.service = service;
        this.pieceReference = pieceReference;
        this.note = note;
    }

    public void soumettre() { this.statut = Statut.A_VALIDER; this.motifRejet = null; this.validePar = null; this.valideParNom = null; this.valideLe = null; }

    public void valider(Long auteur, String nom) {
        this.statut = Statut.VALIDEE;
        this.validePar = auteur;
        this.valideParNom = nom;
        this.valideLe = Instant.now();
        this.motifRejet = null;
    }

    public void rejeter(Long auteur, String nom, String motif) {
        this.statut = Statut.REJETEE;
        this.validePar = auteur;
        this.valideParNom = nom;
        this.valideLe = Instant.now();
        this.motifRejet = motif;
    }

    public void payer(Long auteur, String nom, ModePaiement mode, String reference) {
        this.statut = Statut.PAYEE;
        this.payePar = auteur;
        this.payeParNom = nom;
        this.payeLe = Instant.now();
        this.modePaiement = mode;
        this.referencePaiement = reference;
    }

    public void annuler(String motif) {
        this.statut = Statut.ANNULEE;
        this.annuleLe = Instant.now();
        this.motifAnnulation = motif;
    }

    public void recurrence(Long recurrenceId, String periode) {
        this.recurrenceId = recurrenceId;
        this.periode = periode;
    }

    public void joindre(String nom, String type) {
        this.justificatifNom = nom;
        this.justificatifType = type;
    }

    @Override
    public int anneeNumero() { return creeLe.atZone(java.time.ZoneId.of("Africa/Bamako")).getYear(); }

    public String numero() {
        return "DEP-" + anneeNumero() + "-" + String.format("%05d", numero);
    }
}
