package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tâches quotidiennes de l'abonnement : résiliations arrivées à échéance, activations impayées,
 * factures de renouvellement, rappels avant et après l'échéance, paiements restés sans réponse.
 *
 * <p>Ordonnanceur dédié (et non {@code @EnableScheduling}) pour ne pas réveiller d'autres tâches {@code @Scheduled}
 * existantes. Les données d'abonnement ne sont pas cloisonnées par tenant : le job n'a pas besoin de
 * {@code StructureContext} et ne dépend pas de sa valeur par défaut hors requête.
 * Chaque traitement est idempotent : relancer le job le même jour ne duplique ni facture ni rappel.
 */
@Component
public class EcheancierAbonnement implements DisposableBean {
    private static final Logger LOG = LoggerFactory.getLogger(EcheancierAbonnement.class);

    private final StructureRepository structures;
    private final DemandeModuleRepository demandes;
    private final FactureAbonnementRepository factures;
    private final RappelAbonnementRepository rappels;
    private final AbonnementService abonnements;
    private final PaiementAbonnementService paiements;
    private final NotificationAbonnement notifications;
    private final ConsommationService consommations;
    private final ReglesAbonnement regles;
    private final TransactionTemplate transaction;
    private final boolean actif;
    private final String cron;
    private final AtomicBoolean enCours = new AtomicBoolean();
    private ThreadPoolTaskScheduler ordonnanceur;

    public EcheancierAbonnement(StructureRepository structures, DemandeModuleRepository demandes,
                                FactureAbonnementRepository factures, RappelAbonnementRepository rappels,
                                AbonnementService abonnements, PaiementAbonnementService paiements,
                                NotificationAbonnement notifications, ConsommationService consommations,
                                ReglesAbonnement regles,
                                PlatformTransactionManager transactions,
                                @Value("${keneyaso.abonnement.echeancier.actif:true}") boolean actif,
                                @Value("${keneyaso.abonnement.echeancier.cron:0 0 7 * * *}") String cron) {
        this.structures = structures;
        this.demandes = demandes;
        this.factures = factures;
        this.rappels = rappels;
        this.abonnements = abonnements;
        this.paiements = paiements;
        this.notifications = notifications;
        this.consommations = consommations;
        this.regles = regles;
        this.transaction = new TransactionTemplate(transactions);
        this.actif = actif;
        this.cron = cron;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void demarrer() {
        if (!actif) {
            LOG.info("Échéancier des abonnements désactivé (keneyaso.abonnement.echeancier.actif=false).");
            return;
        }
        ordonnanceur = new ThreadPoolTaskScheduler();
        ordonnanceur.setPoolSize(1);
        ordonnanceur.setThreadNamePrefix("abonnements-");
        ordonnanceur.initialize();
        ordonnanceur.schedule(() -> executer(regles.aujourdhui()), new CronTrigger(cron, ReglesAbonnement.BAMAKO));
        // Serveur arrêté à cette heure-là (courant coupé) : le travail du jour est rattrapé, sans doublon, peu après le démarrage.
        ordonnanceur.schedule(() -> executer(regles.aujourdhui()), Instant.now().plus(Duration.ofMinutes(10)));
        ordonnanceur.scheduleWithFixedDelay(this::clorePaiements, Instant.now().plus(Duration.ofMinutes(5)), Duration.ofMinutes(10));
        LOG.info("Échéancier des abonnements planifié ({}, Africa/Bamako).", cron);
    }

    @Override
    public void destroy() {
        if (ordonnanceur != null) ordonnanceur.shutdown();
    }

    /** Exécute toutes les tâches du jour. Peut être relancé sans effet de bord. */
    public Vues.RapportEcheances executer(LocalDate aujourdhui) {
        if (!enCours.compareAndSet(false, true))
            return new Vues.RapportEcheances(aujourdhui, 0, 0, 0, 0, 0, 0, List.of("Exécution déjà en cours."));
        List<String> erreurs = new ArrayList<>();
        int resiliations = 0, generees = 0, expirees = 0, envoyes = 0, clos = 0, consommation = 0;
        try {
            for (DemandeModule demande : demandes.findByStatutAndDateEffetLessThanEqual(DemandeModule.Statut.PROGRAMMEE, aujourdhui)) {
                try {
                    if (abonnements.appliquerResiliationDue(demande.getId(), aujourdhui)) resiliations++;
                } catch (RuntimeException e) { erreurs.add(trace("Résiliation " + demande.getId(), e)); }
            }
            for (FactureAbonnement facture : factures.findByStatutAndNatureAndDateEcheanceBefore(FactureAbonnement.Statut.EMISE,
                    FactureAbonnement.Nature.ACTIVATION, aujourdhui)) {
                try {
                    if (abonnements.expirerActivationImpayee(facture.getId())) expirees++;
                } catch (RuntimeException e) { erreurs.add(trace("Activation " + facture.getNumero(), e)); }
            }
            for (Structure structure : structures.findAll()) {
                try {
                    if (abonnements.genererRenouvellementSiNecessaire(structure.getId(), aujourdhui).isPresent()) generees++;
                } catch (RuntimeException e) { erreurs.add(trace("Renouvellement structure " + structure.getId(), e)); }
                try {
                    if (rappeler(structure.getId(), aujourdhui)) envoyes++;
                } catch (RuntimeException e) { erreurs.add(trace("Rappel structure " + structure.getId(), e)); }
            }
            YearMonth moisEcoule = YearMonth.from(aujourdhui).minusMonths(1);
            for (Long structureId : consommations.structuresAyantConsomme(moisEcoule)) {
                try {
                    var facture = consommations.facturerMois(structureId, moisEcoule);
                    if (facture.isPresent()) {
                        consommation++;
                        annoncerConsommation(facture.get());
                    }
                } catch (RuntimeException e) { erreurs.add(trace("Consommation structure " + structureId, e)); }
            }
            clos = clorePaiements();
        } finally {
            enCours.set(false);
        }
        Vues.RapportEcheances rapport = new Vues.RapportEcheances(aujourdhui, resiliations, generees, expirees, envoyes, clos,
            consommation, erreurs);
        LOG.info("Échéancier des abonnements : {}", rapport);
        return rapport;
    }

    private void annoncerConsommation(FactureAbonnement facture) {
        try {
            Structure structure = structures.findById(facture.getStructureId()).orElseThrow();
            String mois = ConsommationService.libelleMois(facture.getPeriodeDebut());
            notifications.envoyer(notifications.destinataires(structure), "Votre relevé de consommation Keneyaso de " + mois,
                "Bonjour,\n\nLa consommation de " + structure.getNom() + " en " + mois + " dépasse les unités incluses dans "
                    + "votre forfait. La facture " + facture.getNumero() + " de " + NotificationAbonnement.montant(facture.getMontantTtc())
                    + " " + facture.getDevise() + " est disponible dans « Mon abonnement », à régler avant le "
                    + NotificationAbonnement.jour(facture.getDateEcheance()) + ", par Mobile Money ou auprès de Keneyaso.");
        } catch (RuntimeException e) {
            LOG.warn("Relevé de consommation {} non envoyé", facture.getNumero(), e);
        }
    }

    private int clorePaiements() {
        try {
            return paiements.clorePaiementsSansReponse();
        } catch (RuntimeException e) {
            LOG.warn("Clôture des paiements sans réponse impossible", e);
            return 0;
        }
    }

    /** Envoie le rappel du palier du jour (J-15, J-7…) s'il ne l'a pas déjà été pour cette échéance. */
    boolean rappeler(long structureId, LocalDate aujourdhui) {
        Structure structure = structures.findById(structureId).orElseThrow();
        LocalDate echeance = structure.getAbonnementJusquau();
        if (!structure.isActive() || structure.getModules().isEmpty() || echeance == null) return false;
        int palier = (int) ChronoUnit.DAYS.between(aujourdhui, echeance);
        if (!regles.paliersRappel().contains(palier)
                || rappels.existsByStructureIdAndEcheanceAndPalier(structureId, echeance, palier)) return false;

        String facture = factures.findByStructureIdAndStatutAndNatureIn(structureId, FactureAbonnement.Statut.EMISE,
                EnumSet.of(FactureAbonnement.Nature.RENOUVELLEMENT, FactureAbonnement.Nature.SOUSCRIPTION)).stream().findFirst()
            .map(f -> "La facture " + f.getNumero() + " de " + NotificationAbonnement.montant(f.getMontantTtc()) + " " + f.getDevise()
                + " (" + f.getMois() + " mois) est disponible dans « Mon abonnement » et peut être réglée par Mobile Money.")
            .orElse("Rendez-vous dans « Mon abonnement » pour renouveler.");
        String objet;
        String texte;
        if (palier > 0) {
            objet = "Votre abonnement Keneyaso expire dans " + palier + " jour" + (palier > 1 ? "s" : "");
            texte = "L’abonnement de " + structure.getNom() + " arrive à échéance le " + NotificationAbonnement.jour(echeance)
                + ". Sans renouvellement, les services seront suspendus le lendemain.\n" + facture;
        } else if (palier == 0) {
            objet = "Votre abonnement Keneyaso expire ce soir";
            texte = "L’abonnement de " + structure.getNom() + " se termine aujourd’hui. Renouvelez pour éviter l’interruption des services.\n" + facture;
        } else {
            objet = "Abonnement Keneyaso expiré : services suspendus";
            texte = "L’abonnement de " + structure.getNom() + " a expiré le " + NotificationAbonnement.jour(echeance)
                + ". Vos données sont conservées ; les services reprennent dès le paiement du renouvellement.\n" + facture;
        }
        Set<String> destinataires = notifications.destinataires(structure);
        boolean envoye = notifications.envoyer(destinataires, objet, "Bonjour,\n\n" + texte);
        try {
            transaction.executeWithoutResult(s -> {
                RappelAbonnement rappel = new RappelAbonnement();
                rappel.setStructureId(structureId);
                rappel.setEcheance(echeance);
                rappel.setPalier(palier);
                rappel.setEnvoyeLe(Instant.now());
                rappel.setObjet(objet);
                String liste = String.join(", ", destinataires);
                rappel.setDestinataires(liste.length() > 1000 ? liste.substring(0, 1000) : liste);
                rappel.setCourrielEnvoye(envoye);
                rappels.saveAndFlush(rappel);
            });
        } catch (DataIntegrityViolationException doublon) {
            return false;
        }
        return true;
    }

    private static String trace(String quoi, RuntimeException e) {
        LOG.warn("Échéancier des abonnements — {} en échec", quoi, e);
        return quoi + " : " + e.getMessage();
    }
}
