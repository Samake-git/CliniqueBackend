package Gestion.Clinique.Samake.Auth;

import Gestion.Clinique.Samake.Journal.JournalService;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import Gestion.Clinique.Samake.Service.AccesPortailPatient;
import Gestion.Clinique.Samake.Service.UtilisateurService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

/**
 * Mot de passe oublié, sans jamais dire si un compte existe :
 * <ul>
 *   <li>la demande arrive chez la direction, qui vérifie l'identité en personne et remet un mot de passe provisoire
 *   (à changer dès la connexion) ;</li>
 *   <li>si le compte a une vraie adresse e-mail et que l'envoi est configuré, un lien à usage unique, valable
 *   30 minutes, est aussi envoyé.</li>
 * </ul>
 * Changer le mot de passe ferme toutes les sessions ouvertes du compte (la signature des jetons en dépend). Le
 * dossier médical s'ouvre avec ce même mot de passe : la réinitialisation vaut aussi pour lui.
 */
@Service
public class MotDePasseOublieService {
    static final Duration VALIDITE_LIEN = Duration.ofMinutes(30);
    private static final Logger LOG = LoggerFactory.getLogger(MotDePasseOublieService.class);
    private static final SecureRandom HASARD = new SecureRandom();

    private final DemandeMotDePasseRepository demandes;
    private final UtilisateurRepository utilisateurs;
    private final UtilisateurService comptes;
    private final PasswordEncoder encodeur;
    private final JournalService journal;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final ObjectProvider<JavaMailSender> courrier;
    private final boolean courrielActif;
    private final String expediteur;
    private final String adresseApplication;

    public MotDePasseOublieService(DemandeMotDePasseRepository demandes, UtilisateurRepository utilisateurs, UtilisateurService comptes,
                                   PasswordEncoder encodeur, JournalService journal, JdbcTemplate jdbc,
                                   PlatformTransactionManager transactions, ObjectProvider<JavaMailSender> courrier,
                                   @Value("${keneyaso.mail.enabled:false}") boolean courrielActif,
                                   @Value("${keneyaso.mail.from:}") String expediteur,
                                   @Value("${keneyaso.application.url:}") String adresseApplication) {
        this.demandes = demandes;
        this.utilisateurs = utilisateurs;
        this.comptes = comptes;
        this.encodeur = encodeur;
        this.journal = journal;
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactions);
        this.courrier = courrier;
        this.courrielActif = courrielActif;
        this.expediteur = expediteur;
        this.adresseApplication = adresseApplication == null ? "" : adresseApplication.replaceAll("/+$", "");
    }

    public record Provisoire(String identifiant, String motDePasse) {}
    public record Demande(Long id, Long utilisateurId, String nom, String role, String identifiant, String telephone,
                          Instant demandeLe, boolean courrielEnvoye) {}

    /** Hors connexion. Ne renvoie rien : la réponse est la même que le compte existe ou non. */
    public void demander(String identifiant) {
        if (identifiant == null || identifiant.isBlank() || identifiant.length() > 254) return;
        try {
            demanderPour(identifiant.strip());
        } finally {
            StructureContext.clear();
        }
    }

    private void demanderPour(String identifiant) {
        Utilisateur compte;
        try {
            // Trouve le compte et ouvre le contexte de sa structure (comme à la connexion).
            compte = (Utilisateur) comptes.loadUserByUsername(identifiant);
        } catch (UsernameNotFoundException | ClassCastException absent) {
            return;
        }
        if (!compte.isEnabled()) return;
        String[] lien = new String[1];
        transaction.executeWithoutResult(etat -> {
            DemandeMotDePasse d = demandes.findFirstByUtilisateurIdAndStatut(compte.getId(), DemandeMotDePasse.Statut.EN_ATTENTE)
                .orElseGet(() -> new DemandeMotDePasse(compte.getId()));
            d.renouveler();
            String jeton = null;
            if (envoiPossible(compte)) {
                byte[] octets = new byte[32];
                HASARD.nextBytes(octets);
                jeton = Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
                d.jeton(empreinte(jeton), Instant.now().plus(VALIDITE_LIEN), true);
                // Le jeton passe après « # » : il ne part pas dans les journaux des serveurs ni dans les en-têtes Referer.
                lien[0] = adresseApplication + "/reinitialiser-mot-de-passe#jeton=" + jeton;
            }
            demandes.save(d);
            journal.tracerPar(compte, JournalService.COMPTE, compte.getId(), "MOT_DE_PASSE_OUBLIE",
                "Mot de passe oublié signalé" + (jeton == null ? "" : " · lien envoyé par e-mail"));
        });
        if (lien[0] != null) envoyer(compte, lien[0]);
    }

    /** Hors connexion : le lien reçu par e-mail. */
    public void reinitialiser(String jeton, String nouveau) {
        if (jeton == null || jeton.isBlank() || jeton.length() > 100) throw lienInvalide();
        String e = empreinte(jeton.strip());
        List<Long> structures = jdbc.queryForList("select tenant_id from demande_mot_de_passe where jeton_empreinte = ?", Long.class, e);
        if (structures.size() != 1) throw lienInvalide();
        verifierNouveau(nouveau);
        StructureContext.set(structures.get(0));
        try {
            transaction.executeWithoutResult(etat -> {
                DemandeMotDePasse d = demandes.findByJetonEmpreinte(e).orElseThrow(MotDePasseOublieService::lienInvalide);
                if (d.getStatut() != DemandeMotDePasse.Statut.EN_ATTENTE || d.getJetonExpireLe() == null
                    || d.getJetonExpireLe().isBefore(Instant.now())) throw lienInvalide();
                Utilisateur compte = utilisateurs.findById(d.getUtilisateurId()).filter(Utilisateur::isEnabled).orElseThrow(MotDePasseOublieService::lienInvalide);
                compte.setPassword(encodeur.encode(nouveau));
                compte.setMotDePasseProvisoire(false);
                utilisateurs.save(compte);
                d.clore("Nouveau mot de passe choisi avec le lien reçu par e-mail");
                demandes.save(d);
                journal.tracerPar(compte, JournalService.COMPTE, compte.getId(), "MOT_DE_PASSE",
                    "Mot de passe changé avec le lien reçu par e-mail ; les autres sessions sont fermées");
            });
        } finally {
            StructureContext.clear();
        }
    }

    /** Direction : après avoir vérifié l'identité en personne, remet un mot de passe provisoire à changer à la connexion. */
    @Transactional
    public Provisoire provisoire(Long utilisateurId, Utilisateur admin, boolean identiteVerifiee) {
        if (!identiteVerifiee)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vérifiez d'abord l'identité de la personne (pièce d'identité).");
        if (admin.getId().equals(utilisateurId))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Pour votre propre compte, utilisez « Changer mon mot de passe ».");
        Utilisateur compte = utilisateurs.findById(utilisateurId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Compte introuvable."));
        String mot = AccesPortailPatient.motDePasseProvisoire() + "-" + AccesPortailPatient.motDePasseProvisoire().substring(0, 4);
        compte.setPassword(encodeur.encode(mot));
        compte.setMotDePasseProvisoire(true);
        utilisateurs.save(compte);
        cloreDemandes(utilisateurId, "Mot de passe provisoire remis par " + JournalService.nom(admin));
        journal.tracer(JournalService.COMPTE, utilisateurId, "MOT_DE_PASSE",
            "Mot de passe provisoire remis à " + JournalService.nom(compte) + " (identité vérifiée) ; à changer à la connexion, anciennes sessions fermées");
        return new Provisoire(identifiant(compte), mot);
    }

    @Transactional
    public void cloreDemandes(Long utilisateurId, String comment) {
        for (DemandeMotDePasse d : demandes.findByUtilisateurIdAndStatut(utilisateurId, DemandeMotDePasse.Statut.EN_ATTENTE)) {
            d.clore(comment);
            demandes.save(d);
        }
    }

    @Transactional(readOnly = true)
    public List<Demande> enAttente() {
        return demandes.findTop100ByStatutOrderByDemandeLeDesc(DemandeMotDePasse.Statut.EN_ATTENTE).stream()
            .map(d -> utilisateurs.findById(d.getUtilisateurId()).map(u -> new Demande(d.getId(), u.getId(), JournalService.nom(u),
                u.getRoleType() == null ? null : u.getRoleType().getNom(), identifiant(u), u.getPhone(), d.getDemandeLe(), d.isCourrielEnvoye()))
                .orElse(null))
            .filter(java.util.Objects::nonNull).toList();
    }

    @Transactional(readOnly = true)
    public long nombreEnAttente() { return demandes.countByStatut(DemandeMotDePasse.Statut.EN_ATTENTE); }

    static void verifierNouveau(String nouveau) {
        if (nouveau == null || nouveau.length() < 12 || nouveau.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez un mot de passe d’au moins 12 caractères (72 octets au maximum).");
    }

    private static String identifiant(Utilisateur u) {
        return u.getEmail() != null && !AccesPortailPatient.emailTechnique(u.getEmail()) ? u.getEmail() : u.getUsername();
    }

    private boolean envoiPossible(Utilisateur u) {
        return courrielActif && !adresseApplication.isBlank() && courrier.getIfAvailable() != null
            && u.getEmail() != null && u.getEmail().contains("@") && !AccesPortailPatient.emailTechnique(u.getEmail());
    }

    private void envoyer(Utilisateur u, String lien) {
        try {
            SimpleMailMessage m = new SimpleMailMessage();
            if (!expediteur.isBlank()) m.setFrom(expediteur);
            m.setTo(u.getEmail());
            m.setSubject("Keneyaso · nouveau mot de passe");
            m.setText("Bonjour " + JournalService.nom(u) + ",\n\nQuelqu'un (sans doute vous) a signalé un mot de passe oublié.\n"
                + "Pour en choisir un nouveau, ouvrez ce lien dans les 30 minutes (il ne sert qu'une fois) :\n\n" + lien
                + "\n\nSi vous n'êtes pas à l'origine de cette demande, ignorez ce message : votre mot de passe actuel reste valable.\n\n— Keneyaso");
            courrier.getObject().send(m);
        } catch (RuntimeException erreur) {
            LOG.warn("Courriel de réinitialisation non envoyé au compte {}", u.getId(), erreur);
        }
    }

    static String empreinte(String jeton) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jeton.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ResponseStatusException lienInvalide() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,
            "Ce lien n'est plus valable (déjà utilisé ou plus de 30 minutes). Refaites une demande « Mot de passe oublié ».");
    }
}
