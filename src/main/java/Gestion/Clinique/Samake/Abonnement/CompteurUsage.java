package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.*;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.spi.BootstrapContext;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostInsertEvent;
import org.hibernate.event.spi.PostInsertEventListener;
import org.hibernate.integrator.spi.Integrator;
import org.hibernate.jpa.boot.spi.IntegratorProvider;
import org.hibernate.persister.entity.EntityPersister;
import org.hibernate.service.spi.SessionFactoryServiceRegistry;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Configuration;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Compte chaque acte facturable à l'usage au moment où il est enregistré en base : un ticket d'accueil,
 * une consultation, une analyse, une délivrance de pharmacie, un rendez-vous.
 *
 * <p>Branché sur l'insertion Hibernate plutôt que dans chaque service : aucun chemin de création n'est oublié.
 * L'écriture passe par la connexion de la transaction en cours, donc un acte annulé par une erreur n'est pas compté.
 */
@Configuration
public class CompteurUsage implements HibernatePropertiesCustomizer {
    static final Map<Class<?>, ModuleStructure> ACTES = Map.ofEntries(
        Map.entry(Ticket.class, ModuleStructure.ACCUEIL),
        Map.entry(Consultation.class, ModuleStructure.CONSULTATIONS),
        Map.entry(Analyse.class, ModuleStructure.LABORATOIRE),
        Map.entry(Delivrance.class, ModuleStructure.PHARMACIE),
        Map.entry(RendezVous.class, ModuleStructure.RENDEZ_VOUS),
        Map.entry(Gestion.Clinique.Samake.Hospitalisation.Sejour.class, ModuleStructure.HOSPITALISATION),
        Map.entry(Gestion.Clinique.Samake.Assurance.PriseEnCharge.class, ModuleStructure.ASSURANCES),
        Map.entry(Gestion.Clinique.Samake.Soins.Administration.class, ModuleStructure.SOINS),
        Map.entry(Gestion.Clinique.Samake.Maternite.ConsultationPrenatale.class, ModuleStructure.MATERNITE),
        Map.entry(Gestion.Clinique.Samake.Maternite.Accouchement.class, ModuleStructure.MATERNITE),
        Map.entry(Gestion.Clinique.Samake.Reeducation.ProgrammeReeducation.class, ModuleStructure.REEDUCATION));

    private static final String INSERTION =
        "insert into consommation_usage (structure_id, module_structure, reference, jour, enregistre_le) values (?, ?, ?, ?, ?)";

    private final ReglesAbonnement regles;

    public CompteurUsage(ReglesAbonnement regles) {
        this.regles = regles;
    }

    @Override
    public void customize(Map<String, Object> proprietes) {
        proprietes.put("hibernate.integrator_provider", (IntegratorProvider) () -> List.of(new Branchement()));
    }

    static ModuleStructure moduleDe(Object entite) {
        for (Class<?> type = entite.getClass(); type != null; type = type.getSuperclass()) {
            ModuleStructure module = ACTES.get(type);
            if (module != null) return module;
        }
        return null;
    }

    private final class Ecouteur implements PostInsertEventListener {
        @Override
        public void onPostInsert(PostInsertEvent evenement) {
            ModuleStructure module = moduleDe(evenement.getEntity());
            if (module == null || !(evenement.getEntity() instanceof StructureEntity acte) || acte.getTenantId() == null
                    || evenement.getId() == null) return;
            long structureId = acte.getTenantId();
            // Deux sortes d'actes du même module ne doivent pas partager une référence : l'accouchement est préfixé.
            String reference = (acte instanceof Gestion.Clinique.Samake.Maternite.Accouchement ? "accouchement-" : "")
                    + evenement.getId();
            evenement.getSession().doWork(connexion -> {
                try (PreparedStatement insertion = connexion.prepareStatement(INSERTION)) {
                    insertion.setLong(1, structureId);
                    insertion.setString(2, module.name());
                    insertion.setString(3, reference);
                    insertion.setDate(4, Date.valueOf(regles.aujourdhui()));
                    insertion.setTimestamp(5, Timestamp.from(Instant.now()));
                    insertion.executeUpdate();
                }
            });
        }

        @Override
        public boolean requiresPostCommitHandling(EntityPersister persister) {
            return false;
        }
    }

    private final class Branchement implements Integrator {
        @Override
        public void integrate(Metadata metadata, BootstrapContext contexte, SessionFactoryImplementor fabrique) {
            fabrique.getServiceRegistry().requireService(EventListenerRegistry.class)
                .appendListeners(EventType.POST_INSERT, new Ecouteur());
        }

        @Override
        public void disintegrate(SessionFactoryImplementor fabrique, SessionFactoryServiceRegistry registre) {
        }
    }
}
