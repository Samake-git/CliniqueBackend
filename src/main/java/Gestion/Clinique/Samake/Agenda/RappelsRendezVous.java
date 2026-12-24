package Gestion.Clinique.Samake.Agenda;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.RendezVous;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Repository.RendezVousRepository;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Chaque matin, un courriel de rappel part aux patients attendus le lendemain. Sans envoi configuré, l'accueil rappelle depuis l'agenda. */
@Component
public class RappelsRendezVous implements DisposableBean {
    private static final Logger LOG = LoggerFactory.getLogger(RappelsRendezVous.class);
    private final StructureRepository structures;
    private final RendezVousRepository rendezVous;
    private final CourrierRendezVous courrier;
    private final TransactionTemplate transaction;
    private ThreadPoolTaskScheduler ordonnanceur;

    public RappelsRendezVous(StructureRepository structures, RendezVousRepository rendezVous, CourrierRendezVous courrier,
                             PlatformTransactionManager transactions) {
        this.structures = structures;
        this.rendezVous = rendezVous;
        this.courrier = courrier;
        this.transaction = new TransactionTemplate(transactions);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void demarrer() {
        if (!courrier.actif()) return;
        ordonnanceur = new ThreadPoolTaskScheduler();
        ordonnanceur.setPoolSize(1);
        ordonnanceur.setThreadNamePrefix("rappels-");
        ordonnanceur.initialize();
        Runnable rappels = () -> envoyer(AgendaService.aujourdhui().plusDays(1));
        ordonnanceur.schedule(rappels, new CronTrigger("0 0 9 * * *", AgendaService.ZONE));
        // Serveur arrêté à 9 h (courant coupé) : les rappels du jour partent peu après le démarrage.
        if (LocalTime.now(AgendaService.ZONE).getHour() >= 9) ordonnanceur.schedule(rappels, Instant.now().plus(Duration.ofMinutes(10)));
    }

    @Override
    public void destroy() { if (ordonnanceur != null) ordonnanceur.shutdown(); }

    /** Rappelle les patients attendus ce jour-là, établissement par établissement ; un rappel déjà fait n'est pas renvoyé. */
    public int envoyer(LocalDate jour) {
        int envoyes = 0;
        for (Structure s : structures.findAll()) {
            if (!s.isActive() || !s.getModules().contains(ModuleStructure.RENDEZ_VOUS)) continue;
            StructureContext.set(s.getId());
            try {
                Integer n = transaction.execute(etat -> {
                    List<RendezVous> liste = rendezVous.aRappeler(jour, Instant.now().minus(Duration.ofHours(12)));
                    int faits = 0;
                    for (RendezVous r : liste) {
                        if (!courrier.rappeler(r)) continue;
                        r.setRappeleLe(Instant.now());
                        r.setRappelePar("Courriel automatique");
                        faits++;
                    }
                    return faits;
                });
                envoyes += n == null ? 0 : n;
            } catch (RuntimeException e) {
                LOG.warn("Rappels de rendez-vous interrompus pour la structure {}", s.getId(), e);
            } finally {
                StructureContext.clear();
            }
        }
        return envoyes;
    }
}
