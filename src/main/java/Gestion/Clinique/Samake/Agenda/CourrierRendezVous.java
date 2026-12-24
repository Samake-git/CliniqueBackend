package Gestion.Clinique.Samake.Agenda;

import Gestion.Clinique.Samake.Model.RendezVous;
import Gestion.Clinique.Samake.Service.AccesPortailPatient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Courriels au patient (confirmation, annulation, rappel de la veille), seulement s'il a une vraie adresse et que l'envoi est configuré.
 * Le motif de la visite n'y figure jamais. Un envoi raté n'annule pas le rendez-vous.
 */
@Component
public class CourrierRendezVous {
    private static final Logger LOG = LoggerFactory.getLogger(CourrierRendezVous.class);
    private final ObjectProvider<JavaMailSender> courrier;
    private final boolean actif;
    private final String expediteur;

    public CourrierRendezVous(ObjectProvider<JavaMailSender> courrier, @Value("${keneyaso.mail.enabled:false}") boolean actif,
                              @Value("${keneyaso.mail.from:}") String expediteur) {
        this.courrier = courrier;
        this.actif = actif;
        this.expediteur = expediteur;
    }

    public boolean actif() { return actif; }

    void confirmer(RendezVous r) {
        apresEnregistrement(r, "Votre rendez-vous est confirmé", "Votre rendez-vous est confirmé : " + AgendaService.resume(r) + ".");
    }

    void annuler(RendezVous r) {
        apresEnregistrement(r, "Votre rendez-vous est annulé", "Votre rendez-vous du " + AgendaService.resume(r)
                + " est annulé. Appelez l’établissement pour en prendre un autre.");
    }

    /** Vrai si le rappel est parti. */
    boolean rappeler(RendezVous r) {
        SimpleMailMessage m = message(r, "Rappel : rendez-vous demain", "Nous vous attendons demain, " + AgendaService.resume(r)
                + ". Si vous ne pouvez pas venir, prévenez l’établissement.");
        return m != null && envoyer(m, r.getId());
    }

    private void apresEnregistrement(RendezVous r, String sujet, String texte) {
        SimpleMailMessage m = message(r, sujet, texte);
        if (m == null) return;
        int id = r.getId();
        Runnable envoi = () -> Thread.ofVirtual().start(() -> envoyer(m, id));
        if (!TransactionSynchronizationManager.isSynchronizationActive()) { envoi.run(); return; }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { envoi.run(); }
        });
    }

    private SimpleMailMessage message(RendezVous r, String sujet, String texte) {
        String adresse = r.getPatient().getEmail();
        if (!actif || AccesPortailPatient.emailTechnique(adresse)) return null;
        SimpleMailMessage m = new SimpleMailMessage();
        if (!expediteur.isBlank()) m.setFrom(expediteur);
        m.setTo(adresse);
        m.setSubject(sujet);
        m.setText("Bonjour " + (r.getPatient().getPrenom() == null ? "" : r.getPatient().getPrenom()) + ",\n\n" + texte + "\n\n— Keneyaso");
        return m;
    }

    private boolean envoyer(SimpleMailMessage m, int id) {
        try {
            courrier.getObject().send(m);
            return true;
        } catch (RuntimeException e) {
            LOG.warn("Courriel du rendez-vous {} non envoyé", id, e);
            return false;
        }
    }
}
