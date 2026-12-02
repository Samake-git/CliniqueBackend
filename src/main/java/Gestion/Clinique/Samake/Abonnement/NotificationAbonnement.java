package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Courriels liés à l'abonnement, adressés à la structure et à ses administrateurs. */
@Component
public class NotificationAbonnement {
    private static final Logger LOG = LoggerFactory.getLogger(NotificationAbonnement.class);
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final StructureRepository structures;
    private final PaiementAbonnementRepository paiements;
    private final JdbcTemplate jdbc;
    private final ObjectProvider<JavaMailSender> courrier;
    private final boolean actif;
    private final String expediteur;
    private final String adresseApplication;

    public NotificationAbonnement(StructureRepository structures, PaiementAbonnementRepository paiements, JdbcTemplate jdbc,
                                  ObjectProvider<JavaMailSender> courrier,
                                  @Value("${keneyaso.mail.enabled:false}") boolean actif,
                                  @Value("${keneyaso.mail.from:}") String expediteur,
                                  @Value("${keneyaso.application.url:}") String adresseApplication) {
        this.structures = structures;
        this.paiements = paiements;
        this.jdbc = jdbc;
        this.courrier = courrier;
        this.actif = actif;
        this.expediteur = expediteur;
        this.adresseApplication = adresseApplication;
    }

    public Set<String> destinataires(Structure structure) {
        Set<String> adresses = new LinkedHashSet<>();
        if (structure.getEmail() != null && !structure.getEmail().isBlank()) adresses.add(structure.getEmail().trim());
        try {
            // Lecture directe : hors requête, aucun contexte de structure n'est ouvert pour les entités cloisonnées.
            List<String> admins = jdbc.queryForList("select u.email from utilisateur u join role_type r on r.id = u.role_id "
                + "where u.tenant_id = ? and r.nom = 'ADMIN' and u.email is not null", String.class, structure.getId());
            admins.stream().filter(email -> email.contains("@")).forEach(adresses::add);
        } catch (RuntimeException erreur) {
            LOG.warn("Administrateurs de la structure {} illisibles", structure.getId(), erreur);
        }
        return adresses;
    }

    /** @return vrai si le courriel est parti */
    public boolean envoyer(Set<String> destinataires, String objet, String texte) {
        JavaMailSender expediteurCourrier = courrier.getIfAvailable();
        if (!actif || expediteurCourrier == null || destinataires.isEmpty()) return false;
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            if (!expediteur.isBlank()) message.setFrom(expediteur);
            message.setTo(destinataires.toArray(String[]::new));
            message.setSubject(objet);
            message.setText(texte + "\n\n" + (adresseApplication.isBlank() ? "" : "Mon abonnement : " + adresseApplication + "/abonnement\n")
                + "— Keneyaso");
            expediteurCourrier.send(message);
            return true;
        } catch (RuntimeException erreur) {
            LOG.warn("Courriel d'abonnement non envoyé ({})", objet, erreur);
            return false;
        }
    }

    public void paiementConfirme(long paiementId) {
        try {
            PaiementAbonnement paiement = paiements.findById(paiementId).orElseThrow();
            Structure structure = structures.findById(paiement.getStructureId()).orElseThrow();
            String texte = "Bonjour,\n\nNous avons bien reçu votre paiement de " + montant(paiement.getMontant()) + " "
                + paiement.getDevise() + " pour la facture " + paiement.getFacture().getNumero() + ".\n"
                + "Reçu nº " + paiement.getRecuNumero() + ".\n"
                + (paiement.getEffet() != null ? paiement.getEffet() + ".\n" : "")
                + (paiement.getAnomalie() != null ? "Attention : " + paiement.getAnomalie() + "\n" : "");
            envoyer(destinataires(structure), "Paiement reçu — " + paiement.getFacture().getNumero(), texte);
        } catch (RuntimeException erreur) {
            LOG.warn("Notification du paiement {} impossible", paiementId, erreur);
        }
    }

    static String montant(long valeur) {
        return NumberFormat.getIntegerInstance(Locale.FRANCE).format(valeur);
    }

    static String jour(java.time.LocalDate date) { return JOUR.format(date); }
}
