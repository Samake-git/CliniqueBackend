package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.ModuleStructure;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Réponses JSON du module d'abonnement (jamais les entités elles-mêmes). */
public final class Vues {
    private Vues() {}

    public enum EtatAbonnement { ACTIF, A_RENOUVELER, EXPIRE, SUSPENDU, SANS_ECHEANCE, SANS_MODULE }

    public enum StatutModule { ACTIF, RESILIATION_PROGRAMMEE, ACTIVATION_EN_ATTENTE, DISPONIBLE, TARIF_A_DEFINIR }

    public record Module(ModuleStructure code, String libelle, String description, Long tarifMensuel,
                         StatutModule statut, LocalDate dateEffet, Long demandeId, Long factureId, Usage usage) {}

    /** Tarif à l'usage d'un module : prix par unité au-delà des unités incluses chaque mois. */
    public record Usage(String unite, String unites, long prixUnitaire, long franchiseMensuelle) {}

    /** Relevé de consommation d'un mois (estimation pour le mois en cours). */
    /** Moyen de paiement publié par Keneyaso, avec sa procédure (une étape par ligne). */
    public record MoyenPaiement(Long id, PaiementAbonnement.Moyen type, String libelle, String titulaire, String numero,
                                String instructions, boolean actif, int ordre) {}

    /** Paiement déclaré par une structure, en attente de vérification ou traité par Keneyaso. */
    public record Declaration(Long id, Long structureId, String structureNom, Long factureId, String factureNumero,
                              Long moyenId, String moyenLibelle, PaiementAbonnement.Moyen moyenType, long montant,
                              String devise, String reference, String commentaire, String justificatifNom,
                              String justificatifType, int justificatifTaille, DeclarationPaiement.Statut statut,
                              Instant declareLe, String declarePar, Instant verifieLe, String verifiePar,
                              String motifRefus) {}

    public record Consommation(String mois, LocalDate debut, LocalDate fin, boolean enCours, List<LigneConsommation> lignes,
                               long total, String devise, List<Jour> parJour, FactureResume facture) {}

    public record LigneConsommation(ModuleStructure module, String libelle, String unites, long quantite,
                                    long franchise, long facturable, long prixUnitaire, long montant) {}

    public record Jour(LocalDate jour, long quantite) {}

    public record Demande(Long id, DemandeModule.Type type, ModuleStructure module, String libelle,
                          DemandeModule.Statut statut, LocalDate dateEffet, Long factureId, Instant creeLe, String creePar) {}

    public record FactureResume(Long id, String numero, FactureAbonnement.Nature nature, FactureAbonnement.Statut statut,
                                ModuleStructure module, LocalDate periodeDebut, LocalDate periodeFin, int mois,
                                LocalDate dateEmission, LocalDate dateEcheance, long montantTtc, String devise,
                                boolean paiementEnCours, Long structureId, String structureNom) {}

    public record Ligne(ModuleStructure module, String designation, long tarifMensuel, String quantite, long montant) {}

    public record Paiement(Long id, Long factureId, String factureNumero, PaiementAbonnement.Moyen moyen,
                           PaiementAbonnement.Statut statut, long montant, String devise, String telephone,
                           String referenceInterne, String referenceOperateur, String recuNumero, Instant initieLe,
                           Instant confirmeLe, String message, String anomalie, String effet, String enregistrePar) {}

    public record Partie(String nom, String adresse, String telephone, String email, String identifiant) {}

    public record FactureDetail(FactureResume resume, List<Ligne> lignes, long montantHt, int tauxTva, long montantTva,
                                long montantTtc, Instant payeeLe, String motifAnnulation, Partie emetteur, Partie client,
                                List<Paiement> paiements) {}

    public record Recu(Paiement paiement, FactureDetail facture) {}

    public record Rappel(LocalDate echeance, int palier, Instant envoyeLe, String objet, boolean courrielEnvoye) {}

    public record Abonnement(Long structureId, String structure, EtatAbonnement etat, boolean active, LocalDate jusquau,
                             Long joursRestants, long coutMensuel, boolean tarifsComplets, String devise,
                             List<Module> modules, List<Demande> demandes, List<FactureResume> facturesOuvertes,
                             boolean abonnementEnCours, boolean mobileMoneyDisponible, boolean simulation,
                             List<Integer> durees, int tauxTva, int fenetreRenouvellementJours, List<Rappel> rappels) {}

    /** Bandeau visible par tout le personnel d'une structure. */
    public record Etat(EtatAbonnement etat, LocalDate jusquau, Long joursRestants, String message) {}

    public record RapportEcheances(LocalDate date, int resiliationsAppliquees, int facturesGenerees,
                                   int activationsExpirees, int rappelsEnvoyes, int paiementsClos,
                                   int facturesConsommation, List<String> erreurs) {}
}
